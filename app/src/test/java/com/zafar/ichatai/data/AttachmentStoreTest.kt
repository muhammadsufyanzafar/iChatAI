package com.zafar.ichatai.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zafar.ichatai.ai.Attachment
import com.zafar.ichatai.ai.AttachmentKind
import com.zafar.ichatai.ai.attachmentKind
import com.zafar.ichatai.ai.attachmentName
import com.zafar.ichatai.data.repository.AttachmentStore
import com.zafar.ichatai.network.AiException
import com.zafar.ichatai.network.ServerApi
import com.zafar.ichatai.network.ServerConfigStore
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.util.Random

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachmentStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: ServerConfigStore
    private lateinit var store: AttachmentStore

    @Before
    fun setUp() {
        val api = Retrofit.Builder().baseUrl("http://localhost/").addConverterFactory(GsonConverterFactory.create()).build().create(ServerApi::class.java)
        server = ServerConfigStore(context, api)
        store = AttachmentStore(context, server)
    }

    private fun source(name: String, bytes: ByteArray): Uri = Uri.fromFile(File(context.cacheDir, name).apply { writeBytes(bytes) })

    private fun picture(name: String, width: Int, height: Int, format: Bitmap.CompressFormat, paint: (Bitmap) -> Unit): Uri {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also(paint)
        return Uri.fromFile(File(context.cacheDir, name).apply { outputStream().use { bitmap.compress(format, 95, it) } })
    }

    private fun sent(uri: Uri): Bitmap = runBlocking {
        val url = (store.read(uri) as Attachment.Image).dataUrl
        assertTrue(url.startsWith("data:image/jpeg;base64,"))
        val bytes = Base64.decode(url.substringAfter(','), Base64.NO_WRAP)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private inline fun <reified T : AiException> refused(crossinline block: suspend () -> Unit) = runBlocking {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue("got $error", error is T)
    }

    @Test
    fun aSidewaysPhotoIsTurnedUprightAndShrunk() = runBlocking {
        val original = picture("IMG 1,2.JPG", 4000, 3000, Bitmap.CompressFormat.JPEG) { bitmap ->
            bitmap.eraseColor(Color.BLUE)
            bitmap.setPixels(IntArray(1000 * 3000) { Color.RED }, 0, 1000, 0, 0, 1000, 3000) // left quarter, becomes the top
        }
        ExifInterface(original.path!!).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "24/1,51/1,0/1")
            saveAttributes()
        }
        val uri = store.add(original)
        assertEquals("IMG 1_2.JPG", uri.attachmentName)
        assertEquals(AttachmentKind.IMAGE, uri.attachmentKind)
        assertNull(ExifInterface(uri.path!!).getAttribute(ExifInterface.TAG_GPS_LATITUDE))

        File(original.path!!).delete() // the app keeps its own copy
        val image = sent(uri)
        assertEquals(1200 to 1600, image.width to image.height)
        assertTrue(Color.red(image.getPixel(600, 100)) > 200)
        assertTrue(Color.blue(image.getPixel(600, 1000)) > 200)
    }

    @Test
    fun aVeryDetailedPhotoStaysBelowTheSizeCap() = runBlocking {
        val random = Random(1)
        val uri = store.add(picture("noise.jpg", 2000, 2000, Bitmap.CompressFormat.JPEG) { bitmap ->
            bitmap.setPixels(IntArray(2000 * 2000) { random.nextInt() or (0xFF shl 24) }, 0, 2000, 0, 0, 2000, 2000)
        })
        assertTrue("${File(uri.path!!).length()}", File(uri.path!!).length() <= AttachmentStore.MAX_IMAGE_BYTES)
    }

    @Test
    fun aTransparentPictureGetsAWhiteBackground() = runBlocking {
        val image = sent(store.add(picture("logo.png", 20, 10, Bitmap.CompressFormat.PNG) { it.eraseColor(Color.TRANSPARENT) }))
        assertEquals(20 to 10, image.width to image.height)
        assertTrue(Color.red(image.getPixel(5, 5)) > 250)
    }

    @Test
    fun theContentDecidesWhatAFileIs() = runBlocking {
        val uri = store.add(source("photo.jpg", "Just text, whatever the name says: سلام".toByteArray()))
        assertEquals(AttachmentKind.TEXT, uri.attachmentKind)
        assertEquals(Attachment.Text("photo.jpg", "Just text, whatever the name says: سلام"), store.read(uri))

        assertEquals("café", AttachmentStore.decodeText("café".toByteArray(charset("windows-1252"))))
        assertEquals("a,b", AttachmentStore.decodeText("a,b".toByteArray(Charsets.UTF_16)))
        assertEquals("x", AttachmentStore.decodeText(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 'x'.code.toByte())))
        refused<AiException.AttachmentUnsupported> { store.add(source("a.zip", byteArrayOf(0x50, 0x4B, 3, 4, 0, 0, 7))) }
        refused<AiException.AttachmentUnreadable> { store.add(source("empty.txt", ByteArray(0))) }
        refused<AiException.AttachmentUnreadable> { store.add(Uri.parse("file:///nowhere/gone.jpg")) }
    }

    @Test
    fun theTotalSizeIsLimited() = runBlocking {
        val first = store.add(source("a.txt", ByteArray(2_000_000) { 'a'.code.toByte() }))
        refused<AiException.AttachmentTooLarge> { store.add(source("b.txt", ByteArray(1_500_000) { 'b'.code.toByte() }), listOf(first)) }
        store.add(source("c.txt", ByteArray(900_000) { 'c'.code.toByte() }), listOf(first))
        assertTrue(context.cacheDir.listFiles()!!.none { it.name.startsWith("attachment") }) // no copies left behind
    }

    @Test
    fun whatTheServerTurnsOffIsRefused() = runBlocking {
        val web = MockWebServer()
        web.enqueue(MockResponse().setBody("""{"features":{"files":false}}"""))
        web.start()
        val api = Retrofit.Builder().baseUrl(web.url("/")).addConverterFactory(GsonConverterFactory.create()).build().create(ServerApi::class.java)
        val config = ServerConfigStore(context, api).apply { refresh() }
        refused<AiException.FeatureOff> { AttachmentStore(context, config).add(source("a.txt", "text".toByteArray())) }
        web.shutdown()
    }

    @Test
    fun onlyItsOwnUnusedFilesAreDeleted() = runBlocking {
        val outside = source("keep.txt", "mine".toByteArray())
        val used = store.add(outside)
        val old = store.add(outside)
        val draft = store.add(outside)
        val longAgo = System.currentTimeMillis() - 48 * 3_600_000L
        listOf(used, old).forEach { File(it.path!!).setLastModified(longAgo) }

        store.prune(listOf(used))
        assertEquals(listOf(true, false, true), listOf(used, old, draft).map { File(it.path!!).exists() })

        val sneaky = Uri.fromFile(File(File(used.path!!).parentFile, "../../cache/keep.txt"))
        store.delete(listOf(outside, sneaky, used))
        assertTrue(File(outside.path!!).exists())
        assertFalse(File(used.path!!).exists())
        assertNull(store.read(used))
    }
}
