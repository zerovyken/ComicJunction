package com.comicjunction.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.request.CachePolicy
import com.comicjunction.app.data.AutoScrollPreset
import com.comicjunction.app.data.ReaderEventBus
import com.comicjunction.app.data.ScrollPosition
import com.comicjunction.app.data.SettingsState
import com.comicjunction.app.data.VolumeKeyCommand
import com.comicjunction.app.download.DownloadQueueStatus
import com.comicjunction.app.mangadex.MangaDexFeedResult
import com.comicjunction.app.panel.PanelChapterData
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.comicjunction.app.ui.components.DownloadProgressBanner
import com.comicjunction.app.ui.components.NightModeOverlay
import com.comicjunction.app.ui.components.TapZonesOverlay
import com.comicjunction.app.ui.components.formatReadTimerCountdown
import com.comicjunction.app.ui.components.readerZoomAndSwipe
import com.comicjunction.app.ui.theme.ComicColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Streaming vertical strip viewer for Panel Mode.
 * Loads extracted panel images with WebView cookies, User-Agent, and Referer
 * headers using RAM cache only (`CachePolicy.DISABLED` for disk).
 *
 * Gestures:
 * - Single tap: toggle HUD
 * - Double tap: toggle zoom (1x ↔ 2.2x)
 * - Two-finger pinch: zoom (1x–3x) & pan horizontally
 * - Lower-screen edge-safe swipe left/right: Next / Prev chapter
 * - Long press panel: Set as Cover or Hide & Block
 */
