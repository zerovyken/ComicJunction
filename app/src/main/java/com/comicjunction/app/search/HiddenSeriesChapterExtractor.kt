package com.comicjunction.app.search

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.comicjunction.app.adblock.AdBlocker
import com.comicjunction.app.adblock.UrlUtils
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.util.Locale

/**
 * Silent off-screen WebView chapter-list extractor used as Tier 2 inside `Source Results`
 * when static OkHttp + Jsoup parsing (including HTMX/Madara/script JSON) finds 0 chapters
 * or hits a bot/JS wall.
 *
 * Heavy assets (images, video, audio, fonts, ads) are blocked so it stays fast and light on RAM.
 * Respects [isPrivate]: clears history/cache and avoids sharing persistent cookies.
 */
object HiddenSeriesChapterExtractor {

    private const val TOTAL_TIMEOUT_MS = 18_000L
    private const val PAGE_FINISH_TIMEOUT_MS = 12_000L
    private const val MOBILE_CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val BLOCKED_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "avif", "gif", "bmp", "ico", "svg",
        "mp4", "webm", "m3u8", "mp3", "ogg", "wav",
        "woff", "woff2", "ttf", "otf", "eot"
    )

    private val EXPAND_CHAPTERS_JS = """
        (function() {
            try {
                var btns = Array.from(document.querySelectorAll('button, a, div[role="button"]'));
                var re = /(show\s*all\s*chapter|all\s*chapter|load\s*more\s*chapter|view\s*all\s*chapter|show\s*more|expand\s*chapter|see\s*all)/i;
                for (var i = 0; i < btns.length; i++) {
                    var el = btns[i];
                    var txt = (el.innerText || el.textContent || '').trim();
                    if (txt.length > 0 && txt.length <= 40 && re.test(txt)) {
                        var style = window.getComputedStyle(el);
                        if (style && style.display !== 'none' && style.visibility !== 'hidden') {
                            el.click();
                            return true;
                        }
                    }
                }
            } catch (e) {}
            return false;
        })();
    """.trimIndent()

    private val EXTRACT_LINKS_JS = """
        (function() {
            try {
                var title = (document.title || '').toLowerCase();
                var body = ((document.body && document.body.innerText) || '').slice(0, 4000).toLowerCase();
                var challenge = (
                    title.indexOf('just a moment') !== -1 ||
                    body.indexOf('verify you are human') !== -1 ||
                    body.indexOf('checking your browser') !== -1 ||
                    document.querySelector('#cf-challenge-running, .cf-turnstile, .g-recaptcha, .h-captcha') !== null
                );
                if (challenge) {
                    return JSON.stringify({ challenge: true, links: [] });
                }
                var out = [];
                var anchors = document.querySelectorAll('a[href]');
                for (var i = 0; i < anchors.length && out.length < 1200; i++) {
                    var a = anchors[i];
                    var href = a.href || a.getAttribute('href') || '';
                    if (!href) continue;
                    var text = (a.innerText || a.textContent || a.getAttribute('title') || '').replace(/\s+/g, ' ').trim();
                    out.push({ h: href, t: text.slice(0, 120) });
                }
                return JSON.stringify({ challenge: false, url: location.href, links: out });
            } catch (e) {
                return JSON.stringify({ challenge: false, url: location.href, links: [] });
            }
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun extract(
        context: Context,
        seriesUrl: String,
        adBlocker: AdBlocker,
        isPrivate: Boolean
    ): SeriesChaptersOutcome {
        val normalized = UrlUtils.normalizeUrl(seriesUrl)
        if (!UrlUtils.isHttpOrHttps(normalized)) {
            return SeriesChaptersOutcome.FallbackToWebView(seriesUrl, "Invalid URL")
        }

        val result = withTimeoutOrNull(TOTAL_TIMEOUT_MS) {
            var webView: WebView? = null
            try {
                val pageLoaded = CompletableDeferred<Boolean>()
                withContext(Dispatchers.Main) {
                    val wv = WebView(context.applicationContext)
                    webView = wv
                    wv.visibility = View.INVISIBLE
                    wv.layout(0, 0, 412, 915)
                    wv.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = !isPrivate
                        databaseEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        cacheMode = if (isPrivate) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                        loadsImagesAutomatically = false
                        blockNetworkImage = true
                        mediaPlaybackRequiresUserGesture = true
                        userAgentString = MOBILE_CHROME_UA
                    }
                    if (!isPrivate) {
                        runCatching {
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(wv, false)
                        }
                    }
                    wv.webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString() ?: return null
                            val isMain = request.isForMainFrame
                            if (!isMain) {
                                if (adBlocker.isBlockedUrl(reqUrl)) {
                                    return adBlocker.createEmptyResponse()
                                }
                                val path = request.url.path?.lowercase(Locale.ROOT).orEmpty()
                                val ext = path.substringAfterLast('.', "")
                                if (ext in BLOCKED_EXTENSIONS) {
                                    return adBlocker.createEmptyResponse()
                                }
                            }
                            return null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!pageLoaded.isCompleted) {
                                pageLoaded.complete(true)
                            }
                        }
                    }
                    wv.loadUrl(normalized)
                }

                withTimeoutOrNull(PAGE_FINISH_TIMEOUT_MS) {
                    pageLoaded.await()
                }
                delay(1_100L)

                val activeWebView = webView
                    ?: return@withTimeoutOrNull SeriesChaptersOutcome.FallbackToWebView(normalized, "WebView unavailable")

                // Best-effort tap on "Show all chapters" / "Load more" buttons (e.g. WeebCentral/scans)
                val expanded = evaluateJs(activeWebView, EXPAND_CHAPTERS_JS)?.trim()?.equals("true", true) == true
                if (expanded) {
                    delay(1_400L)
                }

                // First read, plus one short retry if SPA hydration is still settling
                var outcome = parseJsPayload(evaluateJs(activeWebView, EXTRACT_LINKS_JS), normalized)
                if (outcome is SeriesChaptersOutcome.FallbackToWebView && outcome.reason == "No chapters rendered") {
                    delay(1_600L)
                    outcome = parseJsPayload(evaluateJs(activeWebView, EXTRACT_LINKS_JS), normalized)
                }
                outcome
            } catch (_: Exception) {
                SeriesChaptersOutcome.FallbackToWebView(normalized, "Background load failed")
            } finally {
                withContext(Dispatchers.Main) {
                    webView?.let { wv ->
                        runCatching {
                            wv.stopLoading()
                            wv.loadUrl("about:blank")
                            if (isPrivate) {
                                wv.clearCache(true)
                                wv.clearHistory()
                            }
                            wv.removeAllViews()
                            wv.destroy()
                        }
                    }
                }
            }
        }

        return result ?: SeriesChaptersOutcome.FallbackToWebView(normalized, "Timed out")
    }

    private suspend fun evaluateJs(webView: WebView, script: String): String? =
        withContext(Dispatchers.Main) {
            val deferred = CompletableDeferred<String?>()
            runCatching {
                webView.evaluateJavascript(script) { raw ->
                    deferred.complete(decodeJsString(raw))
                }
            }.onFailure {
                deferred.complete(null)
            }
            withTimeoutOrNull(3_000L) { deferred.await() }
        }

    private fun parseJsPayload(rawJson: String?, fallbackUrl: String): SeriesChaptersOutcome {
        if (rawJson.isNullOrBlank()) {
            return SeriesChaptersOutcome.FallbackToWebView(fallbackUrl, "Empty background scan")
        }
        return runCatching {
            val obj = org.json.JSONObject(rawJson)
            if (obj.optBoolean("challenge", false)) {
                return@runCatching SeriesChaptersOutcome.FallbackToWebView(fallbackUrl, "Challenge page")
            }
            val finalUrl = obj.optString("url").takeIf { UrlUtils.isHttpOrHttps(it) } ?: fallbackUrl
            val arr: JSONArray = obj.optJSONArray("links") ?: JSONArray()
            val rawPairs = ArrayList<Pair<String, String>>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val h = item.optString("h")
                val t = item.optString("t")
                if (h.isNotBlank()) rawPairs.add(h to t)
            }
            val chapters = WebSearchClient.filterChapterCandidates(finalUrl, rawPairs)
            if (chapters.isEmpty()) {
                SeriesChaptersOutcome.FallbackToWebView(finalUrl, "No chapters rendered")
            } else {
                SeriesChaptersOutcome.Success(finalUrl, chapters)
            }
        }.getOrElse {
            SeriesChaptersOutcome.FallbackToWebView(fallbackUrl, "Parse failed")
        }
    }

    private fun decodeJsString(raw: String?): String? {
        if (raw == null || raw == "null") return null
        if (raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
            return runCatching {
                org.json.JSONArray("[$raw]").getString(0)
            }.getOrNull()
        }
        return raw
    }
}
