package com.comicjunction.app.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.ByteArrayOutputStream

/**
 * Re-encodes downloaded comic pages to WebP lossy with optional width capping.
 * Returns the original bytes unchanged when the re-encoded copy is not smaller.
 */
object WebpCompressor {

    fun compressIfSmaller(rawBytes: ByteArray, preset: CompressionPreset): ByteArray {
        if (preset == CompressionPreset.ORIGINAL || rawBytes.isEmpty()) return rawBytes

        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return rawBytes

            val targetMaxW = preset.maxWidthPx
            var sampleSize = 1
            if (targetMaxW > 0 && srcW > targetMaxW) {
                while ((srcW / (sampleSize * 2)) >= targetMaxW) {
                    sampleSize *= 2
                }
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            var bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return rawBytes

            try {
                if (targetMaxW > 0 && bitmap.width > targetMaxW) {
                    val ratio = targetMaxW.toFloat() / bitmap.width.toFloat()
                    val newH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(bitmap, targetMaxW, newH, true)
                    if (scaled !== bitmap) {
                        bitmap.recycle()
                        bitmap = scaled
                    }
                }

                val out = ByteArrayOutputStream(rawBytes.size / 2)
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                val ok = bitmap.compress(format, preset.quality, out)
                if (!ok) return rawBytes

                val compressed = out.toByteArray()
                if (compressed.isNotEmpty() && compressed.size < rawBytes.size) {
                    compressed
                } else {
                    rawBytes
                }
            } finally {
                bitmap.recycle()
            }
        }.getOrDefault(rawBytes)
    }
}
