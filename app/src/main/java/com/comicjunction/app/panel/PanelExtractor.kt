package com.comicjunction.app.panel

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Immutable
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.comicjunction.app.adblock.AdBlocker
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.download.ChapterImageExtractor
import com.comicjunction.app.download.ExtractedChapterPayload
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

@Immutable
data class PanelChapterData(
    val sourceUrl: String,
    val chapterNumber: Int,
    val imageUrls: List<String>,
    val nextUrl: String?,
    val prevUrl: String?,
    val userAgent: String?,
    val cookies: String?,
    val isCloudflare: Boolean = false
) {
    fun toExtractedPayload(): ExtractedChapterPayload = ExtractedChapterPayload(
        imageUrls = imageUrls,
        nextUrl = nextUrl,
        isCloudflareChallenge = isCloudflare,
        prevUrl = prevUrl
    )
}

/**
 * Lightweight Hybrid Panel Mode extractor for ComicJunction v2.
 *
 * Strategy:
 * 1. Fast path: reads panels directly from an already-loaded visible WebView (zero extra load).
 * 2. Background path (Next/Prev or cold open): loads target chapter in a short-lived `412x915`
 *    hidden WebView with heavy assets (images, video, audio, fonts, ads) **blocked** inside
 *    `shouldInterceptRequest` so Chromium only runs HTML+JS to discover real panel URLs & cookies—
 *    zero double image download, zero bitmap decode RAM.
 * 3. Smart fallback: if the image-blocked scan returns fewer than 3 panels and is NOT Cloudflare,
 *    automatically retries once with image loading enabled (handles JS `naturalWidth`-gated sites).
 * 4. Always destroys the hidden WebView immediately when done so reading stays light & smooth.
 */
object PanelExtractor {

    private const val PAGE_LOAD_TIMEOUT_MS = 28_000L
    private const val MAX_SCAN_MS = 35_000L
    private const val BASE_SCROLL_STEPS = 80
    private const val MAX_SCROLL_STEPS = 180
    internal const val EARLY_STOP_MIN_PANELS = 8
    internal const val EARLY_STOP_NO_NEW_STEPS = 5
    // Kept at 3 so sites that stitch long chapters into 3-5 merged strips aren't forced into a slow retry
    private const val MIN_PANELS_BEFORE_RETRY = 3
    private const val INITIAL_PARTIAL_MIN_PANELS = 12
    private const val PARTIAL_FALLBACK_MIN_PANELS = 3
    private const val PARTIAL_FALLBACK_DELAY_MS = 2_800L
    private const val PARTIAL_UPDATE_STEP = 8
    private const val MAX_PRECACHE_PANELS = 6

    internal fun shouldStopScanOnStall(foundCount: Int, consecutiveNoNewSteps: Int): Boolean =
        foundCount >= EARLY_STOP_MIN_PANELS && consecutiveNoNewSteps >= EARLY_STOP_NO_NEW_STEPS

