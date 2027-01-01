package com.comicjunction.app.download

import android.graphics.BitmapFactory
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

internal object ImageFetchRetry {
    const val MAX_PAGE_BYTES = 18 * 1024 * 1024
    private const val MAX_ATTEMPTS = 3
    private val NON_RETRYABLE_CODES = setOf(400, 401, 403, 404, 410, 451)

    suspend fun fetchWithRetry(
        httpClient: OkHttpClient,
        url: String,
        userAgent: String?,
        cookies: String?,
        refererUrl: String
    ): ByteArray? {
        repeat(MAX_ATTEMPTS) { attempt ->
            var retryAfterHeader: String? = null
            var shouldRetry = true

            val result = runCatching {
                val builder = Request.Builder()
                    .url(url)
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    .header("Referer", refererUrl)
                    .header("Sec-Fetch-Dest", "image")
                    .header("Sec-Fetch-Mode", "no-cors")
                    .header("Sec-Fetch-Site", "cross-site")
                if (!userAgent.isNullOrBlank()) builder.header("User-Agent", userAgent)
                if (!cookies.isNullOrBlank()) builder.header("Cookie", cookies)

                httpClient.newCall(builder.build()).execute().use { response ->
                    if (!response.isSuccessful) {
                        retryAfterHeader = response.header("Retry-After")
                        if (isNonRetryableHttpCode(response.code)) {
                            shouldRetry = false
                        }
                        throw IOException("HTTP ${response.code}")
                    }
                    response.body?.bytes()
                }
            }.getOrNull()

            if (result != null && result.isNotEmpty() && result.size <= MAX_PAGE_BYTES) {
                return result
            }
            if (!shouldRetry || attempt == MAX_ATTEMPTS - 1) {
                return null
            }
            delay(computeRetryDelayMs(attempt, retryAfterHeader))
        }
        return null
    }

    fun isNonRetryableHttpCode(code: Int): Boolean = code in NON_RETRYABLE_CODES

    fun computeRetryDelayMs(attempt: Int, retryAfterHeader: String?): Long {
        val headerSeconds = retryAfterHeader?.trim()?.toLongOrNull()
        if (headerSeconds != null && headerSeconds > 0L) {
            return (headerSeconds * 1_000L).coerceIn(500L, 15_000L)
        }
        return when (attempt) {
            0 -> 400L
            1 -> 1_000L
            else -> 2_000L
        }
    }

    fun isValidImageBytes(bytes: ByteArray): Boolean {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        return opts.outWidth >= 100 && opts.outHeight >= 100
    }
}
