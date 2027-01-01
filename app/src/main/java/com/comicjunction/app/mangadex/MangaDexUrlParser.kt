package com.comicjunction.app.mangadex

import java.util.Locale

sealed class ParsedMangaDexUrl {
    data class Title(val mangaId: String) : ParsedMangaDexUrl()
    data class Chapter(val chapterId: String) : ParsedMangaDexUrl()
}

object MangaDexUrlParser {

    private val TITLE_REGEX = Regex(
        """https?://(?:www\.)?mangadex\.org/title/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})""",
        RegexOption.IGNORE_CASE
    )

    private val CHAPTER_REGEX = Regex(
        """https?://(?:www\.)?mangadex\.org/chapter/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})""",
        RegexOption.IGNORE_CASE
    )

    fun parse(url: String?): ParsedMangaDexUrl? {
        if (url.isNullOrBlank()) return null
        val trimmed = url.trim()
        CHAPTER_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { id ->
            return ParsedMangaDexUrl.Chapter(id.lowercase(Locale.ROOT))
        }
        TITLE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { id ->
            return ParsedMangaDexUrl.Title(id.lowercase(Locale.ROOT))
        }
        return null
    }

    fun isMangaDexSeriesUrl(url: String?): Boolean = parse(url) != null

    fun parseChapterNumber(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim()
        val parsed = clean.toDoubleOrNull() ?: return null
        return if (parsed >= 0.0) parsed.toInt() else null
    }
}