    data class RefetchResult(
        val newUrls: List<String>,
        val nextUrl: String?,
        val prevUrl: String?,
        val userAgent: String?,
        val cookies: String?,
        val isCloudflare: Boolean
    )

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val BLOCKED_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "avif", "gif", "bmp", "ico",
        "mp4", "webm", "m3u8", "mp3", "ogg", "wav",
        "woff", "woff2", "ttf", "otf", "eot"
    )

    fun cacheKeyFor(imageUrl: String, isPrivate: Boolean, retryTick: Int = 0): String {
        val prefix = if (isPrivate) "pnl_pv_" else "pnl_"
        return "${prefix}${imageUrl}_$retryTick"
    }

    /**
     * Warms the opening panels of the next chapter into Coil's RAM cache ONLY
     * (`CachePolicy.DISABLED` for disk — zero persistent cache leaks) with bounded
     * parallelism so tapping Next Chapter opens almost instantaneously.
     */
    suspend fun precachePanelsIntoRam(
        context: Context,
        data: PanelChapterData,
        isPrivate: Boolean
    ) {
        val appContext = context.applicationContext
        val loader = appContext.imageLoader
        val targets = data.imageUrls.take(MAX_PRECACHE_PANELS)
        if (targets.isEmpty()) return
        val sem = kotlinx.coroutines.sync.Semaphore(3)
        kotlinx.coroutines.coroutineScope {
            for (imgUrl in targets) {
                launch(Dispatchers.IO) {
                    sem.withPermit {
                        coroutineContext.ensureActive()
                        val builder = ImageRequest.Builder(appContext)
                            .data(imgUrl)
                            .allowHardware(false)
                            .diskCachePolicy(CachePolicy.DISABLED)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .memoryCacheKey(cacheKeyFor(imgUrl, isPrivate, 0))
                        PanelNetworkSniffer.applyPanelHeaders(
                            builder = builder,
                            imageUrl = imgUrl,
                            refererUrl = data.sourceUrl,
                            userAgent = data.userAgent,
                            cookies = data.cookies
                        )
                        runCatching { loader.execute(builder.build()) }
                    }
                }
            }
        }
    }

    suspend fun extractFromLiveWebView(
        webView: WebView,
        chapterFallback: Int,
        adBlocker: AdBlocker,
        learnedNextPacked: String?,
        learnedPrevPacked: String?
    ): PanelChapterData = withContext(Dispatchers.Main) {
        val currentUrl = webView.url.orEmpty()
        val ua = runCatching { webView.settings.userAgentString }.getOrNull()
        val cookies = runCatching { CookieManager.getInstance().getCookie(currentUrl) }.getOrNull()
        val chapterNum = UrlUtils.extractChapterNumber(currentUrl) ?: chapterFallback

        webView.evaluateJavascript(ChapterImageExtractor.PROMOTE_LAZY_ATTRS_JS, null)
        webView.evaluateJavascript(PanelScriptAndDomParser.NUDGE_OBSERVERS_JS, null)
        delay(220L)

        val extractJs = ChapterImageExtractor.buildExtractJs(learnedNextPacked, learnedPrevPacked)
        val payload = evalExtract(webView, extractJs, adBlocker)
        val deepUrls = evalDeepUrls(webView, adBlocker)
        val merged = PanelScriptAndDomParser.mergeUniqueUrls(payload.imageUrls, deepUrls)

        PanelChapterData(
            sourceUrl = currentUrl,
            chapterNumber = chapterNum,
            imageUrls = merged,
            nextUrl = payload.nextUrl,
            prevUrl = payload.prevUrl,
            userAgent = ua,
            cookies = cookies,
            isCloudflare = payload.isCloudflareChallenge
        )
    }

    suspend fun extractFromUrl(
        context: Context,
        url: String,
        chapterFallback: Int,
        adBlocker: AdBlocker,
        userAgent: String?,
        desktopMode: Boolean,
        learnedNextPacked: String?,
        learnedPrevPacked: String?,
        allowedRoot: String?,
        onProgress: (message: String, foundCount: Int) -> Unit = { _, _ -> },
        onPartialResult: (PanelChapterData) -> Unit = {}
    ): PanelChapterData? {
        var maxEmittedCount = 0
        val forwardPartial: (PanelChapterData) -> Unit = { partial ->
            if (partial.imageUrls.size > maxEmittedCount) {
                maxEmittedCount = partial.imageUrls.size
                onPartialResult(partial)
            }
        }

        // Try fast OkHttp + Jsoup extraction before spawning a WebView.
        onProgress("Finding panels for Ch. ${UrlUtils.extractChapterNumber(url) ?: chapterFallback}…", 0)
        val fastResult = HtmlPanelFetcher.tryFetch(
            url = url,
            chapterFallback = chapterFallback,
            adBlocker = adBlocker,
            userAgent = userAgent,
            desktopMode = desktopMode,
            allowedRoot = allowedRoot,
            minPanelsRequired = MIN_PANELS_BEFORE_RETRY
        )
        if (fastResult != null && fastResult.imageUrls.size >= MIN_PANELS_BEFORE_RETRY) {
            forwardPartial(fastResult)
            return fastResult
        }

        val firstAttempt = runHiddenScan(
            context = context.applicationContext,
            url = url,
            chapterFallback = chapterFallback,
            adBlocker = adBlocker,
            userAgent = userAgent,
            desktopMode = desktopMode,
            learnedNextPacked = learnedNextPacked,
            learnedPrevPacked = learnedPrevPacked,
            allowedRoot = allowedRoot,
            blockHeavyAssets = true,
            onProgress = onProgress,
            onPartialResult = forwardPartial
        )

        if (firstAttempt == null) return null
        if (firstAttempt.isCloudflare || firstAttempt.imageUrls.size >= MIN_PANELS_BEFORE_RETRY) {
            return firstAttempt
        }

        // Rare fallback: site JS may require img.naturalWidth > 0 to reveal lazy panels
        coroutineContext.ensureActive()
        onProgress("Retrying panel scan...", firstAttempt.imageUrls.size)
        val retryAttempt = runHiddenScan(
            context = context.applicationContext,
            url = url,
            chapterFallback = chapterFallback,
            adBlocker = adBlocker,
            userAgent = userAgent,
            desktopMode = desktopMode,
            learnedNextPacked = learnedNextPacked,
            learnedPrevPacked = learnedPrevPacked,
            allowedRoot = allowedRoot,
            blockHeavyAssets = false,
            onProgress = onProgress,
            onPartialResult = forwardPartial
        ) ?: return firstAttempt

        return if (retryAttempt.imageUrls.size > firstAttempt.imageUrls.size || retryAttempt.isCloudflare) {
            retryAttempt
        } else {
            firstAttempt
        }
    }

    /**
     * Re-scans the current chapter URL aggressively looking ONLY for images NOT already
     * in [existingUrls] (ignoring previously found URLs), trying OkHttp + Jsoup first
     * then falling back to hidden WebView with network interception, Shadow DOM/iframe
     * traversal, `<noscript>`, and `<script>` JSON payloads.
     */
    suspend fun refetchMissingPanels(
        context: Context,
        url: String,
        chapterFallback: Int,
        existingUrls: List<String>,
        adBlocker: AdBlocker,
        userAgent: String?,
        desktopMode: Boolean,
        learnedNextPacked: String?,
        learnedPrevPacked: String?,
        allowedRoot: String?,
        onProgress: (message: String, newCount: Int) -> Unit = { _, _ -> }
    ): RefetchResult? {
        val ignoreSet = existingUrls.toSet()

        // Try fast OkHttp + Jsoup delta scan skipping already-found URLs.
        onProgress("Quick ReFetch (OkHttp + Jsoup)...", 0)
        val fastRefetch = HtmlPanelFetcher.tryFetch(
            url = url,
            chapterFallback = chapterFallback,
            adBlocker = adBlocker,
            userAgent = userAgent,
            desktopMode = desktopMode,
            allowedRoot = allowedRoot,
            minPanelsRequired = 1,
            ignoreExisting = ignoreSet
        )
        if (fastRefetch != null && fastRefetch.imageUrls.isNotEmpty()) {
            return RefetchResult(
                newUrls = fastRefetch.imageUrls,
                nextUrl = fastRefetch.nextUrl,
                prevUrl = fastRefetch.prevUrl,
                userAgent = fastRefetch.userAgent,
                cookies = fastRefetch.cookies,
                isCloudflare = false
            )
        }

        val firstPass = runHiddenScan(
            context = context.applicationContext,
            url = url,
            chapterFallback = chapterFallback,
            adBlocker = adBlocker,
            userAgent = userAgent,
            desktopMode = desktopMode,
            learnedNextPacked = learnedNextPacked,
            learnedPrevPacked = learnedPrevPacked,
            allowedRoot = allowedRoot,
            blockHeavyAssets = true,
            onProgress = { msg, found -> onProgress(msg, found) },
            onPartialResult = {},
            ignoreExisting = ignoreSet
        ) ?: return null

        val firstNew = firstPass.imageUrls.filterNot { it in ignoreSet }
        if (firstPass.isCloudflare || firstNew.isNotEmpty()) {
            return RefetchResult(
                newUrls = firstNew,
                nextUrl = firstPass.nextUrl,
                prevUrl = firstPass.prevUrl,
                userAgent = firstPass.userAgent,
                cookies = firstPass.cookies,
                isCloudflare = firstPass.isCloudflare
            )
        }

        // Second pass with heavy assets allowed in case lazy JS checks `naturalWidth > 0`
        coroutineContext.ensureActive()
        onProgress("Deep ReFetch (loading page images)...", 0)
        val secondPass = runHiddenScan(
            context = context.applicationContext,
            url = url,
            chapterFallback = chapterFallback,
            adBlocker = adBlocker,
            userAgent = userAgent,
            desktopMode = desktopMode,
            learnedNextPacked = learnedNextPacked,
            learnedPrevPacked = learnedPrevPacked,
            allowedRoot = allowedRoot,
            blockHeavyAssets = false,
            onProgress = { msg, found -> onProgress(msg, found) },
            onPartialResult = {},
            ignoreExisting = ignoreSet
        ) ?: return RefetchResult(
            newUrls = emptyList(),
            nextUrl = firstPass.nextUrl,
            prevUrl = firstPass.prevUrl,
            userAgent = firstPass.userAgent,
            cookies = firstPass.cookies,
            isCloudflare = firstPass.isCloudflare
        )

        val secondNew = secondPass.imageUrls.filterNot { it in ignoreSet }
        return RefetchResult(
            newUrls = secondNew,
            nextUrl = secondPass.nextUrl ?: firstPass.nextUrl,
            prevUrl = secondPass.prevUrl ?: firstPass.prevUrl,
            userAgent = secondPass.userAgent ?: firstPass.userAgent,
            cookies = secondPass.cookies ?: firstPass.cookies,
            isCloudflare = secondPass.isCloudflare
        )
    }

    fun resolveChapterUrl(
        currentUrl: String,
        extractedUrl: String?,
        targetChapterNumber: Int,
        allowedRoot: String?
    ): String? {
        val cleanCur = UrlUtils.stripFragmentAndTrailingSlash(currentUrl)
        if (!extractedUrl.isNullOrBlank()) {
            val cleanTarget = UrlUtils.stripFragmentAndTrailingSlash(extractedUrl)
            val targetRoot = UrlUtils.extractRootDomain(extractedUrl)
            if (cleanTarget != cleanCur && (allowedRoot == null || targetRoot == allowedRoot)) {
                return extractedUrl
            }
        }
        if (targetChapterNumber >= 0) {
            val replaced = UrlUtils.replaceChapterInUrl(currentUrl, targetChapterNumber)
            if (UrlUtils.stripFragmentAndTrailingSlash(replaced) != cleanCur) {
                return replaced
            }
        }
        return null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun runHiddenScan(
        context: Context,
        url: String,
        chapterFallback: Int,
        adBlocker: AdBlocker,
        userAgent: String?,
        desktopMode: Boolean,
        learnedNextPacked: String?,
        learnedPrevPacked: String?,
        allowedRoot: String?,
        blockHeavyAssets: Boolean,
        onProgress: (message: String, foundCount: Int) -> Unit,
        onPartialResult: (PanelChapterData) -> Unit,
        ignoreExisting: Set<String> = emptySet()
    ): PanelChapterData? {
        var webView: WebView? = null
        val sniffer = PanelNetworkSniffer(pageUrl = url, adBlocker = adBlocker)
        try {
            val pageLoaded = CompletableDeferred<Unit>()
            val wv = withContext(Dispatchers.Main) {
                WebView(context).apply {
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

                    // Normal phone viewport so IntersectionObserver & responsive srcset work naturally
                    val wSpec = View.MeasureSpec.makeMeasureSpec(412, View.MeasureSpec.EXACTLY)
                    val hSpec = View.MeasureSpec.makeMeasureSpec(915, View.MeasureSpec.EXACTLY)
                    measure(wSpec, hSpec)
                    layout(0, 0, 412, 915)
                    onResume()

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            if (request == null) return null
                            val reqUrl = request.url ?: return null
                            if (adBlocker.isBlockedHost(reqUrl.host)) {
                                return adBlocker.createEmptyResponse()
                            }
                            // Capture candidate panel URL BEFORE blocking its body (zero double download)
                            sniffer.recordIfCandidate(request)
                            if (blockHeavyAssets && shouldSkipHeavyAsset(request)) {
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
                    loadUrl(url)
                }
            }
            webView = wv

            val chNum = UrlUtils.extractChapterNumber(url) ?: chapterFallback
            onProgress("Loading Ch. $chNum...", 0)

            val loaded = withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MS) { pageLoaded.await() } ?: return null
            delay(550L)

            val extractJs = ChapterImageExtractor.buildExtractJs(learnedNextPacked, learnedPrevPacked)
            withContext(Dispatchers.Main) {
                wv.evaluateJavascript(ChapterImageExtractor.PROMOTE_LAZY_ATTRS_JS, null)
                wv.evaluateJavascript(PanelScriptAndDomParser.NUDGE_OBSERVERS_JS, null)
            }
            delay(200L)

            var lastPayload = evalExtract(wv, extractJs, adBlocker)
            val initialDeep = evalDeepUrls(wv, adBlocker)
            val resolvedUrl = withContext(Dispatchers.Main) { wv.url ?: url }
            val ua = withContext(Dispatchers.Main) { runCatching { wv.settings.userAgentString }.getOrNull() }
            val cookies = withContext(Dispatchers.Main) {
                runCatching { CookieManager.getInstance().getCookie(resolvedUrl) }.getOrNull()
            }

            if (lastPayload.isCloudflareChallenge) {
                return PanelChapterData(
                    sourceUrl = resolvedUrl,
                    chapterNumber = UrlUtils.extractChapterNumber(resolvedUrl) ?: chNum,
                    imageUrls = emptyList(),
                    nextUrl = null,
                    prevUrl = null,
                    userAgent = ua,
                    cookies = cookies,
                    isCloudflare = true
                )
            }

            val collected = LinkedHashSet<String>()
            fun mergeAll(domUrls: List<String>, deepUrls: List<String>) {
                val merged = PanelScriptAndDomParser.mergeUniqueUrls(
                    domUrls,
                    deepUrls,
                    sniffer.snapshot(),
                    ignore = ignoreExisting
                )
                collected.addAll(merged)
            }
            mergeAll(lastPayload.imageUrls, initialDeep)

            var nextUrl = lastPayload.nextUrl
            var prevUrl = lastPayload.prevUrl
            var hasEmittedPartial = false
            var lastEmittedCount = 0

            suspend fun maybeEmitPartial(stepsSoFar: Int, elapsedMs: Long) {
                if (collected.isEmpty()) return
                val readyForFirst = !hasEmittedPartial && (
                    collected.size >= INITIAL_PARTIAL_MIN_PANELS ||
                        (collected.size >= PARTIAL_FALLBACK_MIN_PANELS &&
                            (stepsSoFar >= 4 || elapsedMs >= PARTIAL_FALLBACK_DELAY_MS))
                    )
                val readyForMore = hasEmittedPartial && (collected.size - lastEmittedCount >= PARTIAL_UPDATE_STEP)
                if (!readyForFirst && !readyForMore) return

                hasEmittedPartial = true
                lastEmittedCount = collected.size
                val latestUrl = withContext(Dispatchers.Main) { wv.url ?: resolvedUrl }
                val latestCookies = withContext(Dispatchers.Main) {
                    runCatching { CookieManager.getInstance().getCookie(latestUrl) }.getOrNull()
                } ?: cookies
                val snapshot = PanelChapterData(
                    sourceUrl = latestUrl,
                    chapterNumber = UrlUtils.extractChapterNumber(latestUrl) ?: chNum,
                    imageUrls = collected.toList(),
                    nextUrl = nextUrl,
                    prevUrl = prevUrl,
                    userAgent = ua,
                    cookies = latestCookies,
                    isCloudflare = false
                )
                withContext(Dispatchers.Main) {
                    onPartialResult(snapshot)
                }
            }

            var scrollY = 0
            var lastScrollHeight = 0
            var atBottomStableTicks = 0
            var consecutiveNoNewSteps = 0
            val startMs = System.currentTimeMillis()
            var steps = 0
            var dynamicMaxSteps = BASE_SCROLL_STEPS

            // Emit immediately if script/JSON/initial DOM already exposed the first batch of panels
            maybeEmitPartial(stepsSoFar = 0, elapsedMs = 0L)

            while (steps < dynamicMaxSteps && (System.currentTimeMillis() - startMs) < MAX_SCAN_MS) {
                coroutineContext.ensureActive()
                steps++
                onProgress(
                    if (ignoreExisting.isNotEmpty()) {
                        if (collected.isEmpty()) "ReFetching missing..." else "Found +${collected.size} new..."
                    } else {
                        if (collected.isEmpty()) "Finding panels..." else "Found ${collected.size} panels..."
                    },
                    collected.size
                )

                val scrollState = evalScrollStep(wv, scrollY) ?: break
                val (actualY, vh, sh) = scrollState
                val prevScrollHeight = lastScrollHeight
                lastScrollHeight = maxOf(lastScrollHeight, sh)
                val strideMultiplier = if (consecutiveNoNewSteps >= 2) 1.75f else 1.25f
                val step = (vh * strideMultiplier).toInt().coerceAtLeast(1050)
                // Dynamically raise step budget for ultra-long chapters
                val estimatedNeeded = ((lastScrollHeight / step.coerceAtLeast(1)) + 8).coerceIn(BASE_SCROLL_STEPS, MAX_SCROLL_STEPS)
                if (estimatedNeeded > dynamicMaxSteps) dynamicMaxSteps = estimatedNeeded

                scrollY = actualY + step
                val reachedBottom = sh <= vh + 120 || actualY + vh >= sh - 120

                delay(120L)
                withContext(Dispatchers.Main) {
                    wv.evaluateJavascript(ChapterImageExtractor.PROMOTE_LAZY_ATTRS_JS, null)
                    wv.evaluateJavascript(PanelScriptAndDomParser.NUDGE_OBSERVERS_JS, null)
                }
                delay(90L)

                val before = collected.size
                lastPayload = evalExtract(wv, extractJs, adBlocker)
                if (lastPayload.isCloudflareChallenge) {
                    return PanelChapterData(
                        sourceUrl = resolvedUrl,
                        chapterNumber = UrlUtils.extractChapterNumber(resolvedUrl) ?: chNum,
                        imageUrls = emptyList(),
                        nextUrl = null,
                        prevUrl = null,
                        userAgent = ua,
                        cookies = cookies,
                        isCloudflare = true
                    )
                }
                val deepDue = steps % 3 == 0 || reachedBottom || consecutiveNoNewSteps == EARLY_STOP_NO_NEW_STEPS - 1
                val stepDeep = if (deepDue) evalDeepUrls(wv, adBlocker) else emptyList()
                mergeAll(lastPayload.imageUrls, stepDeep)
                if (nextUrl.isNullOrBlank()) nextUrl = lastPayload.nextUrl
                if (prevUrl.isNullOrBlank()) prevUrl = lastPayload.prevUrl

                maybeEmitPartial(
                    stepsSoFar = steps,
                    elapsedMs = System.currentTimeMillis() - startMs
                )

                if (collected.size == before) {
                    consecutiveNoNewSteps++
                } else {
                    consecutiveNoNewSteps = 0
                }

                // Exit promptly when initial extraction already discovered the chapter and scrolling adds nothing new
                if (ignoreExisting.isEmpty() && shouldStopScanOnStall(collected.size, consecutiveNoNewSteps)) {
                    break
                }

                if (reachedBottom && sh <= prevScrollHeight.coerceAtLeast(sh)) {
                    if (collected.size == before) {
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
            }

            // Final pass at bottom including full Shadow DOM / iframe / <noscript> / <script> + sniffer
            withContext(Dispatchers.Main) {
                wv.evaluateJavascript(ChapterImageExtractor.PROMOTE_LAZY_ATTRS_JS, null)
                wv.evaluateJavascript(PanelScriptAndDomParser.NUDGE_OBSERVERS_JS, null)
            }
            delay(150L)
            lastPayload = evalExtract(wv, extractJs, adBlocker)
            val finalDeep = evalDeepUrls(wv, adBlocker)
            mergeAll(lastPayload.imageUrls, finalDeep)
            if (nextUrl.isNullOrBlank()) nextUrl = lastPayload.nextUrl
            if (prevUrl.isNullOrBlank()) prevUrl = lastPayload.prevUrl

            val finalUrl = withContext(Dispatchers.Main) { wv.url ?: resolvedUrl }
            val finalCookies = withContext(Dispatchers.Main) {
                runCatching { CookieManager.getInstance().getCookie(finalUrl) }.getOrNull()
            } ?: cookies

            return PanelChapterData(
                sourceUrl = finalUrl,
                chapterNumber = UrlUtils.extractChapterNumber(finalUrl) ?: chNum,
                imageUrls = collected.toList(),
                nextUrl = nextUrl,
                prevUrl = prevUrl,
                userAgent = ua,
                cookies = finalCookies,
                isCloudflare = false
            )
        } finally {
            val toDestroy = webView
            if (toDestroy != null) {
                withContext(Dispatchers.Main) {
                    runCatching {
                        toDestroy.stopLoading()
                        toDestroy.loadUrl("about:blank")
                        toDestroy.destroy()
                    }
                }
            }
        }
    }

    internal fun shouldSkipHeavyAsset(request: WebResourceRequest): Boolean {
        if (request.isForMainFrame) return false
        val accept = request.requestHeaders?.entries
            ?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }
            ?.value
            ?.lowercase()
            .orEmpty()
        if (accept.startsWith("image/") || accept.startsWith("video/") || accept.startsWith("audio/")) {
            return true
        }
        val path = request.url?.path?.lowercase().orEmpty()
        val dot = path.lastIndexOf('.')
        if (dot in 1 until path.lastIndex) {
            val ext = path.substring(dot + 1)
            if (ext in BLOCKED_EXTENSIONS) return true
        }
        return false
    }

    private suspend fun evalExtract(
        webView: WebView,
        js: String,
        adBlocker: AdBlocker
    ): ExtractedChapterPayload = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<String?>()
        webView.evaluateJavascript(js) { res ->
            if (!deferred.isCompleted) deferred.complete(res)
        }
        val raw = withTimeoutOrNull(4_500L) { deferred.await() }
        ChapterImageExtractor.parseResult(raw, adBlocker)
    }

    private suspend fun evalDeepUrls(
        webView: WebView,
        adBlocker: AdBlocker
    ): List<String> = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<String?>()
        webView.evaluateJavascript(PanelScriptAndDomParser.DEEP_SUPPLEMENTAL_EXTRACT_JS) { res ->
            if (!deferred.isCompleted) deferred.complete(res)
        }
        val raw = withTimeoutOrNull(5_000L) { deferred.await() }
        PanelScriptAndDomParser.parseUrlArray(raw, adBlocker)
    }

    private suspend fun evalScrollStep(
        webView: WebView,
        targetY: Int
    ): Triple<Int, Int, Int>? = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<String?>()
        webView.evaluateJavascript(ChapterImageExtractor.buildScrollStepJs(targetY)) { res ->
            if (!deferred.isCompleted) deferred.complete(res)
        }
        val raw = withTimeoutOrNull(3_000L) { deferred.await() }
        ChapterImageExtractor.parseScrollState(raw)
    }
}
