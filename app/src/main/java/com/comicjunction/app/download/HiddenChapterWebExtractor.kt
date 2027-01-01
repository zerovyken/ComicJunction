package com.comicjunction.app.download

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
import com.comicjunction.app.panel.PanelExtractor
import com.comicjunction.app.panel.PanelNetworkSniffer
import com.comicjunction.app.panel.PanelScriptAndDomParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

internal class HiddenChapterWebExtractor(
    private val appContext: Context,
    private val adBlocker: AdBlocker
) {
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun createHiddenWebView(
        userAgent: String?,
        desktopMode: Boolean
    ): WebView = withContext(Dispatchers.Main) {
        WebView(appContext).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                useWideViewPort = true
                loadWithOverviewMode = true
                cacheMode = WebSettings.LOAD_DEFAULT
                if (!userAgent.isNullOrBlank()) {
                    userAgentString = userAgent
                } else if (desktopMode) {
                    userAgentString = DESKTOP_UA
                }
            }
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)

            // Normal phone dimensions so responsive CSS & IntersectionObserver behave naturally
            val wSpec = View.MeasureSpec.makeMeasureSpec(412, View.MeasureSpec.EXACTLY)
            val hSpec = View.MeasureSpec.makeMeasureSpec(915, View.MeasureSpec.EXACTLY)
            measure(wSpec, hSpec)
            layout(0, 0, 412, 915)
            onResume()
        }
    }

    suspend fun loadAndExtract(
        webView: WebView,
        chapterNumber: Int,
        url: String,
        learnedNextPacked: String?,
        allowedRoot: String?,
        seedUrls: List<String> = emptyList(),
        seedNextUrl: String? = null,
        onUrlsDiscovered: (List<String>) -> Unit = {},
        onScanStatus: (String) -> Unit
    ): ExtractedChapterPayload? {
        val fast = runScanPass(
            webView = webView,
            chapterNumber = chapterNumber,
            url = url,
            learnedNextPacked = learnedNextPacked,
            allowedRoot = allowedRoot,
            seedUrls = seedUrls,
            seedNextUrl = seedNextUrl,
            blockHeavyAssets = true,
            onUrlsDiscovered = onUrlsDiscovered,
            onScanStatus = onScanStatus
        ) ?: return null

        // Rare fallback: site JS may require img.naturalWidth > 0 to populate lazy panels.
        if (fast.isCloudflareChallenge || fast.imageUrls.size >= MIN_IMAGES_WITHOUT_RETRY) {
            return fast
        }

        coroutineContext.ensureActive()
        val retry = runScanPass(
            webView = webView,
            chapterNumber = chapterNumber,
            url = url,
            learnedNextPacked = learnedNextPacked,
            allowedRoot = allowedRoot,
            seedUrls = seedUrls,
            seedNextUrl = seedNextUrl,
            blockHeavyAssets = false,
            onUrlsDiscovered = onUrlsDiscovered,
            onScanStatus = onScanStatus
        ) ?: return fast

        return if (retry.imageUrls.size > fast.imageUrls.size || retry.isCloudflareChallenge) {
            retry
        } else {
            fast
        }
    }

    private suspend fun runScanPass(
        webView: WebView,
        chapterNumber: Int,
        url: String,
        learnedNextPacked: String?,
        allowedRoot: String?,
        seedUrls: List<String>,
        seedNextUrl: String?,
        blockHeavyAssets: Boolean,
        onUrlsDiscovered: (List<String>) -> Unit,
        onScanStatus: (String) -> Unit
    ): ExtractedChapterPayload? {
        val pageLoaded = CompletableDeferred<Unit>()
        val sniffer = PanelNetworkSniffer(pageUrl = url, adBlocker = adBlocker)
        withContext(Dispatchers.Main) {
            webView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    if (request == null) return null
                    val host = request.url?.host
                    if (adBlocker.isBlockedHost(host)) {
                        return adBlocker.createEmptyResponse()
                    }
                    // Record candidate image URLs before blocking heavy downloads so we don't fetch images twice.
                    sniffer.recordIfCandidate(request)
                    if (blockHeavyAssets && PanelExtractor.shouldSkipHeavyAsset(request)) {
                        return adBlocker.createEmptyResponse()
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val target = request?.url?.toString() ?: return true
                    return adBlocker.shouldBlockNavigation(target, allowedRoot)
                }

                override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                    if (!pageLoaded.isCompleted) {
                        pageLoaded.complete(Unit)
                    }
                }
            }
            webView.loadUrl(url)
        }

        val completed = withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MS) { pageLoaded.await() }
        if (completed == null) return null

        delay(450L)
        val extractJs = ChapterImageExtractor.buildExtractJs(learnedNextPacked)

        withContext(Dispatchers.Main) {
            webView.evaluateJavascript(ChapterImageExtractor.PROMOTE_LAZY_ATTRS_JS, null)
            webView.evaluateJavascript(PanelScriptAndDomParser.NUDGE_OBSERVERS_JS, null)
        }
        delay(150L)

        var lastPayload = evalExtract(webView, extractJs)
        if (lastPayload.isCloudflareChallenge) return lastPayload

        val collectedUrls = LinkedHashSet<String>()
        collectedUrls.addAll(seedUrls)
        collectedUrls.addAll(lastPayload.imageUrls)
        collectedUrls.addAll(evalDeepUrls(webView))
        collectedUrls.addAll(sniffer.snapshot())
        var discoveredNextUrl = lastPayload.nextUrl ?: seedNextUrl
        var emittedUrlCount = 0

        fun emitNewUrlsIfReady() {
            if (collectedUrls.size < MIN_IMAGES_WITHOUT_RETRY || collectedUrls.size <= emittedUrlCount) return
            val all = collectedUrls.toList()
            val fresh = all.subList(emittedUrlCount, all.size)
            emittedUrlCount = all.size
            onUrlsDiscovered(fresh)
        }

        // Kick off downloads immediately when step 0 already exposed the chapter!
        emitNewUrlsIfReady()

        // Adaptive step-scroll: fast stride + early-exit when initial extraction already found the chapter.
        var scrollY = 0
        var lastScrollHeight = 0
        var atBottomStableTicks = 0
        var consecutiveNoNewSteps = 0
        val startMs = System.currentTimeMillis()
        var steps = 0

        while (steps < MAX_SCROLL_STEPS && (System.currentTimeMillis() - startMs) < MAX_SCAN_MS) {
            coroutineContext.ensureActive()
            steps++

            onScanStatus("Finding pages for Ch. $chapterNumber (${collectedUrls.size})…")

            val scrollState = evalScrollStep(webView, scrollY)
            if (scrollState != null) {
                val (actualY, vh, sh) = scrollState
                val prevScrollHeight = lastScrollHeight
                lastScrollHeight = maxOf(lastScrollHeight, sh)
                val strideMultiplier = if (consecutiveNoNewSteps >= 2) 1.8f else 1.35f
                val nextStep = (vh * strideMultiplier).toInt().coerceAtLeast(1100)
                scrollY = actualY + nextStep
                val reachedBottom = sh <= vh + 120 || actualY + vh >= sh - 120

                delay(120L)
                withContext(Dispatchers.Main) {
                    webView.evaluateJavascript(ChapterImageExtractor.PROMOTE_LAZY_ATTRS_JS, null)
                    webView.evaluateJavascript(PanelScriptAndDomParser.NUDGE_OBSERVERS_JS, null)
                }
                delay(80L)

                val beforeCount = collectedUrls.size
                lastPayload = evalExtract(webView, extractJs)
                if (lastPayload.isCloudflareChallenge) return lastPayload
                collectedUrls.addAll(lastPayload.imageUrls)
                val deepDue = steps % 3 == 0 || reachedBottom || consecutiveNoNewSteps == PanelExtractor.EARLY_STOP_NO_NEW_STEPS - 1
                if (deepDue) {
                    collectedUrls.addAll(evalDeepUrls(webView))
                }
                collectedUrls.addAll(sniffer.snapshot())
                if (discoveredNextUrl.isNullOrBlank()) discoveredNextUrl = lastPayload.nextUrl
                emitNewUrlsIfReady()

                if (collectedUrls.size == beforeCount) {
                    consecutiveNoNewSteps++
                } else {
                    consecutiveNoNewSteps = 0
                }

                // Stop scrolling promptly when the chapter URLs are already loaded and no new pages appear.
                if (PanelExtractor.shouldStopScanOnStall(collectedUrls.size, consecutiveNoNewSteps)) {
                    break
                }

                if (reachedBottom && sh <= prevScrollHeight.coerceAtLeast(sh)) {
                    if (collectedUrls.size == beforeCount) {
                        atBottomStableTicks++
                        if (atBottomStableTicks >= 2) break
                    } else {
                        atBottomStableTicks = 0
                    }
                    scrollY = -1
                    delay(180L)
                } else {
                    atBottomStableTicks = 0
                }
            } else {
                break
            }
        }

        withContext(Dispatchers.Main) {
            webView.evaluateJavascript(ChapterImageExtractor.PROMOTE_LAZY_ATTRS_JS, null)
            webView.evaluateJavascript(PanelScriptAndDomParser.NUDGE_OBSERVERS_JS, null)
        }
        delay(150L)
        lastPayload = evalExtract(webView, extractJs)
        collectedUrls.addAll(lastPayload.imageUrls)
        collectedUrls.addAll(evalDeepUrls(webView))
        collectedUrls.addAll(sniffer.snapshot())
        if (discoveredNextUrl.isNullOrBlank()) discoveredNextUrl = lastPayload.nextUrl
        emitNewUrlsIfReady()

        return ExtractedChapterPayload(
            imageUrls = collectedUrls.toList(),
            nextUrl = discoveredNextUrl,
            isCloudflareChallenge = lastPayload.isCloudflareChallenge
        )
    }

    private suspend fun evalDeepUrls(webView: WebView): List<String> {
        val rawDeferred = CompletableDeferred<String?>()
        withContext(Dispatchers.Main) {
            webView.evaluateJavascript(PanelScriptAndDomParser.DEEP_SUPPLEMENTAL_EXTRACT_JS) { res ->
                if (!rawDeferred.isCompleted) rawDeferred.complete(res)
            }
        }
        val raw = withTimeoutOrNull(5_000L) { rawDeferred.await() }
        return PanelScriptAndDomParser.parseUrlArray(raw, adBlocker)
    }

    private suspend fun evalScrollStep(webView: WebView, targetY: Int): Triple<Int, Int, Int>? {
        val rawDeferred = CompletableDeferred<String?>()
        val js = ChapterImageExtractor.buildScrollStepJs(targetY)
        withContext(Dispatchers.Main) {
            webView.evaluateJavascript(js) { res ->
                if (!rawDeferred.isCompleted) rawDeferred.complete(res)
            }
        }
        val raw = withTimeoutOrNull(3_000L) { rawDeferred.await() }
        return ChapterImageExtractor.parseScrollState(raw)
    }

    private suspend fun evalExtract(webView: WebView, js: String): ExtractedChapterPayload {
        val rawDeferred = CompletableDeferred<String?>()
        withContext(Dispatchers.Main) {
            webView.evaluateJavascript(js) { res ->
                if (!rawDeferred.isCompleted) rawDeferred.complete(res)
            }
        }
        val raw = withTimeoutOrNull(5_000L) { rawDeferred.await() }
        return ChapterImageExtractor.parseResult(raw, adBlocker)
    }

    companion object {
        private const val PAGE_LOAD_TIMEOUT_MS = 25_000L
        private const val MAX_SCROLL_STEPS = 80
        private const val MAX_SCAN_MS = 25_000L
        private const val MIN_IMAGES_WITHOUT_RETRY = 2
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
