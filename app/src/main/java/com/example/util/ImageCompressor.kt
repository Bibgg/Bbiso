package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Shrinks a picked photo before upload, like most social apps do:
 * square-ish avatars don't need 12 MP originals, and smaller files upload faster on mobile data.
 */
object ImageCompressor {
    private const val MAX_SIDE_PX = 1080
    private const val JPEG_QUALITY = 85

    suspend fun compressForAvatar(context: Context, source: Uri): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decodeScaled(context, source)
                ?: throw IllegalArgumentException("This file isn't a supported image")
            val outFile = File(context.cacheDir, "avatar_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                    throw IllegalStateException("Couldn't process this photo")
                }
            }
            bitmap.recycle()
            Uri.fromFile(outFile)
        }
    }

    private fun decodeScaled(context: Context, source: Uri): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder applies EXIF rotation, so portrait photos stay upright.
            val decoderSource = ImageDecoder.createSource(context.contentResolver, source)
            ImageDecoder.decodeBitmap(decoderSource) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                val largest = maxOf(width, height)
                if (largest > MAX_SIDE_PX) {
                    val scale = MAX_SIDE_PX.toFloat() / largest
                    decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE_PX) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, options) }
        }
    }
}
