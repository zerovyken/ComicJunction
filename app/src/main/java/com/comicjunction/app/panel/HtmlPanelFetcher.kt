package com.comicjunction.app.panel

import android.webkit.CookieManager
import com.comicjunction.app.adblock.AdBlocker
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.network.DohDnsResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * Fast OkHttp + Jsoup pre-flight panel extractor (~150–400 ms, zero WebView spawn).
 *
 * Extracts panel URLs from static/SSR HTML including:
 * - `<img>` lazy attributes (`data-src`, `data-lazy-src`, `data-original`, `srcset`, etc.)
 * - `<picture><source srcset>` and CSS `background-image` / `data-bg`
 * - `<noscript>` fallback HTML
 * - `<script>` hydration / JSON arrays (`ts_reader`, `__NEXT_DATA__`, `__NUXT__`, etc.)
 * - Next / Prev chapter anchor links
 *
 * If the site returns HTTP 403/503, a Cloudflare/Turnstile challenge, or fewer than
 * [minPanelsRequired] panels, returns `null` so `PanelExtractor` falls back
 * to the hidden WebView (`PanelNetworkSniffer` + `PanelScriptAndDomParser`).
 */
object HtmlPanelFetcher {

    private const val MIN_PANELS_DEFAULT = 3
    private const val MAX_HTML_BYTES = 4 * 1024 * 1024 // 4 MB safety cap

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val LAZY_ATTRS = listOf(
        "data-src", "data-lazy-src", "data-original", "data-cfsrc", "data-url",
        "data-full-url", "data-image", "data-echo", "data-src-webp",
        "data-actualsrc", "data-high-res", "data-bg"
    )

    private val BG_URL_PATTERN = Pattern.compile("""url\(\s*['"]?([^'")]+)['"]?\s*\)""", Pattern.CASE_INSENSITIVE)
    private val SCRIPT_IMAGE_URL_PATTERN = Pattern.compile(
        """https?://[^"'\s<>)]+?\.(?:jpe?g|png|webp|avif|bmp)(?:\?[^"'\s<>)]*)?""",
        Pattern.CASE_INSENSITIVE
    )
    private val IMG_EXT_CHECK = Regex("""\.(jpe?g|png|webp|avif|bmp)(\?.*)?$""", RegexOption.IGNORE_CASE)

