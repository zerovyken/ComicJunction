package com.comicjunction.app.download

import androidx.compose.runtime.Immutable

enum class CompressionPreset(
    val key: String,
    val label: String,
    val summary: String,
    val quality: Int,
    val maxWidthPx: Int
) {
    ORIGINAL(
        key = "original",
        label = "Original",
        summary = "No resizing • Fastest",
        quality = 100,
        maxWidthPx = 0
    ),
    BALANCED(
        key = "balanced",
        label = "Balanced",
        summary = "WebP 80% • 960px max",
        quality = 80,
        maxWidthPx = 960
    ),
    COMPACT(
        key = "compact",
        label = "Compact",
        summary = "WebP 65% • 720px max",
        quality = 65,
        maxWidthPx = 720
    );

    companion object {
        fun fromKey(key: String?): CompressionPreset =
            entries.firstOrNull { it.key == key } ?: BALANCED
    }
}

@Immutable
data class OfflineChapterInfo(
    val manhwaId: Long,
    val isPrivate: Boolean,
    val chapter: Int,
    val pageCount: Int,
    val totalBytes: Long,
    val savedAt: Long,
    val sourceUrl: String
)

@Immutable
data class PublicOfflineStats(
    val seriesCount: Int,
    val chapterCount: Int,
    val totalBytes: Long
)

@Immutable
data class DownloadQueueStatus(
    val isRunning: Boolean = false,
    val manhwaId: Long? = null,
    val isPrivate: Boolean = false,
    val title: String = "",
    val currentChapter: Int = 0,
    val chapterIndex: Int = 0,
    val totalChapters: Int = 0,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val message: String? = null,
    val isError: Boolean = false,
    val completedChapters: Int = 0,
    val failedChapters: Int = 0,
    val savedBytes: Long = 0L,
    val isPaused: Boolean = false,
    val queuedCount: Int = 0
) {
    val fraction: Float
        get() {
            if (!isRunning || totalChapters <= 0) return 0f
            val chBase = (chapterIndex - 1).coerceAtLeast(0).toFloat()
            val pageFrac = if (totalPages > 0) (currentPage.toFloat() / totalPages.toFloat()).coerceIn(0f, 1f) else 0f
            return ((chBase + pageFrac) / totalChapters.toFloat()).coerceIn(0f, 1f)
        }
}

data class ExtractedChapterPayload(
    val imageUrls: List<String>,
    val nextUrl: String?,
    val isCloudflareChallenge: Boolean,
    val prevUrl: String? = null
)
