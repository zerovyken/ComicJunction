package com.comicjunction.app.data

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.withContext

enum class LibrarySort(val key: String, val label: String) {
    LAST_UPDATED("last_updated", "Last Updated"),
    TITLE_AZ("title_az", "Title A–Z"),
    CHAPTER_DESC("chapter_desc", "Chapter #"),
    UPDATES_FIRST("updates_first", "Updates First");

    companion object {
        fun fromKey(key: String?): LibrarySort =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: LAST_UPDATED
    }
}

enum class AutoScrollPreset(val key: String, val label: String) {
    CONTINUOUS("continuous", "Continuous"),
    CHUNK("chunk", "Chunk");

    companion object {
        fun fromKey(key: String?): AutoScrollPreset =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: CONTINUOUS
    }
}

enum class ExportQuality(
    val key: String,
    val label: String,
    val detail: String,
    val maxWidthPx: Int,
    val jpegQuality: Int
) {
    SHARP("sharp", "Sharp", "Larger file • 1440px • Q92", 1440, 92),
    BALANCED("balanced", "Balanced", "Default • 1200px • Q84", 1200, 84),
    COMPACT("compact", "Compact", "Smallest file • 900px • Q68", 900, 68);

    companion object {
        fun fromKey(key: String?): ExportQuality =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: BALANCED
    }
}
