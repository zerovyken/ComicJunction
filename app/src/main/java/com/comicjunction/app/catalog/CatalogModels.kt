package com.comicjunction.app.catalog

import androidx.compose.runtime.Immutable

enum class CatalogSource(
    val label: String,
    val shortLabel: String,
    val baseReferer: String,
    val isNativeReader: Boolean
) {
    MANGADEX("MangaDex", "MangaDex", "https://mangadex.org/", true),
    ANILIST("AniList", "AniList", "https://anilist.co/", false),
    MANGAUPDATES("MangaUpdates", "MU", "https://www.mangaupdates.com/", false)
}

@Immutable
data class CatalogItem(
    val id: String,
    val title: String,
    val description: String,
    val coverUrl: String?,
    val status: String,
    val tags: List<String>,
    val lastChapter: String?,
    val year: Int?,
    val mangadexUrl: String,
    val source: CatalogSource = CatalogSource.MANGADEX
)

@Immutable
data class CatalogGenreTag(
    val id: String,
    val name: String
)

enum class CatalogCategory(val label: String, val orderKey: String, val orderDir: String) {
    POPULAR("Popular", "followedCount", "desc"),
    TOP_RATED("Top Rated", "rating", "desc"),
    LATEST("Latest", "latestUploadedChapter", "desc")
}

// Used exclusively in Private Hub Discover — "safe" is intentionally excluded.
enum class CatalogRatingFilter(
    val label: String,
    val shortLabel: String,
    val apiRatings: List<String>
) {
    ALL("All Mature", "All 18+/Ero", listOf("suggestive", "erotica", "pornographic")),
    SUGGESTIVE("Suggestive", "Suggestive", listOf("suggestive")),
    EROTICA("Erotica", "Erotica", listOf("erotica")),
    ADULT("Adult 18+", "18+", listOf("pornographic")),
    MATURE_ALL("Erotica & 18+", "18+ & Ero", listOf("erotica", "pornographic"))
}

data class CatalogPageResult(
    val items: List<CatalogItem>,
    val total: Int,
    val offset: Int,
    val fromCache: Boolean
)
