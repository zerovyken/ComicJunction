package com.comicjunction.app.search

import android.net.Uri
import android.webkit.CookieManager
import androidx.compose.runtime.Immutable
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.network.DohDnsResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.TimeUnit

@Immutable
enum class SearchResultKind {
    CHAPTER,
    SERIES
}

@Immutable
data class WebSearchResult(
    val title: String,
    val url: String,
    val domain: String,
    val snippet: String,
    val kind: SearchResultKind,
    val detectedChapter: Int? = null
)

@Immutable
data class SeriesChapterLink(
    val label: String,
    val url: String,
    val chapterNumber: Int? = null
)

sealed interface LiteSearchOutcome {
    data class Success(
        val query: String,
        val results: List<WebSearchResult>,
        val fromCache: Boolean
    ) : LiteSearchOutcome

    data class FallbackToGoogle(
        val query: String,
        val googleUrl: String,
        val reason: String
    ) : LiteSearchOutcome
}

sealed interface SeriesChaptersOutcome {
    data class Success(
        val seriesUrl: String,
        val chapters: List<SeriesChapterLink>
    ) : SeriesChaptersOutcome

    data class FallbackToWebView(
        val url: String,
        val reason: String
    ) : SeriesChaptersOutcome
}

/**
 * Lightweight OkHttp + Jsoup search client (`lite.duckduckgo.com`) with:
 * - Rate-limit pacing (serialized queue, minimum 1.5 s gap between requests)
 * - Short in-memory TTL cache (Private Hub cache kept isolated and cleared on lock)
 * - URL + query-param + title `CHAPTER N` vs `SERIES` classification
 * - Tier 1 chapter-list extraction: static HTML anchors + HTMX/AJAX endpoints
 *   (e.g. WeebCentral `full-chapter-list`) + WordPress Madara `ajax/chapters/` POST
 *   + inline `<script>` JSON payloads
 */
object WebSearchClient {

    private const val MIN_REQUEST_INTERVAL_MS = 1_500L
    private const val CACHE_TTL_MS = 5 * 60_000L
    private const val MAX_CACHE_ENTRIES = 20
    private const val MAX_SEARCH_RESULTS = 15
    private const val MAX_HTML_BYTES = 4 * 1024 * 1024
    private const val MAX_EXTRA_FRAGMENT_FETCHES = 2

    private const val MOBILE_CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val EMPTY_FORM_BODY = "".toRequestBody("application/x-www-form-urlencoded".toMediaType())

    private val CHALLENGE_MARKERS = listOf(
        "anomaly-modal",
        "challenge-form",
        "captcha",
        "verify you are human",
        "g-recaptcha",
        "hcaptcha",
        "cf-challenge",
        "turnstile",
        "checking your browser",
        "just a moment..."
    )

    private val SKIP_PATH_KEYWORDS = listOf(
        "/login", "/signin", "/sign-in", "/signup", "/sign-up", "/register",
        "/account", "/profile", "/settings", "/privacy", "/terms", "/dmca",
        "/contact", "/about", "/faq", "/comment", "/discord", "/auth/"
    )

    private val CHAPTER_TEXT_REGEX = Regex(
        """\b(?:chapter|chap|ch|episode|ep)\.?\s*#?\s*(\d{1,5})(?:\.\d+)?\b""",
        RegexOption.IGNORE_CASE
    )

    // Reject plural/range titles like "Chapters 1-200", "Chapter 1 - 50", "All Chapters"
    private val CHAPTER_RANGE_TITLE_REGEX = Regex(
        """\b(?:chapters|episodes|ch\.?\s*\d+\s*[-–—~to]+\s*\d+|chapter\s*\d+\s*[-–—~]\s*\d+|all\s+chapters)\b""",
        RegexOption.IGNORE_CASE
    )

    private val CHAPTER_PATH_HINT_REGEX = Regex(
        """(?:^|[/?&_=-])(?:chapter|chap|ch|episode|ep)[-_./=]?(\d{1,5})(?:\.\d+)?(?:$|[/?&_=-])""",
        RegexOption.IGNORE_CASE
    )