@Composable
fun PanelReaderOverlay(
    title: String,
    currentChapter: Int,
    panelData: PanelChapterData?,
    isScanning: Boolean,
    isExpandingPanels: Boolean = false,
    scanMessage: String,
    errorMessage: String?,
    noEnglishInfo: MangaDexFeedResult.NoEnglishChapters? = null,
    isNextPrefetched: Boolean,
    isPrevCached: Boolean = false,
    isAutoTracking: Boolean,
    sessionDelta: Int,
    downloadStatus: DownloadQueueStatus,
    isPrivate: Boolean,
    onToggleOverlayVisibility: Boolean = true,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onStartStopAutoTrack: () -> Unit,
    onOpenSaveSheet: () -> Unit,
    onOpenOverlay: () -> Unit = {},
    onRefreshChapter: () -> Unit,
    onSwitchToWebView: () -> Unit,
    onSearchGoogle: () -> Unit = {},
    onSearchDdg: () -> Unit = {},
    onExitToLibrary: () -> Unit,
    onCancelDownload: () -> Unit,
    onDismissDownloadStatus: () -> Unit,
    onNearChapterEnd: () -> Unit,
    onLongPressPanel: (imageUrl: String, userAgent: String?, cookies: String?, refererUrl: String?) -> Unit,
    settings: SettingsState = SettingsState(),
    onToggleNightMode: () -> Unit = {},
    onLoadScrollPosition: (chapter: Int) -> ScrollPosition? = { null },
    onSaveScrollPosition: (chapter: Int, index: Int, offset: Int) -> Unit = { _, _, _ -> },
    isRefetchingMissing: Boolean = false,
    onRefetchMissing: () -> Unit = {}
) {
    val density = LocalDensity.current
    val viewportHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var showHud by remember { mutableStateOf(onToggleOverlayVisibility) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }

    val isAutoScrollActive by ReaderEventBus.isAutoScrollActive.collectAsState()
    val readTimerRemaining by ReaderEventBus.readTimerRemainingSec.collectAsState()

    var swipeBadgeLabel by remember { mutableStateOf<String?>(null) }
    var swipeBadgeJob by remember { mutableStateOf<Job?>(null) }

    val edgeMarginPx = with(density) { 32.dp.toPx() }
    val swipeThresholdPx = with(density) { 72.dp.toPx() }

    val latestOnNext by rememberUpdatedState(onNextChapter)
    val latestOnPrev by rememberUpdatedState(onPrevChapter)

    val activeUrl = panelData?.sourceUrl.orEmpty()
    val panels = panelData?.imageUrls.orEmpty()

    // Restore scroll position once panels arrive for this chapter
    var restoredForChapter by remember(activeUrl, currentChapter) { mutableStateOf(false) }
    LaunchedEffect(activeUrl, currentChapter, panels.size, settings.resumeScrollEnabled) {
        if (!settings.resumeScrollEnabled || restoredForChapter || panels.isEmpty()) return@LaunchedEffect
        val saved = onLoadScrollPosition(currentChapter)
        if (saved != null && saved.index in panels.indices) {
            listState.scrollToItem(saved.index, saved.offset)
        }
        restoredForChapter = true
    }

    // Persist scroll position debounced
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    LaunchedEffect(activeUrl, currentChapter, settings.resumeScrollEnabled, panels.size) {
        if (!settings.resumeScrollEnabled || panels.isEmpty()) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .debounce(500L)
            .collect { (idx, off) ->
                onSaveScrollPosition(currentChapter, idx, off)
            }
    }

    DisposableEffect(currentChapter) {
        onDispose {
            if (settings.resumeScrollEnabled && panels.isNotEmpty()) {
                onSaveScrollPosition(currentChapter, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            }
        }
    }

    // Only stop auto-scroll when actually leaving Panel Mode (not during auto-next chapter transition)
    DisposableEffect(Unit) {
        onDispose {
            ReaderEventBus.setAutoScrollActive(false)
        }
    }

    // Auto-scroll loop (Continuous or Chunk) + auto-next chapter at end (auto-scroll ONLY)
    var autoNextTriggeredForUrl by remember(activeUrl, currentChapter) { mutableStateOf(false) }
    LaunchedEffect(
        isAutoScrollActive,
        settings.autoScrollPresetKey,
        settings.autoScrollSpeed,
        settings.autoScrollChunkPauseMs,
        activeUrl,
        isScanning,
        panels.isNotEmpty()
    ) {
        if (!isAutoScrollActive || isScanning || panels.isEmpty()) return@LaunchedEffect
        val preset = AutoScrollPreset.fromKey(settings.autoScrollPresetKey)

        suspend fun triggerAutoNextIfAtBottom() {
            if (!isAutoScrollActive || autoNextTriggeredForUrl || isExpandingPanels) return
            autoNextTriggeredForUrl = true
            swipeBadgeJob?.cancel()
            swipeBadgeLabel = "Auto-next Ch. ${currentChapter + 1}..."
            swipeBadgeJob = scope.launch {
                delay(1_150L)
                swipeBadgeLabel = null
            }
            delay(1_150L)
            if (ReaderEventBus.isAutoScrollActive.value) {
                latestOnNext()
            }
        }

        if (preset == AutoScrollPreset.CONTINUOUS) {
            var lastNanos = 0L
            while (isActive) {
                var hitEnd = false
                withFrameNanos { now ->
                    if (lastNanos == 0L) {
                        lastNanos = now
                        return@withFrameNanos
                    }
                    val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.06f)
                    lastNanos = now
                    val moved = listState.dispatchRawDelta(settings.autoScrollSpeed * dtSec)
                    if (moved == 0f && !listState.canScrollForward) {
                        hitEnd = true
                    }
                }
                if (hitEnd) {
                    triggerAutoNextIfAtBottom()
                    break
                }
            }
        } else {
            val chunkPx = (viewportHeightPx * 0.65f).coerceIn(280f, 900f)
            while (isActive) {
                if (!listState.canScrollForward) {
                    triggerAutoNextIfAtBottom()
                    break
                }
                var moved = 0f
                var lastNanos = 0L
                val stepSpeed = (settings.autoScrollSpeed * 2.8f).coerceIn(180f, 1100f)
                while (isActive && moved < chunkPx && listState.canScrollForward) {
                    withFrameNanos { now ->
                        if (lastNanos == 0L) {
                            lastNanos = now
                            return@withFrameNanos
                        }
                        val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.06f)
                        lastNanos = now
                        val step = minOf(stepSpeed * dtSec, chunkPx - moved)
                        listState.dispatchRawDelta(step)
                        moved += step
                    }
                }
                if (!listState.canScrollForward) {
                    triggerAutoNextIfAtBottom()
                    break
                }
                delay(settings.autoScrollChunkPauseMs.toLong())
            }
        }
    }

    // Hardware volume key navigation
    LaunchedEffect(viewportHeightPx) {
        ReaderEventBus.volumeCommands.collect { cmd ->
            when (cmd) {
                VolumeKeyCommand.SCROLL_UP -> {
                    ReaderEventBus.setAutoScrollActive(false)
                    scope.launch { listState.animateScrollBy(-viewportHeightPx * 0.62f) }
                }
                VolumeKeyCommand.SCROLL_DOWN -> {
                    ReaderEventBus.setAutoScrollActive(false)
                    scope.launch { listState.animateScrollBy(viewportHeightPx * 0.62f) }
                }
                VolumeKeyCommand.NEXT_CHAPTER -> latestOnNext()
                VolumeKeyCommand.PREV_CHAPTER -> latestOnPrev()
            }
        }
    }

    fun showSwipeFeedback(label: String) {
        swipeBadgeJob?.cancel()
        swipeBadgeLabel = label
        swipeBadgeJob = scope.launch {
            delay(650L)
            swipeBadgeLabel = null
        }
    }

    // Reset scroll & zoom ONLY when navigating to a genuinely different chapter URL
    // (never when background full-scan appends panels 12+ to the same chapter!).
    LaunchedEffect(activeUrl) {
        if (activeUrl.isNotBlank()) {
            zoomScale = 1f
            panX = 0f
            listState.scrollToItem(0)
        }
    }

    // Trigger next-chapter extraction & RAM image pre-caching once the reader passes 55%
    val reachedPrefetchThreshold by remember(panels.size, activeUrl) {
        derivedStateOf {
            if (panels.size < 4) return@derivedStateOf false
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= (panels.size * 0.55f).toInt()
        }
    }
    LaunchedEffect(reachedPrefetchThreshold, activeUrl, isExpandingPanels) {
        if (reachedPrefetchThreshold && !isScanning && !isExpandingPanels && panelData != null) {
            onNearChapterEnd()
        }
    }

    val currentPageIndex by remember(panels.size) {
        derivedStateOf {
            if (panels.isEmpty()) 0
            else (listState.firstVisibleItemIndex + 1).coerceIn(1, panels.size)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .readerZoomAndSwipe(
                edgeMarginPx = edgeMarginPx,
                swipeThresholdPx = swipeThresholdPx,
                getZoomScale = { zoomScale },
                setZoomScale = { zoomScale = it },
                getPanX = { panX },
                setPanX = { panX = it },
                onPrevChapter = { latestOnPrev() },
                onNextChapter = { latestOnNext() },
                onSwipeFeedback = { showSwipeFeedback(it) }
            )
    ) {
        when {
            isScanning -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = ComicColors.Primary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = scanMessage.ifBlank { "Loading panels..." },
                        style = MaterialTheme.typography.titleSmall,
                        color = ComicColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Blocking site scripts & heavy assets",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                    TextButton(onClick = onSwitchToWebView) {
                        Text("Open in WebView instead", color = ComicColors.Primary)
                    }
                }
            }

            noEnglishInfo != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MangaDexNoEnglishCard(
                        info = noEnglishInfo,
                        onSearchGoogle = onSearchGoogle,
                        onSearchDdg = onSearchDdg,
                        onOpenWebView = onSwitchToWebView
                    )
                }
            }

            panelData?.isCloudflare == true -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = ComicColors.Amber.copy(alpha = 0.14f),
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = ComicColors.Amber,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Text(
                        text = "Verification needed",
                        style = MaterialTheme.typography.titleMedium,
                        color = ComicColors.TextPrimary
                    )
                    Text(
                        text = "This site wants a quick browser check. Open it in WebView once, then switch back to Panel Mode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onSwitchToWebView,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open in WebView")
                    }
                }
            }

            panels.isEmpty() -> {
                val msg = errorMessage ?: "No comic panels found on this page"
                val isNetworkOrDns = msg.contains("resolve host", ignoreCase = true) ||
                    msg.contains("No address", ignoreCase = true) ||
                    msg.contains("connect", ignoreCase = true) ||
                    msg.contains("timeout", ignoreCase = true) ||
                    msg.contains("MangaDex", ignoreCase = true) ||
                    msg.contains("HTTP", ignoreCase = true) ||
                    msg.contains("rate limit", ignoreCase = true)
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (isNetworkOrDns) "Could not reach server" else msg,
                        style = MaterialTheme.typography.titleMedium,
                        color = ComicColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (isNetworkOrDns) {
                            "$msg\nTry changing DNS in Settings → Network & DNS (or set Android Private DNS to Automatic). If it still fails, use a VPN or another source."
                        } else {
                            "Some canvas or script-heavy pages read best in WebView."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onRefreshChapter,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            border = BorderStroke(1.dp, ComicColors.Border)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", color = ComicColors.TextPrimary, maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = onSwitchToWebView,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open WebView", maxLines = 1, softWrap = false)
                        }
                    }
                    if (isNetworkOrDns) {
                        TextButton(onClick = onSearchDdg) {
                            Text("Search Sources", color = ComicColors.Primary, maxLines = 1)
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panX
                        },
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    itemsIndexed(
                        items = panels,
                        key = { idx, url -> "${activeUrl}_${idx}_$url" }
                    ) { idx, imageUrl ->
                        LivePanelItem(
                            pageNumber = idx + 1,
                            imageUrl = imageUrl,
                            userAgent = panelData?.userAgent,
                            cookies = panelData?.cookies,
                            refererUrl = activeUrl,
                            isPrivate = isPrivate,
                            onTap = { showHud = !showHud },
                            onDoubleTap = {
                                if (zoomScale > 1.05f) {
                                    zoomScale = 1f
                                    panX = 0f
                                } else {
                                    zoomScale = 2.2f
                                }
                            },
                            onLongPress = {
                                onLongPressPanel(
                                    imageUrl,
                                    panelData?.userAgent,
                                    panelData?.cookies,
                                    activeUrl
                                )
                            }
                        )
                    }

                    // Background full-scan indicator when appending remaining panels from a WebView switch
                    if (isExpandingPanels) {
                        item(key = "expanding_footer_$activeUrl") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = ComicColors.Primary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = scanMessage.ifBlank { "Finding remaining panels..." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ComicColors.TextSecondary
                                )
                            }
                        }
                    }

                    // End-of-chapter card
                    item(key = "end_of_chapter_${activeUrl}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ComicColors.Background)
                                .padding(horizontal = 24.dp, vertical = 32.dp)
                                .navigationBarsPadding(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Finished Ch. $currentChapter",
                                style = MaterialTheme.typography.titleMedium,
                                color = ComicColors.TextPrimary
                            )
                            Button(
                                onClick = onNextChapter,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary),
                                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (isNextPrefetched) "Next Chapter (Ready)" else "Next Chapter",
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onPrevChapter,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ComicColors.Border),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.ChevronLeft, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = if (isPrevCached) "Prev •" else "Prev",
                                        color = ComicColors.TextPrimary
                                    )
                                }
                                OutlinedButton(
                                    onClick = onSwitchToWebView,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ComicColors.Border),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("WebView", color = ComicColors.TextPrimary)
                                }
                            }
                            Spacer(modifier = Modifier.height(72.dp))
                        }
                    }
                }
            }
        }

        // Centered swipe chapter feedback pill
        AnimatedVisibility(
            visible = swipeBadgeLabel != null,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 120.dp),
            enter = fadeIn() + scaleIn(initialScale = 0.86f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f)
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

        // Optional Tap Zones (Left=Up, Center=Menu, Right=Down)
        TapZonesOverlay(
            enabled = settings.tapZonesEnabled && panels.isNotEmpty() && !isScanning,
            onScrollUp = {
                ReaderEventBus.setAutoScrollActive(false)
                scope.launch { listState.animateScrollBy(-viewportHeightPx * 0.65f) }
            },
            onScrollDown = {
                ReaderEventBus.setAutoScrollActive(false)
                scope.launch { listState.animateScrollBy(viewportHeightPx * 0.65f) }
            },
            onToggleToolbar = { showHud = !showHud }
        )

        // Night Mode dimmer & warm tint over pages (underneath HUD so controls remain crisp)
        NightModeOverlay(
            enabled = settings.nightModeEnabled,
            dimLevel = settings.nightDimLevel,
            warmthLevel = settings.nightWarmthLevel
        )

        // Subtle status-bar scrim in full-screen mode so clock/Wi-Fi icons stay legible over panels
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        AnimatedVisibility(
            visible = !showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(statusBarTop + 20.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.62f),
                                Color.Black.copy(alpha = 0.22f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        // Top HUD overlay
        AnimatedVisibility(
            visible = showHud,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = Color(0xF011121A),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.10f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                var showMoreMenu by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onExitToLibrary) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to library",
                            tint = ComicColors.TextPrimary
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            color = ComicColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = ComicColors.Emerald,
                                modifier = Modifier.size(12.dp)
                            )
                            val countText = if (panels.isNotEmpty()) {
                                " • $currentPageIndex/${panels.size}${if (isExpandingPanels) "+" else ""}"
                            } else {
                                ""
                            }
                            val timerSuffix = readTimerRemaining?.let { " • ${formatReadTimerCountdown(it)}" }.orEmpty()
                            Text(
                                text = "Ch. $currentChapter$countText • Panel$timerSuffix",
                                style = MaterialTheme.typography.labelSmall,
                                color = ComicColors.Emerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (panels.isNotEmpty() && !isScanning) {
                        IconButton(onClick = { ReaderEventBus.toggleAutoScroll() }) {
                            Icon(
                                imageVector = if (isAutoScrollActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isAutoScrollActive) "Pause auto-scroll" else "Start auto-scroll",
                                tint = if (isAutoScrollActive) ComicColors.Primary else ComicColors.TextSecondary
                            )
                        }
                    }
                    IconButton(onClick = onToggleNightMode) {
                        Icon(
                            imageVector = Icons.Rounded.NightlightRound,
                            contentDescription = "Toggle Night Mode",
                            tint = if (settings.nightModeEnabled) ComicColors.Amber else ComicColors.TextSecondary
                        )
                    }
                    Surface(
                        onClick = onSwitchToWebView,
                        shape = RoundedCornerShape(10.dp),
                        color = ComicColors.SurfaceHigh,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = "Switch to WebView",
                                tint = ComicColors.TextPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Web",
                                style = MaterialTheme.typography.labelSmall,
                                color = ComicColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More reader actions",
                                tint = if (isRefetchingMissing) ComicColors.Sky else ComicColors.TextSecondary
                            )
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            containerColor = ComicColors.SurfaceElevated
                        ) {
                            if (panels.isNotEmpty() && !isScanning) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isRefetchingMissing) "ReFetching missing…" else "ReFetch missing panels",
                                            color = ComicColors.Sky
                                        )
                                    },
                                    leadingIcon = {
                                        if (isRefetchingMissing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = ComicColors.Sky
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.FindReplace,
                                                contentDescription = null,
                                                tint = ComicColors.Sky
                                            )
                                        }
                                    },
                                    enabled = !isRefetchingMissing,
                                    onClick = {
                                        showMoreMenu = false
                                        onRefetchMissing()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Floating overlay (PiP)", color = ComicColors.TextPrimary) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.PictureInPictureAlt,
                                            contentDescription = null,
                                            tint = ComicColors.TextSecondary
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        onOpenOverlay()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Rescan chapter", color = ComicColors.TextPrimary) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = ComicColors.TextSecondary
                                    )
                                },
                                enabled = !isScanning,
                                onClick = {
                                    showMoreMenu = false
                                    onRefreshChapter()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Bottom HUD overlay
        AnimatedVisibility(
            visible = showHud && !isScanning,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (downloadStatus.isPrivate == isPrivate &&
                    (downloadStatus.isRunning || !downloadStatus.message.isNullOrBlank())
                ) {
                    DownloadProgressBanner(
                        status = downloadStatus,
                        onCancel = onCancelDownload,
                        onDismiss = onDismissDownloadStatus
                    )
                }

                // Live chapter & quick save pills
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ComicColors.ToolbarOverlay,
                        border = BorderStroke(
                            1.dp,
                            if (isAutoTracking) ComicColors.Emerald.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f)
                        )
                    ) {
                        val deltaTxt = when {
                            sessionDelta > 0 -> " (+$sessionDelta)"
                            sessionDelta < 0 -> " ($sessionDelta)"
                            else -> ""
                        }
                        Text(
                            text = if (isAutoTracking) "Ch. $currentChapter$deltaTxt • Live" else "Ch. $currentChapter",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isAutoTracking) ComicColors.Emerald else ComicColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        onClick = onOpenSaveSheet,
                        enabled = panels.isNotEmpty(),
                        shape = RoundedCornerShape(999.dp),
                        color = ComicColors.ToolbarOverlay,
                        border = BorderStroke(
                            1.dp,
                            if (downloadStatus.isRunning) ComicColors.Emerald.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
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
                    if (panels.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ComicColors.ToolbarOverlay,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                        ) {
                            Text(
                                text = "$currentPageIndex / ${panels.size}${if (isExpandingPanels) "+" else ""}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ComicColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Main floating control bar
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ComicColors.ToolbarOverlay,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    shadowElevation = 10.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = onPrevChapter,
                            shape = RoundedCornerShape(12.dp),
                            color = ComicColors.SurfaceHigh,
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous", tint = ComicColors.TextPrimary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (isPrevCached) "Prev •" else "Prev",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ComicColors.TextPrimary
                                )
                            }
                        }

                        Surface(
                            onClick = onStartStopAutoTrack,
                            shape = RoundedCornerShape(12.dp),
                            color = if (isAutoTracking) ComicColors.Danger.copy(alpha = 0.2f) else ComicColors.Emerald.copy(alpha = 0.18f),
                            border = BorderStroke(
                                1.dp,
                                if (isAutoTracking) ComicColors.Danger.copy(alpha = 0.6f) else ComicColors.Emerald.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (isAutoTracking) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isAutoTracking) "Stop tracking" else "Start tracking",
                                    tint = if (isAutoTracking) ComicColors.Danger else ComicColors.Emerald,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = if (isAutoTracking) "Stop" else "Start",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isAutoTracking) ComicColors.Danger else ComicColors.Emerald
                                )
                            }
                        }

                        Surface(
                            onClick = onNextChapter,
                            shape = RoundedCornerShape(12.dp),
                            color = ComicColors.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = if (isNextPrefetched) "Next •" else "Next",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }

                        IconButton(
                            onClick = onExitToLibrary,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = "Library",
                                tint = ComicColors.TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }

        // Tiny floating pill to recall HUD when hidden during reading
        AnimatedVisibility(
            visible = !showHud && !isScanning && panels.isNotEmpty(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 12.dp, bottom = 14.dp),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                onClick = { showHud = true },
                shape = CircleShape,
                color = ComicColors.ToolbarOverlay.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
            ) {
                Text(
                    text = "$currentPageIndex/${panels.size}${if (isExpandingPanels) "+" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ComicColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

