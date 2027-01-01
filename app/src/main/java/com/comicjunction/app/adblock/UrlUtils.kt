package com.comicjunction.app.adblock

import android.net.Uri
import java.util.Locale

object UrlUtils {

    private val MULTI_PART_TLDS = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk",
        "com.au", "net.au", "org.au",
        "co.jp", "ne.jp", "or.jp",
        "co.kr", "or.kr",
        "com.br", "com.mx", "com.tr", "com.tw", "com.sg", "com.hk",
        "co.in", "net.in", "org.in",
        "co.id", "co.nz", "co.za"
    )

    private val CHAPTER_URL_PATTERNS = listOf(
        Regex("""(?:^|[/?&_=-])(?:chapter|chap|ch|episode|ep)[-_./=]?(\d+)(?:$|[/?&_=-])""", RegexOption.IGNORE_CASE)
    )

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    /**
     * Strips URL fragments (`#...`) and trailing slashes so anchor jumps or
     * canonical trailing-slash redirects are not mistaken for new chapters.
     */
    fun stripFragmentAndTrailingSlash(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val noFragment = url.substringBefore('#').trim()
        if (noFragment.isEmpty()) return null
        return noFragment.trimEnd('/')
    }

    /**
     * Attempts to extract a clear integer chapter number from common manhwa URL formats
     * (e.g., `/chapter-42`, `/ch-105`, `/episode-12`, `?ch=88`).
     */
    fun extractChapterNumber(url: String?): Int? {
        if (url.isNullOrBlank()) return null
        val clean = stripFragmentAndTrailingSlash(url) ?: return null
        for (regex in CHAPTER_URL_PATTERNS) {
            val match = regex.findAll(clean).lastOrNull()
            val num = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (num != null && num in 0..99999) {
                return num
            }
        }
        return null
    }

    /**
     * Replaces an explicit chapter number keyword in [url] (e.g. `/chapter-1` -> `/chapter-8`)
     * when the saved chapter number is ahead/different from a stale URL.
     * Returns [url] unchanged if no clear chapter keyword is found.
     */
    fun replaceChapterInUrl(url: String, targetChapter: Int): String {
        if (targetChapter <= 0 || url.isBlank()) return url
        for (regex in CHAPTER_URL_PATTERNS) {
            val match = regex.findAll(url).lastOrNull() ?: continue
            val group = match.groups[1] ?: continue
            val existingNum = group.value.toIntOrNull() ?: continue
            if (existingNum == targetChapter) return url
            val range = group.range
            return url.replaceRange(range, targetChapter.toString())
        }
        return url
    }

    fun isHttpOrHttps(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        return (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    }

    fun isValidImageSource(extra: String?): Boolean {
        if (extra.isNullOrBlank()) return false
        val trimmed = extra.trim()
        return isHttpOrHttps(trimmed) || trimmed.startsWith("data:image/", ignoreCase = true)
    }

    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            Uri.parse(url).host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.trimEnd('.')
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * Returns an approximate registrable root domain (e.g. `en.example.co.uk` -> `example.co.uk`,
     * `www.asuracomic.net` -> `asuracomic.net`).
     */
    fun extractRootDomain(hostOrUrl: String?): String? {
        if (hostOrUrl.isNullOrBlank()) return null
        val host = if (hostOrUrl.contains("://")) {
            extractHost(hostOrUrl)
        } else {
            hostOrUrl.lowercase(Locale.ROOT).removePrefix("www.").trimEnd('.')
        } ?: return null

        val parts = host.split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return host

        val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        return if (lastTwo in MULTI_PART_TLDS && parts.size >= 3) {
            "${parts[parts.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }

    fun isSameSite(candidateUrl: String?, allowedRootDomain: String?): Boolean {
        if (allowedRootDomain.isNullOrBlank()) return false
        val candidateRoot = extractRootDomain(candidateUrl) ?: return false
        return candidateRoot.equals(allowedRootDomain, ignoreCase = true)
    }
}