    private val QUERY_CHAPTER_KEYS = listOf(
        "episode_no", "chapter_no", "chapter", "chap", "ch", "ep", "episode"
    )

    private val SCRIPT_CHAPTER_URL_REGEX = Regex(
        """https?://[^"'\s<>\\)]+?(?:chapter|chap|ch|episode|ep)[-_./=]\d{1,5}[^"'\s<>\\)]*""",
        RegexOption.IGNORE_CASE
    )

    private val requestMutex = Mutex()
    @Volatile
    private var lastRequestMs: Long = 0L

    private data class CachedSearch(
        val timestampMs: Long,
        val results: List<WebSearchResult>
    )

    private val publicCache = LinkedHashMap<String, CachedSearch>(16, 0.75f, true)
    private val privateCache = LinkedHashMap<String, CachedSearch>(16, 0.75f, true)

    private val httpClient: OkHttpClient by lazy {
        com.comicjunction.app.ComicJunctionApp.sharedHttpClient.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    fun buildQuery(title: String, startingChapter: Int): String {
        val cleanTitle = title.trim()
        return if (startingChapter > 0) {
            "$cleanTitle chapter $startingChapter read"
        } else {
            "$cleanTitle read manhwa"
        }
    }

    fun buildGoogleSearchUrl(query: String): String {
        return "https://www.google.com/search?q=${Uri.encode(query)}"
    }

    fun clearPrivateCache() {
        synchronized(privateCache) {
            privateCache.clear()
        }
    }

    suspend fun search(
        query: String,
        isPrivate: Boolean
    ): LiteSearchOutcome = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        val googleUrl = buildGoogleSearchUrl(cleanQuery)
        if (cleanQuery.isEmpty()) {
            return@withContext LiteSearchOutcome.FallbackToGoogle(cleanQuery, googleUrl, "Empty query")
        }

        val cacheKey = cleanQuery.lowercase(Locale.ROOT)
        readCache(cacheKey, isPrivate)?.let { cached ->
            return@withContext LiteSearchOutcome.Success(
                query = cleanQuery,
                results = cached,
                fromCache = true
            )
        }

        val fetchResult: Pair<String?, LiteSearchOutcome.FallbackToGoogle?> = requestMutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - lastRequestMs
            if (elapsed in 0 until MIN_REQUEST_INTERVAL_MS) {
                delay(MIN_REQUEST_INTERVAL_MS - elapsed)
            }
            lastRequestMs = System.currentTimeMillis()

            val ddgUrl = "https://lite.duckduckgo.com/lite/?q=${Uri.encode(cleanQuery)}"
            val request = Request.Builder()
                .url(ddgUrl)
                .header("User-Agent", MOBILE_CHROME_UA)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Referer", "https://lite.duckduckgo.com/")
                .header("Sec-Fetch-Dest", "document")
                .header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Site", "same-origin")
                .get()
                .build()

            try {
                httpClient.newCall(request).execute().use { resp ->
                    if (resp.code != 200) {
                        null to LiteSearchOutcome.FallbackToGoogle(
                            query = cleanQuery,
                            googleUrl = googleUrl,
                            reason = "HTTP ${resp.code}"
                        )
                    } else {
                        val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                        if (contentType.isNotEmpty() && !contentType.contains("html")) {
                            null to LiteSearchOutcome.FallbackToGoogle(
                                query = cleanQuery,
                                googleUrl = googleUrl,
                                reason = "Non-HTML response"
                            )
                        } else {
                            readBodyCapped(resp) to null
                        }
                    }
                }
            } catch (_: Exception) {
                null to LiteSearchOutcome.FallbackToGoogle(
                    query = cleanQuery,
                    googleUrl = googleUrl,
                    reason = "Network error"
                )
            }
        }