    private val httpClient: OkHttpClient by lazy {
        com.comicjunction.app.ComicJunctionApp.sharedHttpClient.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    suspend fun tryFetch(
        url: String,
        chapterFallback: Int,
        adBlocker: AdBlocker,
        userAgent: String?,
        desktopMode: Boolean,
        allowedRoot: String?,
        minPanelsRequired: Int = MIN_PANELS_DEFAULT,
        ignoreExisting: Set<String> = emptySet()
    ): PanelChapterData? = withContext(Dispatchers.IO) {
        if (!UrlUtils.isHttpOrHttps(url)) return@withContext null

        val effectiveUa = userAgent?.takeIf { it.isNotBlank() }
            ?: if (desktopMode) DESKTOP_UA else MOBILE_UA

        val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", effectiveUa)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Sec-Fetch-Dest", "document")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Site", "none")
            .apply {
                if (!cookies.isNullOrBlank()) header("Cookie", cookies)
            }
            .get()
            .build()

        val (finalUrl, html, latestCookies) = runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 403 || resp.code == 429 || resp.code == 503) {
                    return@withContext null
                }
                if (!resp.isSuccessful) {
                    return@withContext null
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                if (contentType.isNotEmpty() && !contentType.contains("html") && !contentType.contains("xml")) {
                    return@withContext null
                }
                val bodyBytes = resp.body?.source()?.let { source ->
                    source.request(MAX_HTML_BYTES.toLong())
                    source.buffer.readByteArray(minOf(source.buffer.size, MAX_HTML_BYTES.toLong()))
                } ?: return@withContext null
                val finalReqUrl = resp.request.url.toString()
                val cookieAfter = runCatching {
                    CookieManager.getInstance().getCookie(finalReqUrl)
                }.getOrNull() ?: cookies
                Triple(finalReqUrl, String(bodyBytes, Charsets.UTF_8), cookieAfter)
            }
        }.getOrNull() ?: return@withContext null

        if (looksLikeCloudflareChallenge(html)) {
            return@withContext null
        }

        val doc = runCatching { Jsoup.parse(html, finalUrl) }.getOrNull() ?: return@withContext null
        val extracted = extractCandidateUrls(doc, adBlocker, ignoreExisting)

        if (extracted.size < minPanelsRequired) {
            return@withContext null
        }

        val (nextUrl, prevUrl) = extractNavLinks(doc, finalUrl, allowedRoot)
        val chNum = UrlUtils.extractChapterNumber(finalUrl) ?: chapterFallback

        PanelChapterData(
            sourceUrl = finalUrl,
            chapterNumber = chNum,
            imageUrls = extracted,
            nextUrl = nextUrl,
            prevUrl = prevUrl,
            userAgent = effectiveUa,
            cookies = latestCookies,
            isCloudflare = false
        )
    }

    private fun extractCandidateUrls(
        doc: Document,
        adBlocker: AdBlocker,
        ignoreExisting: Set<String>
    ): List<String> {
        val out = LinkedHashSet<String>()

        fun addCandidate(raw: String?) {
            if (raw.isNullOrBlank()) return
            val cleaned = raw.trim()
                .replace("\\/", "/")
                .let { if (it.startsWith("//")) "https:$it" else it }
            if (cleaned.startsWith("data:") || cleaned.startsWith("blob:") || cleaned.startsWith("javascript:")) return
            val abs = runCatching {
                val base = doc.baseUri()
                if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) cleaned
                else java.net.URI(base).resolve(cleaned).toString()
            }.getOrNull() ?: return
            if (abs in ignoreExisting) return
            if (PanelNetworkSniffer.isLikelyPanelImageUrl(abs, adBlocker = adBlocker)) {
                out.add(abs)
            }
        }

        fun pickSrcset(ss: String?): String? {
            if (ss.isNullOrBlank()) return null
            var bestUrl: String? = null
            var bestW = -1
            ss.split(",").forEach { entry ->
                val parts = entry.trim().split(Regex("""\s+"""))
                if (parts.isEmpty() || parts[0].isBlank()) return@forEach
                val w = parts.getOrNull(1)?.let { desc ->
                    Regex("""(\d+)(w|x)""", RegexOption.IGNORE_CASE).find(desc)?.groupValues?.get(1)?.toIntOrNull()
                } ?: 0
                if (w >= bestW) {
                    bestW = w
                    bestUrl = parts[0]
                }
            }
            return bestUrl
        }

        fun collectFromElement(root: Element) {
            // 1. <img> elements (preferring lazy high-res attributes)
            for (img in root.select("img")) {
                var chosen: String? = null
                for (attr in LAZY_ATTRS) {
                    val v = img.attr(attr).trim()
                    if (v.isNotEmpty() && !v.startsWith("data:") && !v.startsWith("blob:")) {
                        chosen = v
                        break
                    }
                }
                if (chosen.isNullOrBlank()) {
                    val src = img.attr("src").trim()
                    if (src.isNotEmpty() && !src.startsWith("data:") && !src.startsWith("blob:")) {
                        chosen = src
                    }
                }
                if (chosen.isNullOrBlank()) {
                    chosen = pickSrcset(img.attr("data-srcset").ifBlank { img.attr("srcset") })
                }
                if (!chosen.isNullOrBlank()) addCandidate(chosen)
            }

            // 2. <picture><source srcset>
            for (srcEl in root.select("picture source[srcset], picture source[data-srcset]")) {
                val chosen = pickSrcset(srcEl.attr("data-srcset").ifBlank { srcEl.attr("srcset") })
                if (!chosen.isNullOrBlank()) addCandidate(chosen)
            }

            // 3. CSS background-image / data-bg
            for (bgEl in root.select("[style*=background-image], [data-bg]")) {
                val db = bgEl.attr("data-bg")
                if (db.isNotBlank()) addCandidate(db)
                val style = bgEl.attr("style")
                if (style.isNotBlank()) {
                    val m = BG_URL_PATTERN.matcher(style)
                    if (m.find()) addCandidate(m.group(1))
                }
            }
        }

        collectFromElement(doc)

        // 4. <noscript> fallback images
        for (ns in doc.select("noscript")) {
            val innerHtml = ns.data().ifBlank { ns.html() }
            if (innerHtml.isBlank()) continue
            runCatching { Jsoup.parseBodyFragment(innerHtml, doc.baseUri()) }.getOrNull()?.let { frag ->
                collectFromElement(frag)
            }
        }

        // 5. <script> hydration/JSON payloads (ts_reader, __NEXT_DATA__, __NUXT__, etc.)
        for (script in doc.select("script")) {
            val txt = script.data()
            if (txt.length < 30 || txt.length > 800_000) continue
            val id = script.id().lowercase(Locale.ROOT)
            val interesting = id == "__next_data__" ||
                txt.contains("ts_reader") ||
                txt.contains("chapter_images") ||
                txt.contains("imageList") ||
                txt.contains("pages") ||
                txt.contains("__NUXT__") ||
                txt.contains("sources") ||
                txt.contains("images")
            if (!interesting) continue

            val normalized = txt.replace("\\/", "/")
            val m = SCRIPT_IMAGE_URL_PATTERN.matcher(normalized)
            val foundInScript = ArrayList<String>()
            while (m.find()) {
                val cand = m.group(0) ?: continue
                if (IMG_EXT_CHECK.containsMatchIn(cand)) {
                    foundInScript.add(cand)
                }
            }
            if (foundInScript.size >= 3) {
                foundInScript.forEach { addCandidate(it) }
            }
        }

        return out.toList()
    }

    private fun extractNavLinks(
        doc: Document,
        currentUrl: String,
        allowedRoot: String?
    ): Pair<String?, String?> {
        val cleanCur = UrlUtils.stripFragmentAndTrailingSlash(currentUrl)
        var nextUrl: String? = null
        var prevUrl: String? = null

        fun acceptLink(el: Element): String? {
            val href = el.absUrl("href").trim()
            if (!UrlUtils.isHttpOrHttps(href)) return null
            if (UrlUtils.stripFragmentAndTrailingSlash(href) == cleanCur) return null
            val root = UrlUtils.extractRootDomain(href)
            if (allowedRoot != null && root != allowedRoot) return null
            return href
        }

        nextUrl = doc.selectFirst("a[rel=next], link[rel=next], a.next_page, a.ch-next-btn, a.btn-next")
            ?.let(::acceptLink)
        prevUrl = doc.selectFirst("a[rel=prev], link[rel=prev], a.prev_page, a.ch-prev-btn, a.btn-prev")
            ?.let(::acceptLink)

        if (nextUrl == null || prevUrl == null) {
            for (a in doc.select("a[href]")) {
                val text = a.text().trim().lowercase(Locale.ROOT)
                if (text.length > 24) continue
                if (nextUrl == null && (text == "next" || text.contains("next chapter") || text.contains("next ch"))) {
                    nextUrl = acceptLink(a)
                } else if (prevUrl == null && (text == "prev" || text == "previous" || text.contains("prev chapter") || text.contains("previous chapter"))) {
                    prevUrl = acceptLink(a)
                }
                if (nextUrl != null && prevUrl != null) break
            }
        }
        return nextUrl to prevUrl
    }

    private fun looksLikeCloudflareChallenge(html: String): Boolean {
        val sample = if (html.length > 20_000) html.substring(0, 20_000) else html
        val low = sample.lowercase(Locale.ROOT)
        return low.contains("cf-turnstile") ||
            low.contains("challenge-running") ||
            low.contains("just a moment...") ||
            low.contains("checking your browser before accessing") ||
            low.contains("challenges.cloudflare.com")
    }
}
