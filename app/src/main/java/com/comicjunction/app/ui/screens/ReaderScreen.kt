package com.comicjunction.app.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.comicjunction.app.adblock.AdBlockRuleType
import com.comicjunction.app.adblock.AdBlocker
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.adblock.UserAdBlockRule
import com.comicjunction.app.adblock.UserAdBlockRuleStore
import com.comicjunction.app.data.AutoScrollPreset
import com.comicjunction.app.data.ReaderEventBus
import com.comicjunction.app.data.ScrollPosition
import com.comicjunction.app.data.SettingsState
import com.comicjunction.app.data.VolumeKeyCommand
import com.comicjunction.app.download.ChapterImageExtractor
import com.comicjunction.app.download.CompressionPreset
import com.comicjunction.app.download.DownloadQueueStatus
import com.comicjunction.app.download.ExtractedChapterPayload
import com.comicjunction.app.mangadex.MangaDexChapterInfo
import com.comicjunction.app.mangadex.MangaDexFeedResult
import com.comicjunction.app.mangadex.MangaDexReaderClient
import com.comicjunction.app.mangadex.MangaDexUrlParser
import com.comicjunction.app.overlay.OverlayPermissionDialog
import com.comicjunction.app.overlay.OverlayPermissionHelper
import com.comicjunction.app.overlay.OverlayReaderService
import com.comicjunction.app.overlay.OverlaySession
import com.comicjunction.app.overlay.OverlaySourceMode
import com.comicjunction.app.panel.PanelChapterData
import com.comicjunction.app.panel.PanelExtractor
import com.comicjunction.app.ui.ReaderSessionMeta
import com.comicjunction.app.ui.components.DownloadOptionsSheet
import com.comicjunction.app.ui.components.DownloadProgressBanner
import com.comicjunction.app.ui.components.NightModeOverlay
import com.comicjunction.app.ui.components.SetCoverDialog
import com.comicjunction.app.ui.components.TapZonesOverlay
import com.comicjunction.app.ui.components.formatReadTimerCountdown
import com.comicjunction.app.ui.theme.ComicColors
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReaderScreen(
    meta: ReaderSessionMeta,
    initialUrlRaw: String,
    settings: SettingsState,
    adBlocker: AdBlocker,
    isAutoTracking: Boolean,
    sessionDelta: Int,
    onStartAutoTrack: () -> Unit,
    onStopAutoTrack: () -> Unit,
    onAutoIncrementChapter: () -> Unit,
    onAutoDecrementChapter: () -> Unit,
    onAutoSetChapter: (Int) -> Unit,
    onAutoSaveUrl: (String) -> Unit,
    onGetLearnedSelector: (rootDomain: String?, isNext: Boolean) -> String?,
    onSaveLearnedSelector: (rootDomain: String?, isNext: Boolean, selector: String?) -> Unit,
    onIsPromptMuted: () -> Boolean,
    onSetPromptMuted: (Boolean) -> Unit,
    onPickSourceUrl: (String) -> Unit,
    onSaveCover: suspend (
        imageSource: String,
        userAgent: String?,
        cookies: String?,
        refererUrl: String?
    ) -> Result<String>,
    onExitToLibrary: () -> Unit,
    downloadStatus: DownloadQueueStatus = DownloadQueueStatus(),
    hasCurrentOffline: Boolean = false,
    onCompressionChange: (CompressionPreset) -> Unit = {},
    onStartDownload: (
        chapter: Int,
        currentUrl: String,
        payload: ExtractedChapterPayload,
        chapterCount: Int,
        userAgent: String?,
        cookies: String?,
        endChapter: Int?,
        isInitialPayloadComplete: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onCancelDownload: () -> Unit = {},
    onDismissDownloadStatus: () -> Unit = {},
    onOpenOfflineCurrent: () -> Unit = {},
    initialSeriesPanelMode: Boolean = false,
    onSetSeriesPanelMode: (Boolean) -> Unit = {},
    customAdBlockRules: List<UserAdBlockRule> = emptyList(),
    onAddAdBlockRule: (domain: String, type: AdBlockRuleType, value: String) -> UserAdBlockRule? = { _, _, _ -> null },
    onRemoveAdBlockRule: (ruleId: String) -> Unit = {},
    onSearchNewSource: (useDuckDuckGo: Boolean) -> Unit = {},
    onToggleNightMode: () -> Unit = {},
    onLoadScrollPosition: (chapter: Int) -> ScrollPosition? = { null },
    onSaveScrollPosition: (chapter: Int, index: Int, offset: Int) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val viewportHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val isAutoScrollActive by ReaderEventBus.isAutoScrollActive.collectAsState()
    val readTimerRemaining by ReaderEventBus.readTimerRemainingSec.collectAsState()
    val noVolumeModeFlag = remember { AtomicBoolean(settings.noVolumeModeEnabled) }
    noVolumeModeFlag.set(settings.noVolumeModeEnabled)
    var showDownloadSheet by remember { mutableStateOf(false) }

    val isPickMode = meta.isPickSourceMode

    val initialUrl = remember(meta.id, initialUrlRaw) {
        val normalized = UrlUtils.normalizeUrl(initialUrlRaw)
        if (isPickMode || MangaDexUrlParser.isMangaDexSeriesUrl(normalized)) {
            normalized
        } else {
            val urlChapter = UrlUtils.extractChapterNumber(normalized)
            if (urlChapter != null && meta.currentChapter > 0 && urlChapter != meta.currentChapter) {
                UrlUtils.replaceChapterInUrl(normalized, meta.currentChapter)
            } else {
                normalized
            }
        }
    }
    val allowedRootDomain = remember(meta.id, isPickMode) {
        if (isPickMode) null else UrlUtils.extractRootDomain(initialUrl)
    }
    val lastSavedUrlRef = remember(meta.id) { AtomicReference(UrlUtils.normalizeUrl(initialUrlRaw)) }

    val adBlockFlag = remember(meta.id) { AtomicBoolean(settings.adBlockDefaultEnabled) }
    val autoSaveFlag = remember(meta.id) { AtomicBoolean(settings.autoSaveUrlEnabled) }
    val autoTrackingFlag = remember(meta.id) { AtomicBoolean(isAutoTracking) }
    val pickModeFlag = remember(meta.id) { AtomicBoolean(isPickMode) }
    val tapZonesFlag = remember(meta.id) { AtomicBoolean(settings.tapZonesEnabled) }
    val currentChapterRef = remember(meta.id) { AtomicInteger(meta.currentChapter) }
    val customRulesRef = remember(meta.id) { AtomicReference(customAdBlockRules) }
    customRulesRef.set(customAdBlockRules)

    val pendingNavRef = remember(meta.id) { AtomicReference<PendingNavigation?>(null) }
    val lastCapturedRef = remember(meta.id) { AtomicReference<CapturedElement?>(null) }
    val lastCountedUrlRef = remember(meta.id) {
        AtomicReference(UrlUtils.stripFragmentAndTrailingSlash(initialUrl))
    }
    val lastNavTapMsRef = remember(meta.id) { AtomicLong(0L) }

    var adBlockEnabled by rememberSaveable(meta.id) {
        mutableStateOf(settings.adBlockDefaultEnabled)
    }
    adBlockFlag.set(adBlockEnabled)
    autoSaveFlag.set(settings.autoSaveUrlEnabled && !isPickMode)
    autoTrackingFlag.set(isAutoTracking && !isPickMode)
    pickModeFlag.set(isPickMode)
    tapZonesFlag.set(settings.tapZonesEnabled)
    currentChapterRef.set(meta.currentChapter)

    var isToolbarVisible by rememberSaveable(meta.id) {
        mutableStateOf(isPickMode || !settings.autoHideToolbarOnLaunch)
    }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var webViewKey by remember(meta.id) { mutableIntStateOf(0) }
    var webViewError by remember(meta.id) { mutableStateOf<WebViewErrorState?>(null) }
    var currentDisplayUrl by remember(meta.id) { mutableStateOf(initialUrl) }
    var pendingCover by remember { mutableStateOf<PendingCoverCapture?>(null) }
    var pendingPanelAction by remember { mutableStateOf<PendingCoverCapture?>(null) }
    var isSavingCover by remember { mutableStateOf(false) }

    var undoBlockState by remember(meta.id) { mutableStateOf<UndoBlockState?>(null) }
    var cameFromCloudflareRedirect by remember(meta.id) { mutableStateOf(false) }
    var showCloudflareReturnBanner by remember(meta.id) { mutableStateOf(false) }
    val cfRedirectFlag = remember(meta.id) { AtomicBoolean(false) }
    cfRedirectFlag.set(cameFromCloudflareRedirect)

    var swipeBadgeLabel by remember { mutableStateOf<String?>(null) }
    val swipeBadgeJobRef = remember { mutableStateOf<Job?>(null) }

    var manualNavPrompt by remember { mutableStateOf<ManualNavPromptState?>(null) }
    var dontAskAgainChecked by remember { mutableStateOf(false) }

    val webViewRef = remember(meta.id) { mutableStateOf<WebView?>(null) }

    // Hybrid Native Panel Mode state (ComicJunction v2)
    var isPanelMode by rememberSaveable(meta.id) {
        mutableStateOf(!isPickMode && (settings.panelModeDefaultEnabled || initialSeriesPanelMode))
    }
    var panelData by remember(meta.id) { mutableStateOf<PanelChapterData?>(null) }
    var isPanelScanning by remember(meta.id) { mutableStateOf(false) }
    var isExpandingPanels by remember(meta.id) { mutableStateOf(false) }
    var isRefetchingMissing by remember(meta.id) { mutableStateOf(false) }
    var panelScanMessage by remember(meta.id) { mutableStateOf("") }
    var panelErrorMessage by remember(meta.id) { mutableStateOf<String?>(null) }
    var mangaDexChapters by remember(meta.id) { mutableStateOf<List<MangaDexChapterInfo>>(emptyList()) }
    var mangaDexNoEnglish by remember(meta.id) { mutableStateOf<MangaDexFeedResult.NoEnglishChapters?>(null) }
    var prefetchedNextPanel by remember(meta.id) { mutableStateOf<PanelChapterData?>(null) }
    var cachedPrevPanel by remember(meta.id) { mutableStateOf<PanelChapterData?>(null) }
    val panelScanJobRef = remember(meta.id) { mutableStateOf<Job?>(null) }
    val panelPrefetchJobRef = remember(meta.id) { mutableStateOf<Job?>(null) }
    val initialPanelLaunchDone = remember(meta.id) { mutableStateOf(false) }
    val webViewHasLoadedUrlRef = remember(meta.id) { AtomicBoolean(false) }
    var showOverlayPermDialog by remember { mutableStateOf(false) }

    LaunchedEffect(undoBlockState) {
        if (undoBlockState != null) {
            delay(4500L)
            undoBlockState = null
        }
    }

    LaunchedEffect(manualNavPrompt) {
        if (manualNavPrompt != null) {
            dontAskAgainChecked = false
            delay(8500)
            manualNavPrompt = null
        }
    }

    fun persistUrlIfChanged(candidateUrl: String?) {
        if (pickModeFlag.get()) return
        if (
            autoSaveFlag.get() &&
            !candidateUrl.isNullOrBlank() &&
            candidateUrl != lastSavedUrlRef.get() &&
            UrlUtils.isHttpOrHttps(candidateUrl) &&
            UrlUtils.isSameSite(candidateUrl, allowedRootDomain)
        ) {
            lastSavedUrlRef.set(candidateUrl)
            onAutoSaveUrl(candidateUrl)
        }
    }

    fun showSwipeFeedback(label: String) {
        swipeBadgeJobRef.value?.cancel()
        swipeBadgeLabel = label
        swipeBadgeJobRef.value = scope.launch {
            delay(650)
            swipeBadgeLabel = null
        }
    }

    fun tickHaptic() {
        if (settings.hapticsEnabled) {
            hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    fun applyChapterChange(direction: NavDirection, targetUrl: String) {
        val currentCh = currentChapterRef.get()
        val parsedChapter = UrlUtils.extractChapterNumber(targetUrl)
        val shouldUseParsed = parsedChapter != null &&
            parsedChapter != currentCh &&
            abs(parsedChapter - currentCh) <= 50 &&
            when (direction) {
                NavDirection.NEXT -> parsedChapter > currentCh
                NavDirection.PREV -> parsedChapter < currentCh
            }

        if (parsedChapter != null && shouldUseParsed) {
            currentChapterRef.set(parsedChapter)
            onAutoSetChapter(parsedChapter)
        } else {
            when (direction) {
                NavDirection.NEXT -> {
                    currentChapterRef.set(currentCh + 1)
                    onAutoIncrementChapter()
                }
                NavDirection.PREV -> {
                    val nextCh = (currentCh - 1).coerceAtLeast(0)
                    currentChapterRef.set(nextCh)
                    onAutoDecrementChapter()
                }
            }
        }
    }

    fun handleChapterNav(direction: NavDirection, fromSwipe: Boolean = false) {
        if (pickModeFlag.get()) return
        val now = System.currentTimeMillis()
        val prevTap = lastNavTapMsRef.get()
        if (now - prevTap < NAV_TAP_COOLDOWN_MS) return
        lastNavTapMsRef.set(now)
        tickHaptic()

        val wv = webViewRef.value
        val originUrlNorm = UrlUtils.stripFragmentAndTrailingSlash(wv?.url)

        if (!pickModeFlag.get()) {
            pendingNavRef.set(
                PendingNavigation(
                    direction = direction,
                    originUrlNormalized = originUrlNorm,
                    timestampMs = now
                )
            )
        }

        if (fromSwipe) {
            showSwipeFeedback(if (direction == NavDirection.NEXT) "Next ›" else "‹ Prev")
        }

        val arrow = if (direction == NavDirection.NEXT) {
            AdBlocker.ArrowDirection.RIGHT
        } else {
            AdBlocker.ArrowDirection.LEFT
        }
        val learnedPacked = onGetLearnedSelector(allowedRootDomain, direction == NavDirection.NEXT)
        wv?.evaluateJavascript(AdBlocker.buildArrowKeyJs(arrow, learnedPacked), null)
    }

    fun handleUrlTransition(candidateUrl: String?) {
        if (pickModeFlag.get()) return
        val validUrl = candidateUrl ?: return
        val normalizedNew = UrlUtils.stripFragmentAndTrailingSlash(validUrl) ?: return
        if (!UrlUtils.isHttpOrHttps(validUrl)) return
        if (!UrlUtils.isSameSite(validUrl, allowedRootDomain)) return
        if (normalizedNew == lastCountedUrlRef.get()) return

        val pending = pendingNavRef.get()
        val now = System.currentTimeMillis()
        if (pending != null && now - pending.timestampMs <= PENDING_NAV_EXPIRY_MS) {
            if (normalizedNew == pending.originUrlNormalized) return
            if (!pendingNavRef.compareAndSet(pending, null)) return
            lastCountedUrlRef.set(normalizedNew)
            manualNavPrompt = null
            applyChapterChange(pending.direction, validUrl)
            return
        }

        if (pending != null) {
            pendingNavRef.compareAndSet(pending, null)
        }

        if (!autoTrackingFlag.get()) return

        lastCountedUrlRef.set(normalizedNew)
        if (!onIsPromptMuted()) {
            // Pull captured element straight from Kotlin bridge memory (survives full-page reloads!)
            val captured = lastCapturedRef.getAndSet(null)
                ?.takeIf { now - it.timestampMs <= 15_000L }
            manualNavPrompt = ManualNavPromptState(
                newUrl = validUrl,
                capturedSelector = captured?.selector,
                capturedLabel = captured?.label
            )
        }
    }

    val webView = remember(meta.id, webViewKey) {
        val density = context.resources.displayMetrics.density
        val edgeExcludePx = 40f * density
        val minSwipePx = 72f * density
        val tapSlopPx = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()

        var swipeEligible = false
        var tapEligible = false
        var startX = 0f
        var startY = 0f
        var startTime = 0L

        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.parseColor("#0C0C12"))
            isLongClickable = true

            this.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                @Suppress("DEPRECATION")
                databaseEnabled = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                allowFileAccess = false
                allowContentAccess = false
                useWideViewPort = true
                loadWithOverviewMode = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                if (settings.desktopModeEnabled) {
                    userAgentString = DESKTOP_USER_AGENT
                }
            }

            addJavascriptInterface(ReaderJsBridge(lastCapturedRef), JS_BRIDGE_NAME)

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            setOnTouchListener { view, event ->
                if (!pickModeFlag.get()) {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            // A real finger touch inside the WebView cancels any earlier failed
                            // app-button pending nav so clicking the site's own button always
                            // triggers the learn prompt cleanly!
                            pendingNavRef.set(null)

                            val w = view.width.toFloat()
                            val h = view.height.toFloat()
                            startX = event.x
                            startY = event.y
                            startTime = event.eventTime
                            tapEligible = event.pointerCount == 1 && w > 0f && h > 0f
                            swipeEligible = event.pointerCount == 1 &&
                                w > 0f && h > 0f &&
                                startY >= h * 0.56f && startY <= h * 0.94f &&
                                startX >= edgeExcludePx && startX <= (w - edgeExcludePx)
                        }
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            swipeEligible = false
                            tapEligible = false
                        }
                        MotionEvent.ACTION_UP -> {
                            val dx = event.x - startX
                            val dy = event.y - startY
                            val dt = event.eventTime - startTime
                            if (swipeEligible && dt in 1..600 && abs(dx) >= minSwipePx && abs(dx) > abs(dy) * 1.65f) {
                                handleChapterNav(
                                    direction = if (dx < 0f) NavDirection.NEXT else NavDirection.PREV,
                                    fromSwipe = true
                                )
                            } else if (tapEligible && tapZonesFlag.get() &&
                                dt in 1..280 && abs(dx) <= tapSlopPx && abs(dy) <= tapSlopPx
                            ) {
                                val w = view.width.toFloat()
                                val frac = if (w > 0f) startX / w else 0.5f
                                val step = (view.height * 0.65f).toInt().coerceAtLeast(240)
                                when {
                                    frac < 0.28f -> {
                                        ReaderEventBus.setAutoScrollActive(false)
                                        view.scrollBy(0, -step)
                                    }
                                    frac > 0.72f -> {
                                        ReaderEventBus.setAutoScrollActive(false)
                                        view.scrollBy(0, step)
                                    }
                                }
                            }
                            swipeEligible = false
                            tapEligible = false
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            swipeEligible = false
                            tapEligible = false
                        }
                    }
                }
                false
            }

            setOnLongClickListener { view ->
                if (pickModeFlag.get()) return@setOnLongClickListener false
                val wv = view as? WebView ?: return@setOnLongClickListener false
                val hit = wv.hitTestResult
                val isImage = hit.type == WebView.HitTestResult.IMAGE_TYPE ||
                    hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                val extra = hit.extra

                if (isImage && extra != null && UrlUtils.isValidImageSource(extra)) {
                    val imgUrl = extra.trim()
                    val pageUrl = wv.url
                    val cookies = cookieManager.getCookie(imgUrl)
                        ?.takeIf { it.isNotBlank() }
                        ?: pageUrl?.let { cookieManager.getCookie(it) }
                    pendingCover = PendingCoverCapture(
                        imageSource = imgUrl,
                        userAgent = wv.settings.userAgentString,
                        cookies = cookies,
                        refererUrl = pageUrl
                    )
                    true
                } else {
                    false
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (newProgress != loadProgress) loadProgress = newProgress
                    val nowLoading = newProgress < 100
                    if (nowLoading != isLoading) isLoading = nowLoading
                    // Inject early once DOM is mostly ready (Cloudflare/heavy image sites)
                    if (newProgress >= 65 && !pickModeFlag.get()) {
                        view?.evaluateJavascript(AdBlocker.CLICK_CAPTURE_JS, null)
                    }
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    if (adBlockFlag.get()) {
                        val reqUrl = request?.url?.toString()
                        val host = request?.url?.host
                        if (adBlocker.isBlockedHost(host)) {
                            return adBlocker.createEmptyResponse()
                        }
                        if (UserAdBlockRuleStore.isUrlBlockedByRules(
                                rules = customRulesRef.get(),
                                pageRootDomain = allowedRootDomain,
                                targetUrl = reqUrl
                            )
                        ) {
                            return adBlocker.createEmptyResponse()
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val target = request?.url?.toString() ?: return true
                    val domainLock = if (pickModeFlag.get()) null else allowedRootDomain
                    if (adBlockFlag.get()) {
                        if (adBlocker.shouldBlockNavigation(target, domainLock)) {
                            return true
                        }
                    } else if (!UrlUtils.isHttpOrHttps(target)) {
                        return true
                    }
                    return false
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    isLoading = true
                    if (!url.isNullOrBlank() && UrlUtils.isHttpOrHttps(url)) {
                        currentDisplayUrl = url
                        webViewError = null
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame != true) return
                    val desc = error?.description?.toString().orEmpty()
                    // Ignore benign aborts (user navigating away / stopping load / adblock cancel)
                    if (desc.contains("ERR_ABORTED", ignoreCase = true)) return
                    val failingUrl = request.url?.toString().orEmpty().ifBlank { currentDisplayUrl }
                    isLoading = false
                    loadProgress = 100
                    webViewError = WebViewErrorState(
                        code = error?.errorCode ?: WebViewClient.ERROR_UNKNOWN,
                        description = desc.ifBlank { "Unable to load this page" },
                        failingUrl = failingUrl
                    )
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    val crashed = detail?.didCrash() == true
                    val failingUrl = runCatching { view?.url }.getOrNull().orEmpty().ifBlank { currentDisplayUrl }
                    isLoading = false
                    loadProgress = 100
                    webViewError = WebViewErrorState(
                        code = WebViewClient.ERROR_UNKNOWN,
                        description = if (crashed) {
                            "The reader page stopped unexpectedly"
                        } else {
                            "Android closed the page to free memory"
                        },
                        failingUrl = failingUrl,
                        isRendererGone = true
                    )
                    return true
                }

                override fun doUpdateVisitedHistory(
                    view: WebView?,
                    url: String?,
                    isReload: Boolean
                ) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    if (!url.isNullOrBlank()) currentDisplayUrl = url
                    if (!isReload && !pickModeFlag.get()) {
                        handleUrlTransition(url)
                        persistUrlIfChanged(url)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    isLoading = false
                    loadProgress = 100
                    if (!url.isNullOrBlank()) currentDisplayUrl = url

                    if (adBlockFlag.get()) {
                        view?.evaluateJavascript(AdBlocker.COSMETIC_FILTER_JS, null)
                        val pageDomain = UrlUtils.extractRootDomain(url) ?: allowedRootDomain
                        val customCss = UserAdBlockRuleStore.cssSelectorsForDomain(
                            rules = customRulesRef.get(),
                            pageRootDomain = pageDomain
                        )
                        if (customCss.isNotEmpty()) {
                            view?.evaluateJavascript(UserAdBlockRuleStore.buildCustomCssJs(customCss), null)
                        }
                    }
                    if (cfRedirectFlag.get() && !pickModeFlag.get()) {
                        view?.evaluateJavascript(UserAdBlockRuleStore.CHECK_CLOUDFLARE_JS) { result ->
                            val clean = result?.trim()?.trim('"')
                            if (clean == "0" && cfRedirectFlag.get()) {
                                showCloudflareReturnBanner = true
                            }
                        }
                    }
                    if (noVolumeModeFlag.get()) {
                        view?.evaluateJavascript(FORCE_MUTE_JS, null)
                    }
                    if (!pickModeFlag.get()) {
                        view?.evaluateJavascript(AdBlocker.CLICK_CAPTURE_JS, null)
                        handleUrlTransition(url)
                        persistUrlIfChanged(url)
                        if (settings.resumeScrollEnabled) {
                            val saved = onLoadScrollPosition(meta.currentChapter)
                            if (saved != null && saved.offset > 0) {
                                view?.postDelayed({
                                    if (view.scrollY < 40) view.scrollTo(0, saved.offset)
                                }, 350L)
                            }
                        }
                    }
                }
            }

            val urlToLoad = if (webViewKey > 0) currentDisplayUrl else initialUrl
            if (!isPanelMode && UrlUtils.isHttpOrHttps(urlToLoad)) {
                webViewHasLoadedUrlRef.set(true)
                loadUrl(urlToLoad)
            }
        }.also { webViewRef.value = it }
    }

    fun buildMangaDexPanelData(
        chapters: List<MangaDexChapterInfo>,
        index: Int,
        imageUrls: List<String>
    ): PanelChapterData {
        val ch = chapters[index]
        return PanelChapterData(
            sourceUrl = ch.webUrl,
            chapterNumber = ch.chapterNumber,
            imageUrls = imageUrls,
            nextUrl = chapters.getOrNull(index + 1)?.webUrl,
            prevUrl = if (index > 0) chapters.getOrNull(index - 1)?.webUrl else null,
            userAgent = MangaDexReaderClient.USER_AGENT,
            cookies = null,
            isCloudflare = false
        )
    }

    fun scanMangaDexIntoPanelMode(
        targetUrl: String,
        targetChapterHint: Int,
        updateAutoTrackDelta: Int = 0
    ) {
        panelScanJobRef.value?.cancel()
        panelPrefetchJobRef.value?.cancel()
        isExpandingPanels = false
        panelErrorMessage = null
        mangaDexNoEnglish = null
        isPanelScanning = true
        panelScanMessage = "Loading MangaDex chapter list..."

        val useDataSaver = settings.downloadCompressionKey != "original"
        panelScanJobRef.value = scope.launch {
            val chapters = if (mangaDexChapters.isNotEmpty() &&
                MangaDexUrlParser.isMangaDexSeriesUrl(targetUrl)
            ) {
                mangaDexChapters
            } else {
                val mangaId = MangaDexReaderClient.resolveMangaId(targetUrl).getOrElse { err ->
                    isPanelScanning = false
                    panelData = null
                    panelErrorMessage = err.message ?: "Could not load MangaDex series"
                    return@launch
                }
                when (val feed = MangaDexReaderClient.fetchEnglishFeed(mangaId)) {
                    is MangaDexFeedResult.Success -> {
                        mangaDexChapters = feed.chapters
                        feed.chapters
                    }
                    is MangaDexFeedResult.NoEnglishChapters -> {
                        isPanelScanning = false
                        panelData = null
                        mangaDexNoEnglish = feed
                        return@launch
                    }
                    is MangaDexFeedResult.Failure -> {
                        isPanelScanning = false
                        panelData = null
                        panelErrorMessage = feed.message
                        return@launch
                    }
                }
            }

            val targetIdx = MangaDexReaderClient.findChapterIndex(chapters, targetUrl, targetChapterHint)
            if (targetIdx !in chapters.indices) {
                isPanelScanning = false
                panelData = null
                panelErrorMessage = "Chapter not found on MangaDex"
                return@launch
            }

            val chosen = chapters[targetIdx]
            panelScanMessage = "Loading Ch. ${chosen.chapterRaw}..."
            val atHome = MangaDexReaderClient.fetchAtHomePages(
                chapterId = chosen.id,
                useDataSaver = useDataSaver
            ).getOrElse { err ->
                isPanelScanning = false
                panelData = null
                panelErrorMessage = err.message ?: "Could not load pages from MangaDex"
                return@launch
            }

            isPanelScanning = false
            val loaded = buildMangaDexPanelData(chapters, targetIdx, atHome.imageUrls)
            panelData = loaded
            currentDisplayUrl = loaded.sourceUrl
            persistUrlIfChanged(loaded.sourceUrl)

            if (updateAutoTrackDelta != 0 || isAutoTracking) {
                if (chosen.chapterNumber != currentChapterRef.get()) {
                    currentChapterRef.set(chosen.chapterNumber)
                    onAutoSetChapter(chosen.chapterNumber)
                } else if (updateAutoTrackDelta > 0) {
                    currentChapterRef.set(currentChapterRef.get() + 1)
                    onAutoIncrementChapter()
                } else if (updateAutoTrackDelta < 0) {
                    val nextCh = (currentChapterRef.get() - 1).coerceAtLeast(0)
                    currentChapterRef.set(nextCh)
                    onAutoDecrementChapter()
                }
            }
        }
    }

    fun scanUrlIntoPanelMode(
        targetUrl: String,
        targetChapterHint: Int,
        updateAutoTrackDelta: Int = 0
    ) {
        if (MangaDexUrlParser.isMangaDexSeriesUrl(targetUrl)) {
            scanMangaDexIntoPanelMode(targetUrl, targetChapterHint, updateAutoTrackDelta)
            return
        }
        panelScanJobRef.value?.cancel()
        panelPrefetchJobRef.value?.cancel()
        isExpandingPanels = false
        panelErrorMessage = null
        mangaDexNoEnglish = null
        isPanelScanning = true
        panelScanMessage = "Loading Ch. $targetChapterHint..."

        val wv = webViewRef.value
        val ua = runCatching { wv?.settings?.userAgentString }.getOrNull()
        val root = UrlUtils.extractRootDomain(targetUrl) ?: allowedRootDomain
        val learnedNext = onGetLearnedSelector(root, true)
        val learnedPrev = onGetLearnedSelector(root, false)

        panelScanJobRef.value = scope.launch {
            val mergedUrls = LinkedHashSet<String>()
            var shownPartial = false
            var didUpdateChapter = false

            fun applyChapterUpdateIfNeeded(sourceUrl: String) {
                if (didUpdateChapter) return
                didUpdateChapter = true
                val extractedCh = UrlUtils.extractChapterNumber(sourceUrl)
                if (updateAutoTrackDelta != 0 || isAutoTracking) {
                    if (extractedCh != null && extractedCh >= 0 && extractedCh != currentChapterRef.get()) {
                        currentChapterRef.set(extractedCh)
                        onAutoSetChapter(extractedCh)
                    } else if (updateAutoTrackDelta > 0) {
                        currentChapterRef.set(currentChapterRef.get() + 1)
                        onAutoIncrementChapter()
                    } else if (updateAutoTrackDelta < 0) {
                        val nextCh = (currentChapterRef.get() - 1).coerceAtLeast(0)
                        currentChapterRef.set(nextCh)
                        onAutoDecrementChapter()
                    }
                }
            }

            val extracted = PanelExtractor.extractFromUrl(
                context = context,
                url = targetUrl,
                chapterFallback = targetChapterHint,
                adBlocker = adBlocker,
                userAgent = ua,
                desktopMode = settings.desktopModeEnabled,
                learnedNextPacked = learnedNext,
                learnedPrevPacked = learnedPrev,
                allowedRoot = root,
                onProgress = { msg, count ->
                    panelScanMessage = if (shownPartial && count > 0) {
                        "Loaded $count panels — scanning rest..."
                    } else {
                        msg
                    }
                },
                onPartialResult = { partial ->
                    if (!isActive || partial.imageUrls.isEmpty() || partial.isCloudflare) return@extractFromUrl
                    mergedUrls.addAll(partial.imageUrls)
                    val previous = panelData
                    val updated = PanelChapterData(
                        sourceUrl = partial.sourceUrl.ifBlank { previous?.sourceUrl ?: targetUrl },
                        chapterNumber = partial.chapterNumber,
                        imageUrls = mergedUrls.toList(),
                        nextUrl = partial.nextUrl ?: previous?.nextUrl,
                        prevUrl = partial.prevUrl ?: previous?.prevUrl,
                        userAgent = partial.userAgent ?: previous?.userAgent,
                        cookies = partial.cookies ?: previous?.cookies,
                        isCloudflare = false
                    )
                    panelData = updated
                    isPanelScanning = false
                    isExpandingPanels = true
                    panelScanMessage = "Loaded ${mergedUrls.size} panels — scanning rest..."
                    if (!shownPartial) {
                        shownPartial = true
                        currentDisplayUrl = updated.sourceUrl
                        persistUrlIfChanged(updated.sourceUrl)
                        applyChapterUpdateIfNeeded(updated.sourceUrl)
                    }
                }
            )
            isPanelScanning = false
            isExpandingPanels = false
            if (extracted == null) {
                if (!shownPartial) {
                    panelData = null
                    panelErrorMessage = "Timed out loading chapter panels"
                }
            } else if (extracted.isCloudflare) {
                panelData = extracted
                currentDisplayUrl = extracted.sourceUrl
                persistUrlIfChanged(extracted.sourceUrl)
            } else {
                mergedUrls.addAll(extracted.imageUrls)
                val finalData = extracted.copy(imageUrls = mergedUrls.toList())
                panelData = finalData
                currentDisplayUrl = finalData.sourceUrl
                persistUrlIfChanged(finalData.sourceUrl)
                if (finalData.imageUrls.isNotEmpty()) {
                    applyChapterUpdateIfNeeded(finalData.sourceUrl)
                } else {
                    panelErrorMessage = "No comic panels found on this page"
                }
            }
        }
    }

    fun enterPanelModeFromWebView() {
        val wv = webViewRef.value
        val curUrl = wv?.url ?: currentDisplayUrl
        if (!UrlUtils.isHttpOrHttps(curUrl)) {
            Toast.makeText(context, "Wait for page to load first", Toast.LENGTH_SHORT).show()
            return
        }
        panelScanJobRef.value?.cancel()
        panelPrefetchJobRef.value?.cancel()
        prefetchedNextPanel = null
        cachedPrevPanel = null
        panelErrorMessage = null
        webViewError = null
        mangaDexNoEnglish = null
        cameFromCloudflareRedirect = false
        showCloudflareReturnBanner = false
        isExpandingPanels = false
        isPanelMode = true
        onSetSeriesPanelMode(true)
        isPanelScanning = true
        panelScanMessage = "Reading panels from page..."

        // Pause the visible WebView immediately so Chromium stops burning GPU/JS timers
        wv?.onPause()

        // Official MangaDex @Home path bypasses WebView scraping completely
        if (MangaDexUrlParser.isMangaDexSeriesUrl(curUrl)) {
            scanMangaDexIntoPanelMode(curUrl, currentChapterRef.get())
            return
        }

        val root = UrlUtils.extractRootDomain(curUrl) ?: allowedRootDomain
        val learnedNext = onGetLearnedSelector(root, true)
        val learnedPrev = onGetLearnedSelector(root, false)

        panelScanJobRef.value = scope.launch {
            if (wv != null && webViewHasLoadedUrlRef.get()) {
                val quick = PanelExtractor.extractFromLiveWebView(
                    webView = wv,
                    chapterFallback = currentChapterRef.get(),
                    adBlocker = adBlocker,
                    learnedNextPacked = learnedNext,
                    learnedPrevPacked = learnedPrev
                )
                if (quick.isCloudflare) {
                    panelData = quick
                    currentDisplayUrl = quick.sourceUrl
                    isPanelScanning = false
                    return@launch
                }
                if (quick.imageUrls.isNotEmpty()) {
                    // Show visible panels immediately, then ALWAYS run the full image-blocked
                    // step-scroll scan in background so lazy panels past page 11 are streamed in!
                    val merged = LinkedHashSet<String>(quick.imageUrls)
                    panelData = quick
                    currentDisplayUrl = quick.sourceUrl
                    isPanelScanning = false
                    isExpandingPanels = true
                    panelScanMessage = "Finding remaining panels..."

                    val full = PanelExtractor.extractFromUrl(
                        context = context,
                        url = quick.sourceUrl,
                        chapterFallback = quick.chapterNumber,
                        adBlocker = adBlocker,
                        userAgent = quick.userAgent,
                        desktopMode = settings.desktopModeEnabled,
                        learnedNextPacked = learnedNext,
                        learnedPrevPacked = learnedPrev,
                        allowedRoot = root,
                        onProgress = { _, count ->
                            panelScanMessage = if (count > merged.size) {
                                "Loaded $count panels — scanning rest..."
                            } else {
                                "Finding remaining panels..."
                            }
                        },
                        onPartialResult = { partial ->
                            if (!isActive || partial.imageUrls.isEmpty() || partial.isCloudflare) return@extractFromUrl
                            val before = merged.size
                            merged.addAll(partial.imageUrls)
                            if (merged.size > before) {
                                panelData = quick.copy(
                                    imageUrls = merged.toList(),
                                    nextUrl = partial.nextUrl ?: panelData?.nextUrl ?: quick.nextUrl,
                                    prevUrl = partial.prevUrl ?: panelData?.prevUrl ?: quick.prevUrl,
                                    userAgent = partial.userAgent ?: quick.userAgent,
                                    cookies = partial.cookies ?: quick.cookies
                                )
                                panelScanMessage = "Loaded ${merged.size} panels — scanning rest..."
                            }
                        }
                    )
                    if (full != null && !full.isCloudflare) {
                        merged.addAll(full.imageUrls)
                        panelData = quick.copy(
                            imageUrls = merged.toList(),
                            nextUrl = full.nextUrl ?: quick.nextUrl,
                            prevUrl = full.prevUrl ?: quick.prevUrl,
                            userAgent = full.userAgent ?: quick.userAgent,
                            cookies = full.cookies ?: quick.cookies
                        )
                    }
                    isExpandingPanels = false
                    return@launch
                }
            }
            // Fall back to lightweight image-blocked hidden WebView scan
            scanUrlIntoPanelMode(curUrl, currentChapterRef.get())
        }
    }

    fun switchBackToWebView() {
        val wasCloudflare = panelData?.isCloudflare == true
        panelScanJobRef.value?.cancel()
        panelPrefetchJobRef.value?.cancel()
        isPanelScanning = false
        isExpandingPanels = false
        webViewError = null
        val targetUrl = panelData?.sourceUrl ?: currentDisplayUrl
        cameFromCloudflareRedirect = wasCloudflare
        showCloudflareReturnBanner = false
        cfRedirectFlag.set(wasCloudflare)
        isPanelMode = false
        onSetSeriesPanelMode(false)
        val wv = webViewRef.value ?: return
        wv.visibility = View.VISIBLE
        wv.onResume()
        val wvClean = UrlUtils.stripFragmentAndTrailingSlash(wv.url)
        val targetClean = UrlUtils.stripFragmentAndTrailingSlash(targetUrl)
        if ((!webViewHasLoadedUrlRef.get() || wvClean != targetClean) && UrlUtils.isHttpOrHttps(targetUrl)) {
            isLoading = true
            webViewHasLoadedUrlRef.set(true)
            wv.loadUrl(targetUrl)
        }
    }

    fun navigatePanelChapter(direction: NavDirection) {
        val current = panelData
        val baseUrl = current?.sourceUrl ?: currentDisplayUrl
        val curCh = current?.chapterNumber ?: currentChapterRef.get()
        val isMangaDex = MangaDexUrlParser.isMangaDexSeriesUrl(baseUrl)

        if (isMangaDex) {
            val mdxList = mangaDexChapters
            val curId = (MangaDexUrlParser.parse(baseUrl) as? com.comicjunction.app.mangadex.ParsedMangaDexUrl.Chapter)?.chapterId
            val curIdx = mdxList.indexOfFirst { it.id == curId }
            if (curIdx >= 0) {
                val targetIdx = if (direction == NavDirection.NEXT) curIdx + 1 else curIdx - 1
                if (targetIdx !in mdxList.indices) {
                    Toast.makeText(
                        context,
                        if (direction == NavDirection.NEXT) "Already at latest English chapter" else "Already at first English chapter",
                        Toast.LENGTH_SHORT
                    ).show()
                    return
                }
                val targetCh = mdxList[targetIdx]
                if (direction == NavDirection.NEXT) {
                    val cached = prefetchedNextPanel
                    if (cached != null && cached.sourceUrl == targetCh.webUrl) {
                        if (current != null && current.imageUrls.isNotEmpty()) cachedPrevPanel = current
                        prefetchedNextPanel = null
                        panelErrorMessage = null
                        panelData = cached
                        currentDisplayUrl = cached.sourceUrl
                        persistUrlIfChanged(cached.sourceUrl)
                        currentChapterRef.set(targetCh.chapterNumber)
                        onAutoSetChapter(targetCh.chapterNumber)
                        return
                    }
                    if (current != null && current.imageUrls.isNotEmpty()) cachedPrevPanel = current
                    prefetchedNextPanel = null
                } else {
                    val cachedPrev = cachedPrevPanel
                    if (cachedPrev != null && cachedPrev.sourceUrl == targetCh.webUrl) {
                        if (current != null && current.imageUrls.isNotEmpty()) prefetchedNextPanel = current
                        cachedPrevPanel = null
                        panelErrorMessage = null
                        panelData = cachedPrev
                        currentDisplayUrl = cachedPrev.sourceUrl
                        persistUrlIfChanged(cachedPrev.sourceUrl)
                        currentChapterRef.set(targetCh.chapterNumber)
                        onAutoSetChapter(targetCh.chapterNumber)
                        return
                    }
                    if (current != null && current.imageUrls.isNotEmpty()) prefetchedNextPanel = current
                    cachedPrevPanel = null
                }
                scanMangaDexIntoPanelMode(
                    targetUrl = targetCh.webUrl,
                    targetChapterHint = targetCh.chapterNumber,
                    updateAutoTrackDelta = if (direction == NavDirection.NEXT) 1 else -1
                )
                return
            }
        }

        val nextChHint = if (direction == NavDirection.NEXT) curCh + 1 else (curCh - 1).coerceAtLeast(0)
        val root = UrlUtils.extractRootDomain(baseUrl) ?: allowedRootDomain

        if (direction == NavDirection.NEXT) {
            val cached = prefetchedNextPanel
            val expectedNext = PanelExtractor.resolveChapterUrl(baseUrl, current?.nextUrl, nextChHint, root)
            if (cached != null && cached.imageUrls.isNotEmpty() &&
                (expectedNext == null || UrlUtils.stripFragmentAndTrailingSlash(cached.sourceUrl) == UrlUtils.stripFragmentAndTrailingSlash(expectedNext))
            ) {
                if (current != null && current.imageUrls.isNotEmpty()) {
                    cachedPrevPanel = current
                }
                prefetchedNextPanel = null
                isExpandingPanels = false
                panelErrorMessage = null
                panelData = cached
                currentDisplayUrl = cached.sourceUrl
                persistUrlIfChanged(cached.sourceUrl)
                val ch = UrlUtils.extractChapterNumber(cached.sourceUrl)
                if (ch != null && ch >= 0 && ch != currentChapterRef.get()) {
                    currentChapterRef.set(ch)
                    onAutoSetChapter(ch)
                } else {
                    currentChapterRef.set(currentChapterRef.get() + 1)
                    onAutoIncrementChapter()
                }
                return
            }
            if (current != null && current.imageUrls.isNotEmpty()) {
                cachedPrevPanel = current
            }
            prefetchedNextPanel = null
        } else {
            val cachedPrev = cachedPrevPanel
            val expectedPrev = PanelExtractor.resolveChapterUrl(baseUrl, current?.prevUrl, nextChHint, root)
            if (cachedPrev != null && cachedPrev.imageUrls.isNotEmpty() &&
                (expectedPrev == null || UrlUtils.stripFragmentAndTrailingSlash(cachedPrev.sourceUrl) == UrlUtils.stripFragmentAndTrailingSlash(expectedPrev))
            ) {
                if (current != null && current.imageUrls.isNotEmpty()) {
                    prefetchedNextPanel = current
                }
                cachedPrevPanel = null
                isExpandingPanels = false
                panelErrorMessage = null
                panelData = cachedPrev
                currentDisplayUrl = cachedPrev.sourceUrl
                persistUrlIfChanged(cachedPrev.sourceUrl)
                val ch = UrlUtils.extractChapterNumber(cachedPrev.sourceUrl)
                if (ch != null && ch >= 0 && ch != currentChapterRef.get()) {
                    currentChapterRef.set(ch)
                    onAutoSetChapter(ch)
                } else {
                    val dec = (currentChapterRef.get() - 1).coerceAtLeast(0)
                    currentChapterRef.set(dec)
                    onAutoDecrementChapter()
                }
                return
            }
            if (current != null && current.imageUrls.isNotEmpty()) {
                prefetchedNextPanel = current
            }
            cachedPrevPanel = null
        }

        val targetUrl = PanelExtractor.resolveChapterUrl(
            currentUrl = baseUrl,
            extractedUrl = if (direction == NavDirection.NEXT) current?.nextUrl else current?.prevUrl,
            targetChapterNumber = nextChHint,
            allowedRoot = root
        )
        if (targetUrl.isNullOrBlank()) {
            Toast.makeText(
                context,
                if (direction == NavDirection.NEXT) "Couldn't find next chapter link" else "Couldn't find previous chapter link",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        scanUrlIntoPanelMode(
            targetUrl = targetUrl,
            targetChapterHint = nextChHint,
            updateAutoTrackDelta = if (direction == NavDirection.NEXT) 1 else -1
        )
    }

    fun prefetchNextPanelIfNeeded() {
        val current = panelData ?: return
        if (prefetchedNextPanel != null || panelPrefetchJobRef.value?.isActive == true) return

        if (MangaDexUrlParser.isMangaDexSeriesUrl(current.sourceUrl)) {
            val mdxList = mangaDexChapters
            val curId = (MangaDexUrlParser.parse(current.sourceUrl) as? com.comicjunction.app.mangadex.ParsedMangaDexUrl.Chapter)?.chapterId
            val nextIdx = mdxList.indexOfFirst { it.id == curId } + 1
            if (nextIdx !in 1 until mdxList.size) return
            val nextCh = mdxList[nextIdx]
            val useDataSaver = settings.downloadCompressionKey != "original"
            panelPrefetchJobRef.value = scope.launch {
                val atHome = MangaDexReaderClient.fetchAtHomePages(
                    chapterId = nextCh.id,
                    useDataSaver = useDataSaver
                ).getOrNull() ?: return@launch
                val fetched = buildMangaDexPanelData(mdxList, nextIdx, atHome.imageUrls)
                prefetchedNextPanel = fetched
                PanelExtractor.precachePanelsIntoRam(
                    context = context,
                    data = fetched,
                    isPrivate = meta.isPrivate
                )
            }
            return
        }

        val root = UrlUtils.extractRootDomain(current.sourceUrl) ?: allowedRootDomain
        val nextUrl = PanelExtractor.resolveChapterUrl(
            currentUrl = current.sourceUrl,
            extractedUrl = current.nextUrl,
            targetChapterNumber = current.chapterNumber + 1,
            allowedRoot = root
        ) ?: return
        val learnedNext = onGetLearnedSelector(root, true)
        val learnedPrev = onGetLearnedSelector(root, false)
        val ua = current.userAgent

        val expectedSourceUrl = current.sourceUrl
        panelPrefetchJobRef.value = scope.launch {
            var warmedFirstBatch = false
            val fetched = PanelExtractor.extractFromUrl(
                context = context,
                url = nextUrl,
                chapterFallback = current.chapterNumber + 1,
                adBlocker = adBlocker,
                userAgent = ua,
                desktopMode = settings.desktopModeEnabled,
                learnedNextPacked = learnedNext,
                learnedPrevPacked = learnedPrev,
                allowedRoot = root,
                onPartialResult = { partial ->
                    if (panelData?.sourceUrl == expectedSourceUrl && partial.imageUrls.isNotEmpty() && !partial.isCloudflare) {
                        prefetchedNextPanel = partial
                        if (!warmedFirstBatch) {
                            warmedFirstBatch = true
                            scope.launch {
                                PanelExtractor.precachePanelsIntoRam(
                                    context = context,
                                    data = partial,
                                    isPrivate = meta.isPrivate
                                )
                            }
                        }
                    }
                }
            )
            if (panelData?.sourceUrl == expectedSourceUrl && fetched != null && fetched.imageUrls.isNotEmpty() && !fetched.isCloudflare) {
                prefetchedNextPanel = fetched
                if (!warmedFirstBatch) {
                    // Preload the first panels of the next chapter into Coil's RAM cache.
                    PanelExtractor.precachePanelsIntoRam(
                        context = context,
                        data = fetched,
                        isPrivate = meta.isPrivate
                    )
                }
            }
        }
    }

    LaunchedEffect(meta.id) {
        if (!initialPanelLaunchDone.value && isPanelMode && !isPickMode) {
            initialPanelLaunchDone.value = true
            scanUrlIntoPanelMode(initialUrl, meta.currentChapter)
        }
    }

    DisposableEffect(lifecycleOwner, webView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (!isPanelMode) webView.onResume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    persistUrlIfChanged(panelData?.sourceUrl ?: webView.url)
                    webView.onPause()
                    CookieManager.getInstance().flush()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            panelScanJobRef.value?.cancel()
            panelPrefetchJobRef.value?.cancel()
            lifecycleOwner.lifecycle.removeObserver(observer)
            persistUrlIfChanged(panelData?.sourceUrl ?: webView.url)
            CookieManager.getInstance().flush()
            runCatching { webView.removeJavascriptInterface(JS_BRIDGE_NAME) }
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
            webViewRef.value = null
        }
    }

    BackHandler {
        val current = webViewRef.value
        if (isPickMode && current != null && current.canGoBack()) {
            current.goBack()
        } else {
            persistUrlIfChanged(panelData?.sourceUrl ?: current?.url)
            onExitToLibrary()
        }
    }

    // Re-apply JS force mute immediately if toggled on
    LaunchedEffect(settings.noVolumeModeEnabled, webViewKey) {
        if (settings.noVolumeModeEnabled) {
            webViewRef.value?.evaluateJavascript(FORCE_MUTE_JS, null)
        }
    }

    // Periodically save WebView scrollY for resume scroll
    LaunchedEffect(meta.id, meta.currentChapter, settings.resumeScrollEnabled, isPanelMode, isPickMode) {
        if (!settings.resumeScrollEnabled || isPanelMode || isPickMode) return@LaunchedEffect
        var lastSavedY = -1
        while (isActive) {
            delay(1500L)
            val y = webViewRef.value?.scrollY ?: continue
            if (y != lastSavedY && y >= 0) {
                lastSavedY = y
                onSaveScrollPosition(meta.currentChapter, 0, y)
            }
        }
    }

    // Auto-scroll loop for WebView mode (Panel Mode handles its own LazyColumn auto-scroll)
    LaunchedEffect(
        isAutoScrollActive,
        isPanelMode,
        isPickMode,
        settings.autoScrollPresetKey,
        settings.autoScrollSpeed,
        settings.autoScrollChunkPauseMs
    ) {
        if (!isAutoScrollActive || isPanelMode || isPickMode) return@LaunchedEffect
        val preset = AutoScrollPreset.fromKey(settings.autoScrollPresetKey)
        if (preset == AutoScrollPreset.CONTINUOUS) {
            var lastNanos = 0L
            var accum = 0f
            while (isActive) {
                withFrameNanos { now ->
                    if (lastNanos == 0L) {
                        lastNanos = now
                        return@withFrameNanos
                    }
                    val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.06f)
                    lastNanos = now
                    accum += settings.autoScrollSpeed * dtSec
                    val px = accum.toInt()
                    if (px > 0) {
                        accum -= px
                        val wv = webViewRef.value
                        if (wv != null && wv.canScrollVertically(1)) {
                            wv.scrollBy(0, px)
                        } else if (wv != null) {
                            ReaderEventBus.setAutoScrollActive(false)
                        }
                    }
                }
            }
        } else {
            val chunkPx = (viewportHeightPx * 0.65f).coerceIn(280f, 900f)
            while (isActive) {
                val wv = webViewRef.value ?: break
                if (!wv.canScrollVertically(1)) {
                    ReaderEventBus.setAutoScrollActive(false)
                    break
                }
                var moved = 0f
                var accum = 0f
                var lastNanos = 0L
                val stepSpeed = (settings.autoScrollSpeed * 2.8f).coerceIn(180f, 1100f)
                while (isActive && moved < chunkPx && wv.canScrollVertically(1)) {
                    withFrameNanos { now ->
                        if (lastNanos == 0L) {
                            lastNanos = now
                            return@withFrameNanos
                        }
                        val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.06f)
                        lastNanos = now
                        val step = minOf(stepSpeed * dtSec, chunkPx - moved)
                        accum += step
                        val px = accum.toInt()
                        if (px > 0) {
                            accum -= px
                            wv.scrollBy(0, px)
                            moved += px
                        }
                    }
                }
                delay(settings.autoScrollChunkPauseMs.toLong())
            }
        }
    }

    // Hardware volume key navigation for WebView mode
    LaunchedEffect(isPanelMode, isPickMode, viewportHeightPx) {
        if (isPanelMode || isPickMode) return@LaunchedEffect
        ReaderEventBus.volumeCommands.collect { cmd ->
            val wv = webViewRef.value ?: return@collect
            when (cmd) {
                VolumeKeyCommand.SCROLL_UP -> {
                    ReaderEventBus.setAutoScrollActive(false)
                    wv.scrollBy(0, -(viewportHeightPx * 0.62f).toInt())
                }
                VolumeKeyCommand.SCROLL_DOWN -> {
                    ReaderEventBus.setAutoScrollActive(false)
                    wv.scrollBy(0, (viewportHeightPx * 0.62f).toInt())
                }
                VolumeKeyCommand.NEXT_CHAPTER -> {
                    wv.evaluateJavascript("(function(){var a=document.querySelector('a[rel=\"next\"],a.next_page,a.ch-next-btn');if(a){a.click();return '1';}return '0';})()", null)
                }
                VolumeKeyCommand.PREV_CHAPTER -> {
                    wv.evaluateJavascript("(function(){var a=document.querySelector('a[rel=\"prev\"],a.prev_page,a.ch-prev-btn');if(a){a.click();return '1';}return '0';})()", null)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComicColors.Background)
    ) {
        androidx.compose.runtime.key(meta.id, webViewKey) {
            AndroidView(
                factory = { webView },
                update = { view ->
                    view.visibility = if (isPanelMode || webViewError != null) View.GONE else View.VISIBLE
                },
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            )
        }

        if (!isPanelMode && !isPickMode && webViewError == null) {
            NightModeOverlay(
                enabled = settings.nightModeEnabled,
                dimLevel = settings.nightDimLevel,
                warmthLevel = settings.nightWarmthLevel
            )
            // Compact quick pill for Night Mode, Auto-Scroll, and active Read Timer
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ComicColors.BadgeOverlay,
                border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 8.dp, end = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    val timerLeft = readTimerRemaining
                    if (timerLeft != null) {
                        Text(
                            text = formatReadTimerCountdown(timerLeft),
                            style = MaterialTheme.typography.labelSmall,
                            color = ComicColors.Sky,
                            modifier = Modifier.padding(start = 6.dp, end = 2.dp)
                        )
                    }
                    IconButton(
                        onClick = { ReaderEventBus.toggleAutoScroll() },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = if (isAutoScrollActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Auto-scroll",
                            tint = if (isAutoScrollActive) ComicColors.Primary else Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleNightMode,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NightlightRound,
                            contentDescription = "Night Mode",
                            tint = if (settings.nightModeEnabled) ComicColors.Amber else Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        val activeWebError = webViewError
        if (!isPanelMode && activeWebError != null) {
            val isNetworkOrDns = activeWebError.code == WebViewClient.ERROR_HOST_LOOKUP ||
                activeWebError.code == WebViewClient.ERROR_CONNECT ||
                activeWebError.code == WebViewClient.ERROR_TIMEOUT ||
                activeWebError.code == WebViewClient.ERROR_IO ||
                activeWebError.description.contains("resolve", ignoreCase = true) ||
                activeWebError.description.contains("DISCONNECTED", ignoreCase = true) ||
                activeWebError.description.contains("TIMED_OUT", ignoreCase = true) ||
                activeWebError.description.contains("REFUSED", ignoreCase = true) ||
                activeWebError.description.contains("RESET", ignoreCase = true) ||
                activeWebError.description.contains("NAME_NOT_RESOLVED", ignoreCase = true)
            val errorHeading = when {
                activeWebError.isRendererGone -> "Page stopped responding"
                activeWebError.code == WebViewClient.ERROR_HOST_LOOKUP ||
                    activeWebError.description.contains("NAME_NOT_RESOLVED", ignoreCase = true) -> "Could not reach server"
                activeWebError.code == WebViewClient.ERROR_TIMEOUT ||
                    activeWebError.description.contains("TIMED_OUT", ignoreCase = true) -> "Connection timed out"
                activeWebError.code == WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> "Secure connection failed"
                activeWebError.description.contains("DISCONNECTED", ignoreCase = true) -> "No internet connection"
                else -> "Couldn't load this page"
            }
            val failedHost = UrlUtils.extractHost(activeWebError.failingUrl)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ComicColors.Background)
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 84.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = ComicColors.Danger.copy(alpha = 0.14f),
                        modifier = Modifier.size(60.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.WifiOff,
                                contentDescription = null,
                                tint = ComicColors.Danger,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Text(
                        text = errorHeading,
                        style = MaterialTheme.typography.titleMedium,
                        color = ComicColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    if (!failedHost.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ComicColors.SurfaceElevated,
                            border = BorderStroke(1.dp, ComicColors.Border)
                        ) {
                            Text(
                                text = failedHost,
                                style = MaterialTheme.typography.labelSmall,
                                color = ComicColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = if (isNetworkOrDns) {
                            "${activeWebError.description}\nCheck your connection or try changing DNS in Settings → Network & DNS (or Android Private DNS)."
                        } else {
                            activeWebError.description
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                tickHaptic()
                                val target = activeWebError.failingUrl.ifBlank { currentDisplayUrl }
                                val wasRendererGone = activeWebError.isRendererGone
                                webViewError = null
                                isLoading = true
                                loadProgress = 10
                                if (wasRendererGone) {
                                    if (UrlUtils.isHttpOrHttps(target)) currentDisplayUrl = target
                                    webViewKey++
                                } else {
                                    val wv = webViewRef.value
                                    if (wv != null && UrlUtils.isHttpOrHttps(target)) {
                                        wv.loadUrl(target)
                                    } else {
                                        wv?.reload()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", maxLines = 1, softWrap = false)
                        }
                        if (!isPickMode) {
                            OutlinedButton(
                                onClick = {
                                    tickHaptic()
                                    enterPanelModeFromWebView()
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                border = BorderStroke(1.dp, ComicColors.Border)
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = ComicColors.TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Panel Mode", color = ComicColors.TextPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    if (!isPickMode) {
                        TextButton(onClick = { onSearchNewSource(true) }) {
                            Text("Search Sources", color = ComicColors.Primary, maxLines = 1)
                        }
                    }
                }
            }
        }

        if (!isPanelMode && isLoading && loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(2.5.dp)
                    .align(Alignment.TopCenter),
                color = ComicColors.Primary,
                trackColor = Color.Transparent
            )
        }

        AnimatedVisibility(
            visible = swipeBadgeLabel != null,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 120.dp),
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.85f),
            exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.9f)
        ) {
            Surface(
                shape = CircleShape,
                color = ComicColors.ToolbarOverlay,
                border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.65f)),
                shadowElevation = 8.dp
            ) {
                Text(
                    text = swipeBadgeLabel ?: "",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            if (isPickMode) {
                PickSourceBottomBar(
                    currentUrl = currentDisplayUrl,
                    onRefresh = {
                        tickHaptic()
                        webViewRef.value?.let {
                            isLoading = true
                            it.reload()
                        }
                    },
                    onSaveLink = {
                        tickHaptic()
                        val picked = webViewRef.value?.url ?: currentDisplayUrl
                        onPickSourceUrl(picked)
                    },
                    onCancel = {
                        tickHaptic()
                        onExitToLibrary()
                    }
                )
            } else if (!isPanelMode) {
                AnimatedVisibility(
                    visible = isToolbarVisible,
                    modifier = Modifier.fillMaxWidth(),
                    enter = slideInVertically(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) { it } + fadeIn(tween(180)),
                    exit = slideOutVertically(tween(170, easing = FastOutSlowInEasing)) { it } +
                        fadeOut(tween(130))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        AnimatedVisibility(
                            visible = manualNavPrompt != null,
                            enter = fadeIn(tween(160)) + slideInVertically { it / 2 },
                            exit = fadeOut(tween(140)) + slideOutVertically { it / 2 }
                        ) {
                            val prompt = manualNavPrompt
                            if (prompt != null) {
                                ManualNavPromptStrip(
                                    dontAskAgain = dontAskAgainChecked,
                                    onDontAskAgainChange = { dontAskAgainChecked = it },
                                    onAnswerNext = {
                                        tickHaptic()
                                        if (dontAskAgainChecked) onSetPromptMuted(true)
                                        val packed = AdBlocker.packLearnedButton(
                                            prompt.capturedSelector,
                                            prompt.capturedLabel
                                        )
                                        if (packed != null) {
                                            onSaveLearnedSelector(allowedRootDomain, true, packed)
                                            Toast.makeText(context, "Saved Next button", Toast.LENGTH_SHORT).show()
                                        }
                                        applyChapterChange(NavDirection.NEXT, prompt.newUrl)
                                        manualNavPrompt = null
                                    },
                                    onAnswerPrev = {
                                        tickHaptic()
                                        if (dontAskAgainChecked) onSetPromptMuted(true)
                                        val packed = AdBlocker.packLearnedButton(
                                            prompt.capturedSelector,
                                            prompt.capturedLabel
                                        )
                                        if (packed != null) {
                                            onSaveLearnedSelector(allowedRootDomain, false, packed)
                                            Toast.makeText(context, "Saved Prev button", Toast.LENGTH_SHORT).show()
                                        }
                                        applyChapterChange(NavDirection.PREV, prompt.newUrl)
                                        manualNavPrompt = null
                                    },
                                    onDismiss = {
                                        if (dontAskAgainChecked) onSetPromptMuted(true)
                                        manualNavPrompt = null
                                    }
                                )
                            }
                        }

                        if (downloadStatus.isPrivate == meta.isPrivate &&
                            (downloadStatus.isRunning || !downloadStatus.message.isNullOrBlank())
                        ) {
                            DownloadProgressBanner(
                                status = downloadStatus,
                                onCancel = onCancelDownload,
                                onDismiss = onDismissDownloadStatus
                            )
                        }

                        AnimatedVisibility(
                            visible = showCloudflareReturnBanner,
                            enter = fadeIn(tween(160)) + slideInVertically { it / 2 },
                            exit = fadeOut(tween(140)) + slideOutVertically { it / 2 }
                        ) {
                            CloudflareReturnBanner(
                                onReturnToPanelMode = {
                                    tickHaptic()
                                    cameFromCloudflareRedirect = false
                                    showCloudflareReturnBanner = false
                                    cfRedirectFlag.set(false)
                                    enterPanelModeFromWebView()
                                },
                                onDismiss = { showCloudflareReturnBanner = false }
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            ChapterLivePill(
                                chapter = meta.currentChapter,
                                isAutoTracking = isAutoTracking,
                                sessionDelta = sessionDelta
                            )
                            Surface(
                                onClick = {
                                    tickHaptic()
                                    enterPanelModeFromWebView()
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = ComicColors.Primary.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.65f)),
                                shadowElevation = 5.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = "Switch to Panel Mode",
                                        tint = ComicColors.Primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Panels",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ComicColors.Primary
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    tickHaptic()
                                    pendingNavRef.set(null)
                                    val wv = webViewRef.value
                                    if (wv != null) {
                                        isLoading = true
                                        wv.reload()
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = ComicColors.ToolbarOverlay,
                                border = BorderStroke(
                                    1.dp,
                                    if (isLoading) ComicColors.Primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.14f)
                                ),
                                shadowElevation = 5.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Refresh page",
                                        tint = if (isLoading) ComicColors.Primary else ComicColors.TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Refresh",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isLoading) ComicColors.Primary else ComicColors.TextSecondary
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    tickHaptic()
                                    showDownloadSheet = true
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = ComicColors.ToolbarOverlay,
                                border = BorderStroke(
                                    1.dp,
                                    if (downloadStatus.isRunning) {
                                        ComicColors.Emerald.copy(alpha = 0.65f)
                                    } else {
                                        Color.White.copy(alpha = 0.14f)
                                    }
                                ),
                                shadowElevation = 5.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Save offline",
                                        tint = if (downloadStatus.isRunning) ComicColors.Emerald else ComicColors.TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Save",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (downloadStatus.isRunning) ComicColors.Emerald else ComicColors.TextSecondary
                                    )
                                }
                            }
                        }

                        ReaderFloatingToolbar(
                            isAutoTracking = isAutoTracking,
                            adBlockEnabled = adBlockEnabled,
                            onPrevClick = { handleChapterNav(NavDirection.PREV) },
                            onStartStopClick = {
                                tickHaptic()
                                if (isAutoTracking) {
                                    pendingNavRef.set(null)
                                    manualNavPrompt = null
                                    onStopAutoTrack()
                                    Toast.makeText(context, "Tracking stopped", Toast.LENGTH_SHORT).show()
                                } else {
                                    lastCountedUrlRef.set(
                                        UrlUtils.stripFragmentAndTrailingSlash(webViewRef.value?.url)
                                    )
                                    pendingNavRef.set(null)
                                    lastCapturedRef.set(null)
                                    manualNavPrompt = null
                                    onStartAutoTrack()
                                    Toast.makeText(context, "Tracking started", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onNextClick = { handleChapterNav(NavDirection.NEXT) },
                            onToggleAdBlock = {
                                tickHaptic()
                                val next = !adBlockEnabled
                                adBlockEnabled = next
                                adBlockFlag.set(next)
                                pendingNavRef.set(null)
                                webViewError = null
                                webViewRef.value?.reload()
                                Toast.makeText(
                                    context,
                                    if (next) "AdBlock on" else "AdBlock off",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onLibraryClick = {
                                tickHaptic()
                                onExitToLibrary()
                            },
                            onCollapseClick = {
                                tickHaptic()
                                isToolbarVisible = false
                            }
                        )
                    }
                }
            }
        }

        // Flush right-edge pull tab raised clear above website bottom reading bars
        AnimatedVisibility(
            visible = !isPickMode && !isToolbarVisible && !isPanelMode,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(bottom = 136.dp),
            enter = slideInHorizontally(tween(180)) { it } + fadeIn(tween(160)),
            exit = slideOutHorizontally(tween(140)) { it } + fadeOut(tween(120))
        ) {
            Surface(
                onClick = {
                    tickHaptic()
                    isToolbarVisible = true
                },
                shape = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp),
                color = ComicColors.ToolbarOverlay.copy(alpha = 0.88f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isAutoTracking) {
                        ComicColors.Emerald.copy(alpha = 0.8f)
                    } else {
                        Color.White.copy(alpha = 0.18f)
                    }
                ),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .width(22.dp)
                    .height(54.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = "Show reader toolbar",
                        tint = if (isAutoTracking) ComicColors.Emerald else ComicColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (isPanelMode && !isPickMode) {
            val filteredPanelData = remember(panelData, customAdBlockRules) {
                val raw = panelData ?: return@remember null
                val domain = UrlUtils.extractRootDomain(raw.sourceUrl) ?: allowedRootDomain
                val kept = raw.imageUrls.filterNot { imgUrl ->
                    UserAdBlockRuleStore.isUrlBlockedByRules(
                        rules = customAdBlockRules,
                        pageRootDomain = domain,
                        targetUrl = imgUrl
                    )
                }
                if (kept.size == raw.imageUrls.size) raw else raw.copy(imageUrls = kept)
            }

            PanelReaderOverlay(
                title = meta.title,
                currentChapter = meta.currentChapter,
                panelData = filteredPanelData,
                isScanning = isPanelScanning,
                isExpandingPanels = isExpandingPanels,
                scanMessage = panelScanMessage,
                errorMessage = panelErrorMessage,
                noEnglishInfo = mangaDexNoEnglish,
                isNextPrefetched = prefetchedNextPanel != null,
                isPrevCached = cachedPrevPanel != null,
                isAutoTracking = isAutoTracking,
                sessionDelta = sessionDelta,
                downloadStatus = downloadStatus,
                isPrivate = meta.isPrivate,
                onToggleOverlayVisibility = !settings.autoHideToolbarOnLaunch,
                onPrevChapter = {
                    tickHaptic()
                    navigatePanelChapter(NavDirection.PREV)
                },
                onNextChapter = {
                    tickHaptic()
                    navigatePanelChapter(NavDirection.NEXT)
                },
                onStartStopAutoTrack = {
                    tickHaptic()
                    if (isAutoTracking) {
                        onStopAutoTrack()
                        Toast.makeText(context, "Tracking stopped", Toast.LENGTH_SHORT).show()
                    } else {
                        onStartAutoTrack()
                        Toast.makeText(context, "Tracking started", Toast.LENGTH_SHORT).show()
                    }
                },
                onOpenSaveSheet = {
                    tickHaptic()
                    showDownloadSheet = true
                },
                onOpenOverlay = {
                    tickHaptic()
                    val activePanel = filteredPanelData ?: return@PanelReaderOverlay
                    if (!OverlayPermissionHelper.canDrawOverlays(context)) {
                        showOverlayPermDialog = true
                        return@PanelReaderOverlay
                    }
                    OverlayReaderService.start(
                        context = context,
                        session = OverlaySession(
                            mode = OverlaySourceMode.ONLINE_PANELS,
                            manhwaId = meta.id,
                            isPrivate = meta.isPrivate,
                            title = meta.title,
                            chapter = activePanel.chapterNumber,
                            sourceUrl = activePanel.sourceUrl,
                            imageUrls = activePanel.imageUrls,
                            userAgent = activePanel.userAgent,
                            cookies = activePanel.cookies,
                            nextUrl = activePanel.nextUrl,
                            prevUrl = activePanel.prevUrl,
                            desktopMode = settings.desktopModeEnabled
                        )
                    )
                    Toast.makeText(
                        context,
                        "Floating reader started — switch to any app",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onRefreshChapter = {
                    tickHaptic()
                    val url = panelData?.sourceUrl ?: currentDisplayUrl
                    if (UrlUtils.isHttpOrHttps(url)) {
                        scanUrlIntoPanelMode(url, meta.currentChapter)
                    }
                },
                onSwitchToWebView = {
                    tickHaptic()
                    switchBackToWebView()
                },
                onSearchGoogle = {
                    tickHaptic()
                    onSearchNewSource(true)
                },
                onSearchDdg = {
                    tickHaptic()
                    onSearchNewSource(true)
                },
                onExitToLibrary = {
                    tickHaptic()
                    persistUrlIfChanged(panelData?.sourceUrl ?: webViewRef.value?.url)
                    onExitToLibrary()
                },
                onCancelDownload = onCancelDownload,
                onDismissDownloadStatus = onDismissDownloadStatus,
                onNearChapterEnd = { prefetchNextPanelIfNeeded() },
                onLongPressPanel = { imgUrl, ua, cookies, referer ->
                    tickHaptic()
                    pendingPanelAction = PendingCoverCapture(
                        imageSource = imgUrl,
                        userAgent = ua,
                        cookies = cookies,
                        refererUrl = referer
                    )
                },
                settings = settings,
                onToggleNightMode = onToggleNightMode,
                onLoadScrollPosition = onLoadScrollPosition,
                onSaveScrollPosition = onSaveScrollPosition,
                isRefetchingMissing = isRefetchingMissing,
                onRefetchMissing = {
                    val cur = panelData ?: return@PanelReaderOverlay
                    val targetUrl = cur.sourceUrl.ifBlank { currentDisplayUrl }
                    if (!UrlUtils.isHttpOrHttps(targetUrl) || isRefetchingMissing) return@PanelReaderOverlay
                    if (cur.sourceUrl.contains("mangadex.org", ignoreCase = true) || mangaDexChapters.isNotEmpty()) {
                        Toast.makeText(context, "MangaDex already returns the full chapter list", Toast.LENGTH_SHORT).show()
                        return@PanelReaderOverlay
                    }
                    tickHaptic()
                    isRefetchingMissing = true
                    scope.launch {
                        try {
                            val root = UrlUtils.extractRootDomain(targetUrl) ?: allowedRootDomain
                            val res = PanelExtractor.refetchMissingPanels(
                                context = context,
                                url = targetUrl,
                                chapterFallback = cur.chapterNumber,
                                existingUrls = cur.imageUrls,
                                adBlocker = adBlocker,
                                userAgent = cur.userAgent ?: runCatching { webViewRef.value?.settings?.userAgentString }.getOrNull(),
                                desktopMode = settings.desktopModeEnabled,
                                learnedNextPacked = onGetLearnedSelector(root, true),
                                learnedPrevPacked = onGetLearnedSelector(root, false),
                                allowedRoot = root
                            )
                            val latest = panelData
                            if (res == null) {
                                Toast.makeText(context, "ReFetch timed out", Toast.LENGTH_SHORT).show()
                            } else if (res.isCloudflare) {
                                Toast.makeText(context, "Site asked for verification — open WebView once", Toast.LENGTH_LONG).show()
                            } else if (res.newUrls.isEmpty()) {
                                Toast.makeText(context, "ReFetch: no missing panels found", Toast.LENGTH_SHORT).show()
                            } else if (latest != null && latest.sourceUrl == cur.sourceUrl) {
                                val merged = com.comicjunction.app.panel.PanelScriptAndDomParser.mergeUniqueUrls(
                                    latest.imageUrls,
                                    res.newUrls
                                )
                                panelData = latest.copy(
                                    imageUrls = merged,
                                    nextUrl = latest.nextUrl ?: res.nextUrl,
                                    prevUrl = latest.prevUrl ?: res.prevUrl,
                                    cookies = res.cookies ?: latest.cookies
                                )
                                Toast.makeText(
                                    context,
                                    "ReFetch: +${res.newUrls.size} missing panel(s) found",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        } catch (_: Exception) {
                            Toast.makeText(context, "ReFetch failed — try again", Toast.LENGTH_SHORT).show()
                        } finally {
                            isRefetchingMissing = false
                        }
                    }
                }
            )
        }

        // Undo pill for Panel Mode "Hide & Block"
        AnimatedVisibility(
            visible = undoBlockState != null,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp),
            enter = fadeIn(tween(150)) + slideInVertically { -it },
            exit = fadeOut(tween(150)) + slideOutVertically { -it }
        ) {
            val undo = undoBlockState
            if (undo != null) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = ComicColors.ToolbarOverlay,
                    border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.65f)),
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = undo.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = ComicColors.TextPrimary
                        )
                        Text(
                            text = "Undo",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ComicColors.Primary,
                            modifier = Modifier.clickable {
                                onRemoveAdBlockRule(undo.ruleId)
                                undoBlockState = null
                                if (!isPanelMode) webViewRef.value?.reload()
                            }
                        )
                    }
                }
            }
        }
    }

    ReaderPanelActionDialog(
        panelAction = pendingPanelAction,
        allowedRootDomain = allowedRootDomain,
        onSetCover = { action -> pendingCover = action },
        onAddAdBlockRule = onAddAdBlockRule,
        onRuleCreated = { state -> undoBlockState = state },
        onDismiss = { pendingPanelAction = null }
    )

    ReaderCoverCaptureDialog(
        context = context,
        scope = scope,
        manhwaTitle = meta.title,
        capture = pendingCover,
        isSavingCover = isSavingCover,
        onSavingChange = { saving -> isSavingCover = saving },
        onSaveCover = onSaveCover,
        onDismiss = { pendingCover = null }
    )

    if (showDownloadSheet) {
        val activePreset = CompressionPreset.fromKey(settings.downloadCompressionKey)

        fun triggerDownload(count: Int, rangeFrom: Int? = null, rangeTo: Int? = null) {
            val activePanel = panelData
            if (isPanelMode && activePanel != null && activePanel.imageUrls.isNotEmpty()) {
                val panelComplete = !isExpandingPanels && !isPanelScanning
                val startCh = rangeFrom ?: activePanel.chapterNumber
                val isSameStart = rangeFrom == null || rangeFrom == activePanel.chapterNumber
                onStartDownload(
                    startCh,
                    activePanel.sourceUrl,
                    if (isSameStart) {
                        activePanel.toExtractedPayload()
                    } else {
                        ExtractedChapterPayload(emptyList(), null, false)
                    },
                    count,
                    activePanel.userAgent,
                    activePanel.cookies,
                    rangeTo,
                    isSameStart && panelComplete
                )
                return
            }

            val wv = webViewRef.value
            val curUrl = wv?.url ?: currentDisplayUrl
            if (wv == null || !UrlUtils.isHttpOrHttps(curUrl)) {
                Toast.makeText(context, "Wait for page to load first", Toast.LENGTH_SHORT).show()
                return
            }
            val currentChNum = UrlUtils.extractChapterNumber(curUrl) ?: meta.currentChapter
            val ua = runCatching { wv.settings.userAgentString }.getOrNull()
            val cookies = runCatching { CookieManager.getInstance().getCookie(curUrl) }.getOrNull()

            // Jumping to a different starting chapter in a custom range doesn't need DOM extraction from current page
            if (rangeFrom != null && rangeFrom != currentChNum) {
                onStartDownload(
                    rangeFrom,
                    curUrl,
                    ExtractedChapterPayload(emptyList(), null, false),
                    count,
                    ua,
                    cookies,
                    rangeTo,
                    false
                )
                return
            }

            val root = UrlUtils.extractRootDomain(curUrl)
            val learnedNext = onGetLearnedSelector(root, true)
            val learnedPrev = onGetLearnedSelector(root, false)

            scope.launch {
                val js = ChapterImageExtractor.buildExtractJs(learnedNext, learnedPrev)
                wv.evaluateJavascript(ChapterImageExtractor.PROMOTE_LAZY_ATTRS_JS, null)
                delay(200L)
                val deferred = CompletableDeferred<String?>()
                wv.evaluateJavascript(js) { res ->
                    if (!deferred.isCompleted) deferred.complete(res)
                }
                val raw = withTimeoutOrNull(4_500L) { deferred.await() }
                val payload = ChapterImageExtractor.parseResult(raw, adBlocker)
                // Always false from WebView so ChapterDownloadManager runs the full step-scroll scan
                // and never saves an incomplete chapter when the user isn't on the last page.
                onStartDownload(rangeFrom ?: currentChNum, curUrl, payload, count, ua, cookies, rangeTo, false)
            }
        }

        DownloadOptionsSheet(
            title = meta.title,
            currentChapter = meta.currentChapter,
            selectedCompression = activePreset,
            hasCurrentOffline = hasCurrentOffline,
            isDownloading = downloadStatus.isRunning,
            onCompressionChange = onCompressionChange,
            onOpenOfflineCurrent = onOpenOfflineCurrent,
            onDismiss = { showDownloadSheet = false },
            onDownloadCount = { count -> triggerDownload(count = count) },
            onDownloadRange = { from, to ->
                triggerDownload(
                    count = (to - from + 1).coerceAtLeast(1),
                    rangeFrom = from,
                    rangeTo = to
                )
            }
        )
    }

    ReaderOverlayPermissionDialog(
        context = context,
        visible = showOverlayPermDialog,
        onDismiss = { showOverlayPermDialog = false }
    )
}
