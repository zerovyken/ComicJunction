package com.comicjunction.app.storage

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

data class CoverStorageStats(
    val coverCount: Int = 0,
    val totalBytes: Long = 0L
)

/**
 * Stores private cover images under `filesDir/private_covers/` with UUID `.bin`
 * filenames and a `.nomedia` file.
 */
class PrivateCoverStorage(context: Context) {

    private val appContext = context.applicationContext

    val coversDir: File
        get() = File(appContext.filesDir, COVERS_DIR_NAME).apply {
            if (!exists()) {
                mkdirs()
            }
            ensureNoMediaFile(this)
        }

    private val httpClient: OkHttpClient by lazy {
        com.comicjunction.app.ComicJunctionApp.sharedHttpClient.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Ensures `private_covers/` and `.nomedia` exist on a background IO thread.
     */
    suspend fun ensureDirectoryReadyAsync() = withContext(Dispatchers.IO) {
        ensureDirectoryReady()
    }

    fun ensureDirectoryReady() {
        val dir = File(appContext.filesDir, COVERS_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        ensureNoMediaFile(dir)
    }

    suspend fun getStorageStats(): CoverStorageStats = withContext(Dispatchers.IO) {
        val dir = File(appContext.filesDir, COVERS_DIR_NAME)
        if (!dir.exists()) return@withContext CoverStorageStats()
        val files = dir.listFiles { file -> file.isFile && file.extension == "bin" }
            ?: return@withContext CoverStorageStats()
        var bytes = 0L
        for (file in files) {
            bytes += file.length()
        }
        CoverStorageStats(coverCount = files.size, totalBytes = bytes)
    }

    private fun ensureNoMediaFile(dir: File) {
        val noMedia = File(dir, NO_MEDIA_FILE)
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
    }

    /**
     * Downloads an image URL (with WebView User-Agent, Cookie, and Referer headers for
     * hotlink/Cloudflare-protected sites) or decodes a base64 `data:` URI, validates that
     * the bytes represent an image, and writes them to
     * `context.filesDir/private_covers/<uuid>.bin`.
     */
    suspend fun saveCoverFromWebView(
        imageSource: String,
        userAgent: String?,
        cookies: String?,
        refererUrl: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val imageBytes = if (imageSource.startsWith("data:", ignoreCase = true)) {
                decodeDataUri(imageSource)
            } else {
                downloadImageBytes(
                    url = imageSource,
                    userAgent = userAgent,
                    cookies = cookies,
                    refererUrl = refererUrl
                )
            }

            if (imageBytes.isEmpty()) {
                throw IOException("Downloaded image is empty")
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IOException("Response is not a valid image")
            }

            val dir = coversDir
            val fileName = "${UUID.randomUUID().toString().replace("-", "").take(16)}.bin"
            val destination = File(dir, fileName)
            val tempFile = File(dir, "$fileName.tmp")

            try {
                tempFile.writeBytes(imageBytes)
                if (!tempFile.renameTo(destination)) {
                    tempFile.copyTo(destination, overwrite = true)
                    tempFile.delete()
                }
            } catch (e: Exception) {
                tempFile.delete()
                throw e
            }

            destination.absolutePath
        }
    }

    /**
     * Safely reads raw bytes of a private cover file only if it resides inside `private_covers`.
     */
    suspend fun readCoverBytes(coverPath: String?): ByteArray? = withContext(Dispatchers.IO) {
        if (coverPath.isNullOrBlank()) return@withContext null
        runCatching {
            val target = File(coverPath).canonicalFile
            val allowedDir = File(appContext.filesDir, COVERS_DIR_NAME).canonicalFile
            if (target.parentFile == allowedDir && target.isFile) {
                val len = target.length()
                if (len in 1..MAX_IMAGE_BYTES.toLong()) target.readBytes() else null
            } else {
                null
            }
        }.getOrNull()
    }

    /**
     * Validates raw image bytes and stores them under
     * `context.filesDir/private_covers/<uuid>.bin` (with `.nomedia`).
     */
    suspend fun saveRawCoverBytes(imageBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (imageBytes.isEmpty() || imageBytes.size > MAX_IMAGE_BYTES) {
                throw IOException("Invalid cover image size")
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IOException("Cover data is not a valid image")
            }
            val dir = coversDir
            val fileName = "${UUID.randomUUID().toString().replace("-", "").take(16)}.bin"
            val destination = File(dir, fileName)
            val tempFile = File(dir, "$fileName.tmp")
            try {
                tempFile.writeBytes(imageBytes)
                if (!tempFile.renameTo(destination)) {
                    tempFile.copyTo(destination, overwrite = true)
                    tempFile.delete()
                }
            } catch (e: Exception) {
                tempFile.delete()
                throw e
            }
            destination.absolutePath
        }
    }

    /**
     * Safely deletes a private cover file only if it resides inside `private_covers`.
     */
    fun deleteCover(coverPath: String?): Boolean {
        if (coverPath.isNullOrBlank()) return false
        return runCatching {
            val target = File(coverPath).canonicalFile
            val allowedDir = File(appContext.filesDir, COVERS_DIR_NAME).canonicalFile
            if (target.parentFile == allowedDir && target.exists()) {
                target.delete()
            } else {
                false
            }
        }.getOrDefault(false)
    }

    private fun downloadImageBytes(
        url: String,
        userAgent: String?,
        cookies: String?,
        refererUrl: String?
    ): ByteArray {
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")

        if (!userAgent.isNullOrBlank()) {
            requestBuilder.header("User-Agent", userAgent)
        }
        if (!cookies.isNullOrBlank()) {
            requestBuilder.header("Cookie", cookies)
        }
        if (!refererUrl.isNullOrBlank()) {
            requestBuilder.header("Referer", refererUrl)
        }

        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Failed to fetch image (HTTP ${response.code})")
            }
            val body = response.body ?: throw IOException("Empty response body")
            val contentLength = body.contentLength()
            if (contentLength > MAX_IMAGE_BYTES) {
                throw IOException("Image exceeds maximum allowed size")
            }
            val bytes = body.bytes()
            if (bytes.size > MAX_IMAGE_BYTES) {
                throw IOException("Image exceeds maximum allowed size")
            }
            return bytes
        }
    }

    companion object {
        private const val COVERS_DIR_NAME = "private_covers"
        private const val NO_MEDIA_FILE = ".nomedia"
        private const val MAX_IMAGE_BYTES = 20 * 1024 * 1024 // 20 MB safety cap

        fun decodeDataUri(dataUri: String): ByteArray {
            val commaIndex = dataUri.indexOf(',')
            if (commaIndex == -1 || commaIndex >= dataUri.lastIndex) {
                throw IOException("Malformed data URI")
            }
            val header = dataUri.substring(0, commaIndex)
            val payload = dataUri.substring(commaIndex + 1)
            return if (header.contains(";base64", ignoreCase = true)) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                throw IOException("Only base64 data URIs are supported")
            }
        }
    }
}
