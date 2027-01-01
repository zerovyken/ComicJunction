package com.comicjunction.app.mangadex

import androidx.compose.runtime.Immutable

@Immutable
data class MangaDexChapterInfo(
    val id: String,
    val chapterRaw: String,
    val chapterNumber: Int,
    val title: String,
    val pages: Int,
    val mangaId: String
) {
    val webUrl: String
        get() = "https://mangadex.org/chapter/$id"
}

@Immutable
data class MangaDexAtHomePayload(
    val chapterId: String,
    val baseUrl: String,
    val hash: String,
    val imageUrls: List<String>,
    val isDataSaver: Boolean
)

sealed class MangaDexFeedResult {
    data class Success(
        val mangaId: String,
        val chapters: List<MangaDexChapterInfo>
    ) : MangaDexFeedResult()

    data class NoEnglishChapters(
        val mangaId: String,
        val hasExternalEnglish: Boolean,
        val hasOtherLanguages: Boolean
    ) : MangaDexFeedResult()

    data class Failure(
        val message: String,
        val isRateLimited: Boolean = false
    ) : MangaDexFeedResult()
}
