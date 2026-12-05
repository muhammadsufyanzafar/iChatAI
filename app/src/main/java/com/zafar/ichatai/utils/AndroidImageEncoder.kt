package com.zafar.ichatai.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.zafar.ichatai.ai.ImageEncoder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

/**
 * Memory-safe attachment encoding: bounds-only decode, power-of-two subsampling, scale to ≤ 1024 px,
 * JPEG 80 %, Base64 `data:` URL. Runs on IO; returns null if the image is no longer readable
 * (e.g. a revoked content:// permission after restart).
 */
@Singleton
class AndroidImageEncoder @Inject constructor(
    @ApplicationContext private val context: Context
) : ImageEncoder {

    override suspend fun encode(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sample = 1
            while (bounds.outWidth / sample > MAX_DIMENSION * 2 || bounds.outHeight / sample > MAX_DIMENSION * 2) sample *= 2

            val bitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@withContext null

            val scaled = if (bitmap.width > MAX_DIMENSION || bitmap.height > MAX_DIMENSION) {
                val ratio = min(MAX_DIMENSION.toFloat() / bitmap.width, MAX_DIMENSION.toFloat() / bitmap.height)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                ).also { if (it !== bitmap) bitmap.recycle() }
            } else {
                bitmap
            }
            try {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } finally {
                if (!scaled.isRecycled) scaled.recycle()
            }
        } catch (e: Exception) {
            // SecurityException (revoked permission), FileNotFound, OOM-safe decode failures.
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    private companion object {
        const val MAX_DIMENSION = 1024
        const val JPEG_QUALITY = 80
    }
}