        fetchResult.second?.let { return@withContext it }
        val html = fetchResult.first ?: return@withContext LiteSearchOutcome.FallbackToGoogle(
            query = cleanQuery,
            googleUrl = googleUrl,
            reason = "Empty response"
        )

        if (isChallengePage(html)) {
            return@withContext LiteSearchOutcome.FallbackToGoogle(
                query = cleanQuery,
                googleUrl = googleUrl,
                reason = "Rate limited"
            )
        }

        val parsed = parseLiteDdgResults(html)
        if (parsed.isEmpty()) {
            return@withContext LiteSearchOutcome.FallbackToGoogle(
                query = cleanQuery,
                googleUrl = googleUrl,
                reason = "No results"
            )
        }

        writeCache(cacheKey, parsed, isPrivate)
        LiteSearchOutcome.Success(
            query = cleanQuery,
            results = parsed,
            fromCache = false
        )
    }

    /**
     * Tier 1 chapter-list fetcher (OkHttp + Jsoup):
     * 1. Static `<a href>` chapter links
     * 2. HTMX / AJAX chapter list fragments declared in HTML (e.g. `full-chapter-list`)
     * 3. WordPress Madara `ajax/chapters/` POST endpoint (when detected)
     * 4. Inline `<script>` chapter URL extraction
     */
    suspend fun fetchSeriesChapters(
        seriesUrl: String,
        isPrivate: Boolean
    ): SeriesChaptersOutcome = withContext(Dispatchers.IO) {
        val normalized = UrlUtils.normalizeUrl(seriesUrl)
        if (!UrlUtils.isHttpOrHttps(normalized)) {
            return@withContext SeriesChaptersOutcome.FallbackToWebView(seriesUrl, "Invalid URL")
        }

        val cookies = if (isPrivate) {
            null
        } else {
            runCatching { CookieManager.getInstance().getCookie(normalized) }.getOrNull()
        }

        val (finalUrl, html, err) = executeHtmlGet(normalized, cookies, referer = null, isHtmx = false)
        if (err != null || html == null) {
            return@withContext SeriesChaptersOutcome.FallbackToWebView(
                finalUrl ?: normalized,
                err ?: "Network error"
            )
        }
        val pageUrl = finalUrl ?: normalized
        if (isChallengePage(html)) {
            return@withContext SeriesChaptersOutcome.FallbackToWebView(pageUrl, "Challenge page")
        }

        val doc = Jsoup.parse(html, pageUrl)
        val merged = LinkedHashMap<String, SeriesChapterLink>()

        fun mergeAll(list: List<SeriesChapterLink>) {
            for (item in list) {
                val key = UrlUtils.stripFragmentAndTrailingSlash(item.url)?.lowercase(Locale.ROOT)
                    ?: continue
                if (key !in merged) merged[key] = item
            }
        }

        // 1. Static HTML anchors
        mergeAll(parseChaptersFromDocument(doc, pageUrl))

        // 2. Follow HTMX / AJAX chapter-list endpoints declared in HTML (e.g. WeebCentral)
        val fragmentUrls = findChapterFragmentUrls(doc, pageUrl)
        var fetchesUsed = 0
        for (fragUrl in fragmentUrls) {
            if (fetchesUsed >= MAX_EXTRA_FRAGMENT_FETCHES) break
            fetchesUsed++
            val (fragFinal, fragHtml, fragErr) = executeHtmlGet(
                url = fragUrl,
                cookies = cookies,
                referer = pageUrl,
                isHtmx = true
            )
            if (fragErr == null && fragHtml != null && !isChallengePage(fragHtml)) {
                val fragDoc = Jsoup.parse(fragHtml, fragFinal ?: pageUrl)
                mergeAll(parseChaptersFromDocument(fragDoc, pageUrl))
            }
        }

        // 3. WordPress Madara `ajax/chapters/` POST fallback when page uses Madara markers
        if (merged.size < 3 && looksLikeMadaraTheme(html)) {
            val madaraUrl = pageUrl.trimEnd('/') + "/ajax/chapters/"
            val madaraHtml = executeMadaraPost(madaraUrl, cookies, pageUrl)
            if (!madaraHtml.isNullOrBlank() && !isChallengePage(madaraHtml)) {
                val madaraDoc = Jsoup.parse(madaraHtml, pageUrl)
                mergeAll(parseChaptersFromDocument(madaraDoc, pageUrl))
            }
        }

        // 4. Inline <script> chapter URL fallback if DOM still sparse
        if (merged.size < 3) {
            mergeAll(parseChaptersFromScripts(doc, pageUrl))
        }

        if (merged.isEmpty()) {
            return@withContext SeriesChaptersOutcome.FallbackToWebView(
                pageUrl,
                "No static chapter links found"
            )
        }

        SeriesChaptersOutcome.Success(
            seriesUrl = pageUrl,
            chapters = merged.values.toList()
        )
    }

    /**
     * Shared chapter-link classifier & deduplicator used by both static Jsoup parsing
     * and the silent hidden WebView extractor.
     */
    fun filterChapterCandidates(
        baseUrl: String,
        rawLinks: List<Pair<String, String>>
    ): List<SeriesChapterLink> {
        val allowedRoot = UrlUtils.extractRootDomain(baseUrl) ?: return emptyList()
        val baseNorm = UrlUtils.stripFragmentAndTrailingSlash(baseUrl)?.lowercase(Locale.ROOT)
        val basePath = runCatching {
            Uri.parse(baseUrl).path?.trimEnd('/')?.lowercase(Locale.ROOT).orEmpty()
        }.getOrDefault("")

        val seenUrls = HashSet<String>()
        val results = ArrayList<SeriesChapterLink>()

        for ((absUrlRaw, rawText) in rawLinks) {
            val absUrl = absUrlRaw.trim()
            if (absUrl.isEmpty() || absUrl.startsWith("#") ||
                absUrl.startsWith("javascript:", true) || absUrl.startsWith("mailto:", true)
            ) {
                continue
            }
            if (!UrlUtils.isHttpOrHttps(absUrl)) continue
            if (!UrlUtils.isSameSite(absUrl, allowedRoot)) continue

            val cleanKey = UrlUtils.stripFragmentAndTrailingSlash(absUrl)?.lowercase(Locale.ROOT)
                ?: continue
            if (cleanKey == baseNorm) continue

            val pathLower = runCatching {
                Uri.parse(absUrl).path?.lowercase(Locale.ROOT).orEmpty()
            }.getOrDefault("")
            if (SKIP_PATH_KEYWORDS.any { pathLower.contains(it) }) continue

            val text = rawText.replace(Regex("\\s+"), " ").trim()
            val urlCh = extractChapterNumberFlexible(absUrl)
            val textCh = extractChapterFromText(text)
            val looksLikeChildChapterPath =
                basePath.length > 4 &&
                    pathLower.startsWith("$basePath/") &&
                    (urlCh != null || textCh != null)

            val chapterNum = urlCh ?: textCh
            val isLikelyChapter = chapterNum != null && (
                CHAPTER_PATH_HINT_REGEX.containsMatchIn(absUrl) ||
                    extractQueryChapterNumber(absUrl) != null ||
                    CHAPTER_TEXT_REGEX.containsMatchIn(text) ||
                    looksLikeChildChapterPath
                )

            if (!isLikelyChapter) continue
            if (!seenUrls.add(cleanKey)) continue

            results.add(
                SeriesChapterLink(
                    label = buildChapterLabel(text, chapterNum),
                    url = absUrl,
                    chapterNumber = chapterNum
                )
            )
            if (results.size >= 800) break
        }
        return results
    }

    private fun parseLiteDdgResults(html: String): List<WebSearchResult> {
        val doc: Document = Jsoup.parse(html, "https://lite.duckduckgo.com/lite/")
        val out = ArrayList<WebSearchResult>(MAX_SEARCH_RESULTS)
        val seenUrls = HashSet<String>()

        val links = doc.select("a.result-link").ifEmpty {
            doc.select("a[href]")
        }

        for (anchor in links) {
            if (out.size >= MAX_SEARCH_RESULTS) break
            val rawHref = anchor.attr("href").trim()
            if (rawHref.isEmpty()) continue
            val resolvedUrl = resolveDdgRedirect(rawHref) ?: continue
            if (!UrlUtils.isHttpOrHttps(resolvedUrl)) continue

            val domain = UrlUtils.extractHost(resolvedUrl) ?: continue
            if (domain == "duckduckgo.com" || domain.endsWith(".duckduckgo.com")) continue

            val dedupeKey = UrlUtils.stripFragmentAndTrailingSlash(resolvedUrl)?.lowercase(Locale.ROOT)
                ?: continue
            if (!seenUrls.add(dedupeKey)) continue

            val title = anchor.text().trim()
            if (title.isEmpty()) continue

            val snippet = findSnippetForLiteLink(anchor)
            val detectedChapter = extractChapterNumberFlexible(resolvedUrl)
                ?: extractChapterFromTitle(title)
            val kind = if (detectedChapter != null) {
                SearchResultKind.CHAPTER
            } else {
                SearchResultKind.SERIES
            }

            out.add(
                WebSearchResult(
                    title = title,
                    url = resolvedUrl,
                    domain = domain,
                    snippet = snippet,
                    kind = kind,
                    detectedChapter = detectedChapter
                )
            )
        }
        return out
    }

    private fun parseChaptersFromDocument(doc: Document, baseUrl: String): List<SeriesChapterLink> {
        val pairs = doc.select("a[href]").mapNotNull { a ->
            val rawHref = a.attr("href").trim()
            if (rawHref.isEmpty() || rawHref.startsWith("#")) return@mapNotNull null
            val absUrl = a.absUrl("href").trim().ifEmpty { rawHref }
            absUrl to a.text()
        }
        return filterChapterCandidates(baseUrl, pairs)
    }

    private fun findChapterFragmentUrls(doc: Document, baseUrl: String): List<String> {
        val allowedRoot = UrlUtils.extractRootDomain(baseUrl) ?: return emptyList()
        val attrs = listOf("hx-get", "data-hx-get", "data-ajax", "data-chapter-url", "data-url")
        val candidates = LinkedHashSet<String>()
        for (el in doc.select("[hx-get], [data-hx-get], [data-ajax], [data-chapter-url], [data-url]")) {
            val ctx = "${el.id()} ${el.className()}".lowercase(Locale.ROOT)
            for (attr in attrs) {
                val raw = el.attr(attr).trim()
                if (raw.isEmpty()) continue
                val abs = el.absUrl(attr).trim().ifEmpty { raw }
                val lowerAbs = abs.lowercase(Locale.ROOT)
                val looksLikeChapterEndpoint =
                    lowerAbs.contains("chapter") || lowerAbs.contains("episode") ||
                        ctx.contains("chapter") || ctx.contains("episode")
                if (!looksLikeChapterEndpoint) continue
                if (UrlUtils.isHttpOrHttps(abs) && UrlUtils.isSameSite(abs, allowedRoot)) {
                    candidates.add(abs)
                }
            }
        }
        return candidates.toList()
    }

    private fun looksLikeMadaraTheme(html: String): Boolean {
        val lower = html.lowercase(Locale.ROOT)
        return lower.contains("listing-chapters_wrap") ||
            lower.contains("manga-chapters-holder") ||
            lower.contains("wp-manga") ||
            lower.contains("ajax/chapters")
    }

    private fun parseChaptersFromScripts(doc: Document, baseUrl: String): List<SeriesChapterLink> {
        val allowedRoot = UrlUtils.extractRootDomain(baseUrl) ?: return emptyList()
        val pairs = ArrayList<Pair<String, String>>()
        for (script in doc.select("script")) {
            val data = script.data()
            if (data.length < 20) continue
            val lower = data.lowercase(Locale.ROOT)
            if (!lower.contains("chapter") && !lower.contains("episode")) continue
            val unescaped = data.replace("\\/", "/")
            for (match in SCRIPT_CHAPTER_URL_REGEX.findAll(unescaped)) {
                val url = match.value.trimEnd('"', '\'', ',', ';', ')', '}')
                if (!UrlUtils.isHttpOrHttps(url)) continue
                if (!UrlUtils.isSameSite(url, allowedRoot)) continue
                val ch = extractChapterNumberFlexible(url) ?: continue
                pairs.add(url to "Chapter $ch")
                if (pairs.size >= 500) break
            }
            if (pairs.size >= 500) break
        }
        return filterChapterCandidates(baseUrl, pairs)
    }

    private fun executeHtmlGet(
        url: String,
        cookies: String?,
        referer: String?,
        isHtmx: Boolean
    ): Triple<String?, String?, String?> {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", MOBILE_CHROME_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .apply {
                if (!cookies.isNullOrBlank()) header("Cookie", cookies)
                if (!referer.isNullOrBlank()) header("Referer", referer)
                if (isHtmx) {
                    header("HX-Request", "true")
                    header("X-Requested-With", "XMLHttpRequest")
                } else {
                    header("Sec-Fetch-Dest", "document")
                    header("Sec-Fetch-Mode", "navigate")
                    header("Sec-Fetch-Site", "none")
                }
            }
            .get()
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 403 || resp.code == 429 || resp.code == 503 || !resp.isSuccessful) {
                    Triple(resp.request.url.toString(), null, "HTTP ${resp.code}")
                } else {
                    val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                    if (contentType.isNotEmpty() && !contentType.contains("html") && !contentType.contains("xml")) {
                        Triple(resp.request.url.toString(), null, "Unsupported content type")
                    } else {
                        Triple(resp.request.url.toString(), readBodyCapped(resp), null)
                    }
                }
            }
        } catch (_: Exception) {
            Triple(url, null, "Network error")
        }
    }

    private fun executeMadaraPost(
        url: String,
        cookies: String?,
        referer: String
    ): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", MOBILE_CHROME_UA)
            .header("Accept", "text/html, */*; q=0.01")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Referer", referer)
            .header("X-Requested-With", "XMLHttpRequest")
            .apply {
                if (!cookies.isNullOrBlank()) header("Cookie", cookies)
            }
            .post(EMPTY_FORM_BODY)
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else readBodyCapped(resp)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun findSnippetForLiteLink(anchor: org.jsoup.nodes.Element): String {
        val row = anchor.closest("tr") ?: return ""
        var next = row.nextElementSibling()
        var steps = 0
        while (next != null && steps < 2) {
            val snippetEl = next.selectFirst("td.result-snippet, .result-snippet")
            if (snippetEl != null) {
                return snippetEl.text().trim()
            }
            next = next.nextElementSibling()
            steps++
        }
        return ""
    }

    private fun resolveDdgRedirect(rawHref: String): String? {
        val lower = rawHref.lowercase(Locale.ROOT)
        if (lower.contains("/y.js") || lower.contains("ad_domain=") || lower.contains("ad_provider=")) {
            return null
        }
        val candidate = if (rawHref.startsWith("//")) "https:$rawHref" else rawHref
        val parsed = runCatching { Uri.parse(candidate) }.getOrNull() ?: return null

        val host = parsed.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.contains("duckduckgo.com")) {
            val uddg = parsed.getQueryParameter("uddg") ?: return null
            val decoded = runCatching { URLDecoder.decode(uddg, Charsets.UTF_8.name()) }.getOrNull()
                ?: uddg
            val normalized = UrlUtils.normalizeUrl(decoded)
            return if (normalized.lowercase(Locale.ROOT).contains("duckduckgo.com/y.js")) {
                null
            } else {
                normalized
            }
        }
        return if (UrlUtils.isHttpOrHttps(candidate)) candidate else null
    }

    private fun extractQueryChapterNumber(url: String): Int? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        for (key in QUERY_CHAPTER_KEYS) {
            val raw = uri.getQueryParameter(key) ?: continue
            val num = raw.substringBefore('.').toIntOrNull()
            if (num != null && num in 0..99999) return num
        }
        return null
    }

    private fun extractChapterNumberFlexible(url: String): Int? {
        UrlUtils.extractChapterNumber(url)?.let { return it }
        extractQueryChapterNumber(url)?.let { return it }
        val clean = UrlUtils.stripFragmentAndTrailingSlash(url) ?: return null
        val match = CHAPTER_PATH_HINT_REGEX.findAll(clean).lastOrNull()
        val num = match?.groupValues?.getOrNull(1)?.toIntOrNull()
        return if (num != null && num in 0..99999) num else null
    }

    private fun extractChapterFromTitle(title: String): Int? {
        if (title.isBlank()) return null
        if (CHAPTER_RANGE_TITLE_REGEX.containsMatchIn(title)) return null
        return extractChapterFromText(title)
    }

    private fun extractChapterFromText(text: String): Int? {
        if (text.isBlank()) return null
        val match = CHAPTER_TEXT_REGEX.find(text) ?: return null
        val num = match.groupValues.getOrNull(1)?.toIntOrNull()
        return if (num != null && num in 0..99999) num else null
    }

    private val GENERIC_CHAPTER_ANCHOR_LABELS = setOf(
        "start reading",
        "read first",
        "first chapter",
        "begin reading",
        "read now",
        "read chapter",
        "start",
        "open chapter"
    )

    internal fun buildChapterLabel(rawText: String, chapterNum: Int?): String {
        val cleaned = rawText.replace(Regex("\\s+"), " ").trim()
        val normalized = cleaned.lowercase(Locale.ROOT)
        return when {
            chapterNum != null && (cleaned.isEmpty() || normalized in GENERIC_CHAPTER_ANCHOR_LABELS) ->
                "Chapter $chapterNum"
            cleaned.length > 48 && chapterNum != null -> "Chapter $chapterNum"
            cleaned.length > 52 -> cleaned.take(49) + "…"
            else -> cleaned
        }
    }

    private fun isChallengePage(html: String): Boolean {
        val sample = html.take(32_000).lowercase(Locale.ROOT)
        val hasStrongMarker = sample.contains("anomaly-modal") ||
            sample.contains("challenge-form") ||
            sample.contains("cf-challenge") ||
            sample.contains("verify you are human") ||
            sample.contains("g-recaptcha") ||
            sample.contains("hcaptcha") ||
            sample.contains("just a moment...") ||
            sample.contains("checking your browser")
        if (hasStrongMarker) return true
        return html.length < 15_000 && CHALLENGE_MARKERS.any { sample.contains(it) }
    }

    private fun readBodyCapped(resp: okhttp3.Response): String? {
        val body = resp.body ?: return null
        val source = body.source()
        source.request(MAX_HTML_BYTES.toLong())
        val bytes = source.buffer.readByteArray(minOf(source.buffer.size, MAX_HTML_BYTES.toLong()))
        return if (bytes.isEmpty()) null else String(bytes, Charsets.UTF_8)
    }

    private fun readCache(key: String, isPrivate: Boolean): List<WebSearchResult>? {
        val map = if (isPrivate) privateCache else publicCache
        synchronized(map) {
            val entry = map[key] ?: return null
            if (System.currentTimeMillis() - entry.timestampMs > CACHE_TTL_MS) {
                map.remove(key)
                return null
            }
            return entry.results
        }
    }

    private fun writeCache(key: String, results: List<WebSearchResult>, isPrivate: Boolean) {
        val map = if (isPrivate) privateCache else publicCache
        synchronized(map) {
            map[key] = CachedSearch(System.currentTimeMillis(), results)
            while (map.size > MAX_CACHE_ENTRIES) {
                val eldest = map.entries.iterator().next().key
                map.remove(eldest)
            }
        }
    }
}
