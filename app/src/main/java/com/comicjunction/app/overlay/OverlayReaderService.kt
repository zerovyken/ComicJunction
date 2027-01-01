package com.comicjunction.app.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.Disposable
import coil.request.ImageRequest
import com.comicjunction.app.ComicJunctionApp
import com.comicjunction.app.MainActivity
import com.comicjunction.app.R
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.panel.PanelExtractor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Ultra-lightweight floating overlay panel reader (`SYSTEM_ALERT_WINDOW`).
 *
 * Uses native Android Views (no Compose-in-Service lifecycle quirks) + Coil RAM-only loading
 * so users can drag, resize, change opacity, collapse into a tiny bubble, and read manhwa
 * panels over any other app with zero disk cache leaks.
 *
 * Automatically enables `FLAG_SECURE` and disguises its notification for Private Hub sessions.
 */
class OverlayReaderService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var app: ComicJunctionApp

    private var rootView: FrameLayout? = null
    private var expandedContainer: LinearLayout? = null
    private var bubbleView: TextView? = null
    private var titleLabel: TextView? = null
    private var chapterFooterLabel: TextView? = null
    private var opacityBtn: TextView? = null
    private var prevBtn: TextView? = null
    private var nextBtn: TextView? = null
    private var loadingSpinner: ProgressBar? = null
    private var statusText: TextView? = null
    private var scrollView: ScrollView? = null
    private var panelsContainer: LinearLayout? = null

    private var layoutParams: WindowManager.LayoutParams? = null
    private var expandedWidthPx = 0
    private var expandedHeightPx = 0
    private var lastExpandedX = 0
    private var lastExpandedY = 0
    private var isCollapsed = false

    private val opacitySteps = floatArrayOf(1.0f, 0.78f, 0.54f)
    private val opacityLabels = arrayOf("100%", "78%", "54%")
    private var opacityIdx = 0

    private var session: OverlaySession? = null
    private val chapterCache = OverlayChapterCache()
    private lateinit var windowController: OverlayWindowController
    private var navJob: Job? = null

    private val panelDisposables = mutableListOf<Disposable>()
    private val loadedPanelIndices = HashSet<Int>()
    private val panelViews = mutableListOf<ImageView>()
    private var privateBytesJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        app = application as ComicJunctionApp
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowController = OverlayWindowController(this, windowManager)
        ensureNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_COLLAPSE -> {
                toggleCollapse()
                return START_STICKY
            }
            else -> {
                val active = OverlaySessionHolder.current
                if (active == null || !Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                session = active
                chapterCache.clear()
                isCollapsed = false
                startForegroundSafe(active)
                OverlaySessionHolder.setRunning(true)
                if (rootView == null) {
                    buildAndAttachOverlay(active)
                } else {
                    applySecureFlag(active.isPrivate)
                    renderSession(active, resetScroll = true)
                    showExpandedState()
                }
                updateNotification(active)
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        navJob?.cancel()
        privateBytesJob?.cancel()
        cancelPanelRequests()
        serviceScope.cancel()
        rootView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        rootView = null
        OverlaySessionHolder.clear()
        super.onDestroy()
    }

    private fun startForegroundSafe(active: OverlaySession) {
        val notification = buildNotification(active)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Floating Reader Overlay",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the floating overlay reader active over other apps"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(active: OverlaySession) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(active))
    }

    private fun buildNotification(active: OverlaySession): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this,
            901,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = Intent(this, OverlayReaderService::class.java).apply {
            action = ACTION_TOGGLE_COLLAPSE
        }
        val togglePi = PendingIntent.getService(
            this,
            902,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, OverlayReaderService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            903,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val displayTitle = if (active.isPrivate) "Reader overlay" else active.title
        val displayBody = if (active.isPrivate) {
            "Ch. ${active.chapter} • Active"
        } else {
            "Chapter ${active.chapter} • Tap to return"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_comic)
            .setContentTitle(displayTitle)
            .setContentText(displayBody)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, if (isCollapsed) "Show" else "Minimize", togglePi)
            .addAction(0, "Close", stopPi)
            .build()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildAndAttachOverlay(initial: OverlaySession) {
        val dm = resources.displayMetrics
        expandedWidthPx = (dm.widthPixels * 0.74f).toInt().coerceAtLeast(dp(220))
        expandedHeightPx = (dm.heightPixels * 0.56f).toInt().coerceAtLeast(dp(260))
        lastExpandedX = (dm.widthPixels - expandedWidthPx) / 2
        lastExpandedY = (dm.heightPixels * 0.16f).toInt()

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if (initial.isPrivate) WindowManager.LayoutParams.FLAG_SECURE else 0)

        val params = WindowManager.LayoutParams(
            expandedWidthPx,
            expandedHeightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = lastExpandedX
            y = lastExpandedY
        }
        layoutParams = params

        val root = FrameLayout(this)

        // Expanded floating window container
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F00E0E16"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#668B7CFF"))
            }
            clipToOutline = true
            elevation = dp(10).toFloat()
        }

        // Top drag header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#FF181826"))
            setPadding(dp(10), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(40)
            )
        }

        val titleTv = TextView(this).apply {
            setTextColor(Color.parseColor("#F3F4FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleLabel = titleTv
        header.addView(titleTv)

        val opBtn = makeHeaderChip("100%") {
            opacityIdx = (opacityIdx + 1) % opacitySteps.size
            val alpha = opacitySteps[opacityIdx]
            expandedContainer?.alpha = alpha
            opacityBtn?.text = opacityLabels[opacityIdx]
        }
        opacityBtn = opBtn
        header.addView(opBtn)

        header.addView(makeHeaderIcon("–") { toggleCollapse() })
        header.addView(makeHeaderIcon("×", Color.parseColor("#FFFF6B7A")) { stopSelf() })

        // Allow dragging the expanded window by its header bar
        attachWindowDrag(header, onlyWhenCollapsed = false)
        card.addView(header)

        // Content area (ScrollView + loading overlay)
        val contentFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setBackgroundColor(Color.BLACK)
        }

        val sv = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        sv.addView(listLayout)
        sv.viewTreeObserver.addOnScrollChangedListener {
            loadVisiblePanelsAroundScroll()
        }
        scrollView = sv
        panelsContainer = listLayout
        contentFrame.addView(sv)

        val centerState = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        val spinner = ProgressBar(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
        }
        val statusTv = TextView(this).apply {
            setTextColor(Color.parseColor("#A0A3BD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, dp(6), 0, 0)
        }
        loadingSpinner = spinner
        statusText = statusTv
        centerState.addView(spinner)
        centerState.addView(statusTv)
        contentFrame.addView(centerState)
        card.addView(contentFrame)

        // Compact bottom navigation & resize bar
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#FF181826"))
            setPadding(dp(6), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36)
            )
        }

        val pBtn = makeFooterButton("‹ Prev") { navigateChapter(delta = -1) }
        val chTv = TextView(this).apply {
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val nBtn = makeFooterButton("Next ›", primary = true) { navigateChapter(delta = 1) }

        val resizeHandle = TextView(this).apply {
            text = "◢"
            setTextColor(Color.parseColor("#A0A3BD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
        }
        attachResizeDrag(resizeHandle)

        prevBtn = pBtn
        chapterFooterLabel = chTv
        nextBtn = nBtn
        footer.addView(pBtn)
        footer.addView(chTv)
        footer.addView(nBtn)
        footer.addView(resizeHandle)
        card.addView(footer)

        // Collapsed floating bubble
        val bubble = TextView(this).apply {
            text = if (initial.isPrivate) "CJ" else "Ch.${initial.chapter}"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E68B7CFF"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#88FFFFFF"))
            }
            elevation = dp(8).toFloat()
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(dp(50), dp(50))
        }
        attachWindowDrag(bubble, onlyWhenCollapsed = true, onTap = { toggleCollapse() })

        expandedContainer = card
        bubbleView = bubble
        root.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        root.addView(bubble)

        rootView = root
        renderSession(initial, resetScroll = true)
        runCatching { windowManager.addView(root, params) }.onFailure { stopSelf() }
    }

    private fun applySecureFlag(isPrivate: Boolean) {
        val params = layoutParams ?: return
        val view = rootView ?: return
        val want = if (isPrivate) WindowManager.LayoutParams.FLAG_SECURE else 0
        val current = params.flags and WindowManager.LayoutParams.FLAG_SECURE
        if (want != current) {
            params.flags = if (isPrivate) {
                params.flags or WindowManager.LayoutParams.FLAG_SECURE
            } else {
                params.flags and WindowManager.LayoutParams.FLAG_SECURE.inv()
            }
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun toggleCollapse() {
        if (isCollapsed) showExpandedState() else showCollapsedState()
        session?.let { updateNotification(it) }
    }

    private fun showCollapsedState() {
        val params = layoutParams ?: return
        val view = rootView ?: return
        lastExpandedX = params.x
        lastExpandedY = params.y
        isCollapsed = true
        expandedContainer?.visibility = View.GONE
        bubbleView?.visibility = View.VISIBLE
        val active = session
        bubbleView?.text = if (active == null || active.isPrivate) "CJ" else "Ch.${active.chapter}"
        params.width = dp(52)
        params.height = dp(52)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun showExpandedState() {
        val params = layoutParams ?: return
        val view = rootView ?: return
        isCollapsed = false
        bubbleView?.visibility = View.GONE
        expandedContainer?.visibility = View.VISIBLE
        params.width = expandedWidthPx
        params.height = expandedHeightPx
        params.x = lastExpandedX
        params.y = lastExpandedY
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun attachWindowDrag(
        handle: View,
        onlyWhenCollapsed: Boolean,
        onTap: (() -> Unit)? = null
    ) {
        windowController.attachWindowDrag(
            handle = handle,
            onlyWhenCollapsed = onlyWhenCollapsed,
            isCollapsed = { isCollapsed },
            layoutParams = { layoutParams },
            rootView = { rootView },
            onExpandedMoved = { x, y ->
                lastExpandedX = x
                lastExpandedY = y
            },
            onTap = onTap
        )
    }

    private fun attachResizeDrag(handle: View) {
        windowController.attachResizeDrag(
            handle = handle,
            layoutParams = { layoutParams },
            rootView = { rootView },
            onResized = { w, h ->
                expandedWidthPx = w
                expandedHeightPx = h
            }
        )
    }

    private fun renderSession(active: OverlaySession, resetScroll: Boolean) {
        cancelPanelRequests()
        loadedPanelIndices.clear()
        panelViews.clear()
        panelsContainer?.removeAllViews()
        loadingSpinner?.visibility = View.GONE
        statusText?.visibility = View.GONE

        val displayTitle = if (active.isPrivate) "Reader • Ch. ${active.chapter}" else "${active.title} • Ch. ${active.chapter}"
        titleLabel?.text = displayTitle
        chapterFooterLabel?.text = "Ch. ${active.chapter}"
        bubbleView?.text = if (active.isPrivate) "CJ" else "Ch.${active.chapter}"

        val count = when (active.mode) {
            OverlaySourceMode.ONLINE_PANELS -> active.imageUrls.size
            OverlaySourceMode.OFFLINE_PUBLIC -> active.offlinePublicFiles.size
            OverlaySourceMode.OFFLINE_PRIVATE -> active.offlinePrivateNames.size
        }

        if (count == 0) {
            statusText?.text = "No panels available"
            statusText?.visibility = View.VISIBLE
            return
        }

        val container = panelsContainer ?: return
        for (i in 0 until count) {
            val iv = ImageView(this).apply {
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(Color.parseColor("#0A0A0F"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    minimumHeight = dp(160)
                }
                setOnClickListener {
                    // Allow tapping any image slot that failed to retry loading
                    loadedPanelIndices.remove(i)
                    loadPanelAt(i, active, this)
                }
            }
            panelViews.add(iv)
            container.addView(iv)
        }

        if (resetScroll) {
            scrollView?.post {
                scrollView?.scrollTo(0, 0)
                loadVisiblePanelsAroundScroll()
            }
        } else {
            loadVisiblePanelsAroundScroll()
        }

        // Kick off first 6 panels immediately so content appears instantly
        val preload = minOf(6, count)
        for (i in 0 until preload) {
            loadPanelAt(i, active, panelViews[i])
        }
    }

    private fun loadVisiblePanelsAroundScroll() {
        val active = session ?: return
        val sv = scrollView ?: return
        val viewTop = sv.scrollY - sv.height * 2
        val viewBottom = sv.scrollY + sv.height * 3
        panelViews.forEachIndexed { idx, iv ->
            if (idx !in loadedPanelIndices && iv.bottom >= viewTop && iv.top <= viewBottom) {
                loadPanelAt(idx, active, iv)
            }
        }
    }

    private fun loadPanelAt(index: Int, active: OverlaySession, target: ImageView) {
        if (!loadedPanelIndices.add(index)) return
        when (active.mode) {
            OverlaySourceMode.ONLINE_PANELS -> {
                val url = active.imageUrls.getOrNull(index) ?: return
                val isMangaDexImage = url.contains("mangadex.network", ignoreCase = true) ||
                    url.contains("uploads.mangadex.org", ignoreCase = true)
                val req = ImageRequest.Builder(this)
                    .data(url)
                    .allowHardware(false)
                    .target(target)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .memoryCacheKey(PanelExtractor.cacheKeyFor(url, active.isPrivate, 0))
                    .addHeader("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    .apply {
                        if (!isMangaDexImage && active.sourceUrl.isNotBlank()) addHeader("Referer", active.sourceUrl)
                        if (!active.userAgent.isNullOrBlank()) addHeader("User-Agent", active.userAgent)
                        if (!isMangaDexImage && !active.cookies.isNullOrBlank()) addHeader("Cookie", active.cookies)
                    }
                    .crossfade(false)
                    .build()
                panelDisposables.add(imageLoader.enqueue(req))
            }
            OverlaySourceMode.OFFLINE_PUBLIC -> {
                val file = active.offlinePublicFiles.getOrNull(index) ?: return
                val req = ImageRequest.Builder(this)
                    .data(file)
                    .target(target)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .memoryCacheKey("ov_off_${file.absolutePath}")
                    .crossfade(false)
                    .build()
                panelDisposables.add(imageLoader.enqueue(req))
            }
            OverlaySourceMode.OFFLINE_PRIVATE -> {
                val name = active.offlinePrivateNames.getOrNull(index) ?: return
                serviceScope.launch {
                    val bytes = app.offlineStore.loadDecryptedPrivatePage(active.manhwaId, active.chapter, name)
                        ?: return@launch
                    val req = ImageRequest.Builder(this@OverlayReaderService)
                        .data(bytes)
                        .target(target)
                        .diskCachePolicy(CachePolicy.DISABLED)
                        .memoryCacheKey("ov_pv_${active.chapter}_$name")
                        .crossfade(false)
                        .build()
                    panelDisposables.add(imageLoader.enqueue(req))
                }
            }
        }
    }

    private fun navigateChapter(delta: Int) {
        val current = session ?: return
        navJob?.cancel()

        when (current.mode) {
            OverlaySourceMode.OFFLINE_PUBLIC, OverlaySourceMode.OFFLINE_PRIVATE -> {
                val sorted = current.availableOfflineChapters.sorted()
                val curIdx = sorted.indexOf(current.chapter)
                val nextIdx = curIdx + delta
                if (curIdx == -1 || nextIdx !in sorted.indices) return
                val targetCh = sorted[nextIdx]
                val nextSession = if (current.mode == OverlaySourceMode.OFFLINE_PUBLIC) {
                    current.copy(
                        chapter = targetCh,
                        offlinePublicFiles = app.offlineStore.getPublicPageFiles(current.manhwaId, targetCh)
                    )
                } else {
                    current.copy(
                        chapter = targetCh,
                        offlinePrivateNames = app.offlineStore.getPrivatePageFileNames(current.manhwaId, targetCh)
                    )
                }
                session = nextSession
                OverlaySessionHolder.current = nextSession
                syncPublicProgress(nextSession)
                renderSession(nextSession, resetScroll = true)
                updateNotification(nextSession)
            }
            OverlaySourceMode.ONLINE_PANELS -> {
                if (delta > 0) {
                    chapterCache.takeNext(current)?.let { cachedNext ->
                        session = cachedNext
                        OverlaySessionHolder.current = cachedNext
                        syncPublicProgress(cachedNext)
                        renderSession(cachedNext, resetScroll = true)
                        updateNotification(cachedNext)
                        return
                    }
                } else if (delta < 0) {
                    chapterCache.takePrev(current)?.let { cachedPrev ->
                        session = cachedPrev
                        OverlaySessionHolder.current = cachedPrev
                        syncPublicProgress(cachedPrev)
                        renderSession(cachedPrev, resetScroll = true)
                        updateNotification(cachedPrev)
                        return
                    }
                }

                val isMangaDex = com.comicjunction.app.mangadex.MangaDexUrlParser.isMangaDexSeriesUrl(current.sourceUrl)
                val targetChHint = (current.chapter + delta).coerceAtLeast(0)
                val root = UrlUtils.extractRootDomain(current.sourceUrl)
                val targetUrl = if (isMangaDex) {
                    if (delta > 0) current.nextUrl else current.prevUrl
                } else {
                    PanelExtractor.resolveChapterUrl(
                        currentUrl = current.sourceUrl,
                        extractedUrl = if (delta > 0) current.nextUrl else current.prevUrl,
                        targetChapterNumber = targetChHint,
                        allowedRoot = root
                    )
                }
                if (targetUrl.isNullOrBlank()) {
                    statusText?.text = if (delta > 0) "Next chapter not found" else "Prev chapter not found"
                    statusText?.visibility = View.VISIBLE
                    return
                }

                loadingSpinner?.visibility = View.VISIBLE
                statusText?.text = "Loading Ch. $targetChHint..."
                statusText?.visibility = View.VISIBLE
                panelsContainer?.removeAllViews()

                if (isMangaDex) {
                    val useDataSaver = app.settings.state.value.downloadCompressionKey != "original"
                    navJob = serviceScope.launch {
                        val parsed = com.comicjunction.app.mangadex.MangaDexUrlParser.parse(targetUrl)
                        val chapterId = (parsed as? com.comicjunction.app.mangadex.ParsedMangaDexUrl.Chapter)?.chapterId
                        if (chapterId == null) {
                            loadingSpinner?.visibility = View.GONE
                            statusText?.text = "Couldn't open MangaDex chapter"
                            statusText?.visibility = View.VISIBLE
                            return@launch
                        }
                        val mangaId = com.comicjunction.app.mangadex.MangaDexReaderClient.resolveMangaId(current.sourceUrl).getOrNull()
                        val feed = mangaId?.let {
                            com.comicjunction.app.mangadex.MangaDexReaderClient.fetchEnglishFeed(it)
                        } as? com.comicjunction.app.mangadex.MangaDexFeedResult.Success
                        val chapters = feed?.chapters.orEmpty()
                        val idx = chapters.indexOfFirst { it.id == chapterId }
                        val payload = com.comicjunction.app.mangadex.MangaDexReaderClient.fetchAtHomePages(
                            chapterId = chapterId,
                            useDataSaver = useDataSaver
                        ).getOrNull()
                        loadingSpinner?.visibility = View.GONE
                        if (payload == null || payload.imageUrls.isEmpty()) {
                            statusText?.text = "Couldn't load Ch. $targetChHint"
                            statusText?.visibility = View.VISIBLE
                            return@launch
                        }
                        chapterCache.recordPreviousForDirection(current, delta)
                        val chInfo = chapters.getOrNull(idx)
                        val updated = current.copy(
                            chapter = chInfo?.chapterNumber ?: targetChHint,
                            sourceUrl = chInfo?.webUrl ?: targetUrl,
                            imageUrls = payload.imageUrls,
                            nextUrl = chapters.getOrNull(idx + 1)?.webUrl,
                            prevUrl = if (idx > 0) chapters.getOrNull(idx - 1)?.webUrl else null,
                            userAgent = com.comicjunction.app.mangadex.MangaDexReaderClient.USER_AGENT,
                            cookies = null
                        )
                        session = updated
                        OverlaySessionHolder.current = updated
                        syncPublicProgress(updated)
                        renderSession(updated, resetScroll = true)
                        updateNotification(updated)
                    }
                    return
                }

                val learnedNext = if (!current.isPrivate) app.navLearningStore.getNextSelector(root) else null
                val learnedPrev = if (!current.isPrivate) app.navLearningStore.getPrevSelector(root) else null

                navJob = serviceScope.launch {
                    val fetched = PanelExtractor.extractFromUrl(
                        context = this@OverlayReaderService,
                        url = targetUrl,
                        chapterFallback = targetChHint,
                        adBlocker = app.adBlocker,
                        userAgent = current.userAgent,
                        desktopMode = current.desktopMode,
                        learnedNextPacked = learnedNext,
                        learnedPrevPacked = learnedPrev,
                        allowedRoot = root
                    )
                    loadingSpinner?.visibility = View.GONE
                    if (fetched == null || fetched.isCloudflare || fetched.imageUrls.isEmpty()) {
                        statusText?.text = if (fetched?.isCloudflare == true) {
                            "Cloudflare check — open ComicJunction"
                        } else {
                            "Couldn't load Ch. $targetChHint"
                        }
                        statusText?.visibility = View.VISIBLE
                        return@launch
                    }
                    chapterCache.recordPreviousForDirection(current, delta)
                    val updated = current.copy(
                        chapter = fetched.chapterNumber,
                        sourceUrl = fetched.sourceUrl,
                        imageUrls = fetched.imageUrls,
                        nextUrl = fetched.nextUrl,
                        prevUrl = fetched.prevUrl,
                        userAgent = fetched.userAgent ?: current.userAgent,
                        cookies = fetched.cookies ?: current.cookies
                    )
                    session = updated
                    OverlaySessionHolder.current = updated
                    syncPublicProgress(updated)
                    renderSession(updated, resetScroll = true)
                    updateNotification(updated)
                }
            }
        }
    }

    private fun syncPublicProgress(updated: OverlaySession) {
        if (updated.isPrivate || updated.manhwaId <= 0L) return
        serviceScope.launch(Dispatchers.IO) {
            runCatching {
                app.repository.setChapter(updated.manhwaId, updated.chapter)
                if (updated.sourceUrl.isNotBlank() && UrlUtils.isHttpOrHttps(updated.sourceUrl)) {
                    app.repository.updateTargetUrl(updated.manhwaId, updated.sourceUrl)
                }
                if (!com.comicjunction.app.service.TrackerState.activeIsPrivate.value &&
                    com.comicjunction.app.service.TrackerState.activeManhwaId.value == updated.manhwaId
                ) {
                    app.repository.getById(updated.manhwaId)?.let { entity ->
                        com.comicjunction.app.service.TrackerForegroundService.notifyInPlace(
                            this@OverlayReaderService,
                            entity
                        )
                    }
                }
            }
        }
    }

    private fun cancelPanelRequests() {
        panelDisposables.forEach { runCatching { it.dispose() } }
        panelDisposables.clear()
    }

    private fun makeHeaderChip(text: String, onClick: () -> Unit): TextView =
        windowController.makeHeaderChip(text, onClick)

    private fun makeHeaderIcon(symbol: String, tint: Int = Color.parseColor("#F3F4FA"), onClick: () -> Unit): TextView =
        windowController.makeHeaderIcon(symbol, tint, onClick)

    private fun makeFooterButton(label: String, primary: Boolean = false, onClick: () -> Unit): TextView =
        windowController.makeFooterButton(label, primary, onClick)

    private fun dp(value: Int): Int = windowController.dp(value)

    companion object {
        private const val CHANNEL_ID = "comic_junction_overlay"
        private const val NOTIFICATION_ID = 4209
        const val ACTION_STOP = "com.comicjunction.app.overlay.STOP"
        const val ACTION_TOGGLE_COLLAPSE = "com.comicjunction.app.overlay.TOGGLE"

        fun start(context: Context, session: OverlaySession) {
            OverlaySessionHolder.current = session
            val intent = Intent(context, OverlayReaderService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            OverlaySessionHolder.clear()
            runCatching {
                context.stopService(Intent(context, OverlayReaderService::class.java))
            }
        }
    }
}
