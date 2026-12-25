package com.zafar.ichatai.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import com.zafar.ichatai.ai.Attachment
import com.zafar.ichatai.ai.AttachmentKind
import com.zafar.ichatai.ai.AttachmentLimits
import com.zafar.ichatai.ai.AttachmentReader
import com.zafar.ichatai.ai.attachmentKind
import com.zafar.ichatai.ai.attachmentName
import com.zafar.ichatai.network.AiException
import com.zafar.ichatai.network.ServerConfigStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The app's own copies of attached photos and files. Copying at the moment of picking means an attachment
 * stays readable for the whole conversation, whatever happens to the original.
 */
@Singleton
class AttachmentStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val server: ServerConfigStore
) : AttachmentReader {
    private val dir get() = File(context.filesDir, "attachments").apply { mkdirs() }

    override val limits: AttachmentLimits
        get() = server.config.value.let { AttachmentLimits(it.features.images, it.features.files, it.attachmentBytes) }

    /** Copies [source] into the app, ready to send together with [others]. @throws AiException saying what is wrong with it. */
    suspend fun add(source: Uri, others: List<Uri> = emptyList()): Uri = withContext(Dispatchers.IO) {
        guarded {
            withCopy(source) { copy ->
                if (source.authority == cameraAuthority(context)) cameraFile(context).delete()
                val (kind, bytes) = convert(copy)
                val allowed = if (kind == AttachmentKind.IMAGE) limits.images else limits.files
                if (!allowed) throw AiException.FeatureOff("attachments")
                val used = others.sumOf { File(it.path.orEmpty()).length() }
                if (used + bytes.size > limits.maxBytes) throw AiException.AttachmentTooLarge("$used + ${bytes.size}")
                val extension = when (kind) { AttachmentKind.IMAGE -> "jpg"; AttachmentKind.PDF -> "pdf"; AttachmentKind.TEXT -> "txt" }
                val file = File(dir, "${UUID.randomUUID()}_${displayName(source)}.$extension")
                file.writeBytes(bytes)
                Uri.fromFile(file)
            }
        }
    }

    override suspend fun read(uri: Uri): Attachment? = withContext(Dispatchers.IO) {
        try {
            guarded {
                val file = File(uri.path.orEmpty())
                when (uri.attachmentKind) {
                    AttachmentKind.IMAGE -> Attachment.Image(
                        dataUrl("image/jpeg", if (owns(uri)) file.readBytes() else withCopy(uri) { toJpeg(it) ?: throw IOException("not an image") })
                    )
                    AttachmentKind.PDF -> Attachment.Pdf(uri.attachmentName, dataUrl("application/pdf", file.readBytes()), pageCount(file))
                    AttachmentKind.TEXT -> Attachment.Text(uri.attachmentName, file.readText())
                }
            }
        } catch (e: AiException) {
            null
        }
    }

    /** Deletes the app's copies. Links to anything outside the attachment folder are left alone. */
    fun delete(uris: List<Uri>) = uris.filter(::owns).forEach { File(it.path!!).delete() }

    fun deleteAll() {
        dir.deleteRecursively()
        cameraFile(context).delete()
    }

    /** Recent copies are kept: they may belong to a message still being written. */
    override fun prune(inUse: Collection<Uri>) {
        val names = inUse.mapTo(HashSet()) { File(it.path.orEmpty()).name }
        val oldest = System.currentTimeMillis() - DRAFT_MILLIS
        dir.listFiles()?.filter { it.name !in names && it.lastModified() < oldest }?.forEach { it.delete() }
    }

    private fun owns(uri: Uri) = uri.scheme == "file" && File(uri.path.orEmpty()).canonicalFile.parentFile == dir.canonicalFile

    private suspend fun <T> guarded(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: AiException) {
        throw e
    } catch (e: Exception) { // no permission, file gone, disk full, damaged file
        throw AiException.AttachmentUnreadable(e.toString())
    } catch (e: OutOfMemoryError) {
        throw AiException.AttachmentUnreadable("out of memory")
    }

    private inline fun <T> withCopy(source: Uri, block: (File) -> T): T {
        val copy = File.createTempFile("attachment", null, context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(source) ?: throw IOException("no data")
            input.use {
                copy.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = it.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_SOURCE_BYTES) throw AiException.AttachmentTooLarge("source over $MAX_SOURCE_BYTES bytes")
                        output.write(buffer, 0, read)
                    }
                }
            }
            return block(copy)
        } finally {
            copy.delete()
        }
    }

    /** Looks at the content, not the name: pickers often report a wrong or missing type. */
    private fun convert(file: File): Pair<AttachmentKind, ByteArray> {
        toJpeg(file)?.let { return AttachmentKind.IMAGE to it }
        if (file.length() > limits.maxBytes) throw AiException.AttachmentTooLarge("${file.length()} bytes")
        val bytes = file.readBytes()
        if (String(bytes, 0, minOf(bytes.size, 1024), Charsets.ISO_8859_1).contains("%PDF-")) {
            pageCount(file) // fails for damaged and password-protected files, which the model couldn't read either
            return AttachmentKind.PDF to bytes
        }
        val text = decodeText(bytes) ?: throw AiException.AttachmentUnsupported("not a photo, PDF or text file")
        if (text.isBlank()) throw AiException.AttachmentUnreadable("empty file")
        return AttachmentKind.TEXT to text.toByteArray()
    }

    private fun pageCount(file: File): Int =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor -> PdfRenderer(descriptor).use { it.pageCount } }

    /**
     * Upright, at most [MAX_DIMENSION] px and [MAX_IMAGE_BYTES], on white where it was transparent.
     * Drawing it again also leaves out the location and other details cameras hide in photos.
     * shortcut: a very long screenshot shrinks until its text is hard to read; cut it into pieces if people send those.
     */
    private fun toJpeg(file: File): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_DIMENSION) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IOException("damaged image")

        val matrix = uprightMatrix(file)
        val scale = minOf(1f, MAX_DIMENSION.toFloat() / max(bitmap.width, bitmap.height))
        matrix.postScale(scale, scale)
        val area = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()).also { matrix.mapRect(it) }
        matrix.postTranslate(-area.left, -area.top)
        val result = Bitmap.createBitmap(max(1, area.width().roundToInt()), max(1, area.height().roundToInt()), Bitmap.Config.ARGB_8888)
        Canvas(result).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        bitmap.recycle()

        val out = ByteArrayOutputStream()
        for (quality in intArrayOf(85, 70, 50)) {
            out.reset()
            result.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= MAX_IMAGE_BYTES) break
        }
        result.recycle()
        return out.toByteArray()
    }

    /** Phones save photos sideways with a note saying how to turn them; the model never sees that note. */
    private fun uprightMatrix(file: File) = Matrix().apply {
        val orientation = runCatching { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) }.getOrDefault(0)
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(-90f)
        }
    }

    private fun displayName(source: Uri): String {
        val name = runCatching {
            context.contentResolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: File(source.path.orEmpty()).name
        return name.replace(Regex("[^\\p{L}\\p{M}\\p{N} ._()-]"), "_").trim().takeLast(60).ifBlank { "file" }
    }

    private fun dataUrl(type: String, bytes: ByteArray) = "data:$type;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)

    companion object {
        const val MAX_ATTACHMENTS = 3
        const val MAX_DIMENSION = 1600
        const val MAX_IMAGE_BYTES = 900_000 // three photos stay below the server's 3 MB
        private const val MAX_SOURCE_BYTES = 50_000_000L
        private const val DRAFT_MILLIS = 24 * 3_600_000L

        /** Where the camera app puts a new photo before it is copied. */
        fun cameraUri(context: Context): Uri = FileProvider.getUriForFile(context, cameraAuthority(context), cameraFile(context))

        private fun cameraAuthority(context: Context) = "${context.packageName}.files" // as in AndroidManifest.xml
        private fun cameraFile(context: Context) = File(File(context.cacheDir, "camera").apply { mkdirs() }, "capture.jpg")

        /** Null when the bytes are not text. */
        internal fun decodeText(bytes: ByteArray): String? {
            fun startsWith(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
            if (startsWith(0xFF, 0xFE) || startsWith(0xFE, 0xFF)) return String(bytes, Charsets.UTF_16)
            if (bytes.any { it in 0..8 || it in 14..26 || it in 28..31 }) return null
            val text = try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            } catch (e: CharacterCodingException) {
                String(bytes, charset("windows-1252")) // older Windows files, e.g. CSV from Excel
            }
            return text.removePrefix("\uFEFF")
        }
    }
}
