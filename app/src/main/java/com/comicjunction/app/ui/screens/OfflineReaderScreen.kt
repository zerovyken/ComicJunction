package com.comicjunction.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.comicjunction.app.data.AutoScrollPreset
import com.comicjunction.app.data.ReaderEventBus
import com.comicjunction.app.data.ScrollPosition
import com.comicjunction.app.data.SettingsState
import com.comicjunction.app.data.VolumeKeyCommand
import com.comicjunction.app.download.OfflineChapterInfo
import com.comicjunction.app.ui.components.NightModeOverlay
import com.comicjunction.app.ui.components.TapZonesOverlay
import com.comicjunction.app.ui.components.formatReadTimerCountdown
import com.comicjunction.app.ui.components.readerZoomAndSwipe
import com.comicjunction.app.ui.theme.ComicColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.hypot

/**
 * Vertical strip reader for downloaded chapters.
 * Public chapters load from sandboxed `.bin` files; private chapters decrypt in RAM.
 */
@OptIn(kotlinx.coroutines.FlowPreview::class, ExperimentalMaterial3Api::class)
@Composable
fun OfflineReaderScreen(
    title: String,
    isPrivate: Boolean,
    chapter: Int,
    availableChapters: List<OfflineChapterInfo>,
    getPublicPages: (Int) -> List<File>,
    getPrivatePageNames: (Int) -> List<String>,
    loadPrivatePageBytes: suspend (chapter: Int, fileName: String) -> ByteArray?,
    onSelectChapter: (Int) -> Unit,
    onDeleteChapter: (Int) -> Unit,
    onOpenOverlay: () -> Unit = {},
    settings: SettingsState = SettingsState(),
    onToggleNightMode: () -> Unit = {},
    onLoadScrollPosition: (chapter: Int) -> ScrollPosition? = { null },
    onSaveScrollPosition: (chapter: Int, index: Int, offset: Int) -> Unit = { _, _, _ -> },
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val viewportHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val edgeMarginPx = with(density) { 40.dp.toPx() }
    val swipeThresholdPx = with(density) { 72.dp.toPx() }
    val listState = rememberLazyListState()
    var showOverlay by remember { mutableStateOf(!settings.autoHideToolbarOnLaunch) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showChapterPicker by remember { mutableStateOf(false) }
    var swipeFeedback by remember { mutableStateOf<String?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }

    val isAutoScrollActive by ReaderEventBus.isAutoScrollActive.collectAsState()
    val readTimerRemaining by ReaderEventBus.readTimerRemainingSec.collectAsState()

    val publicFiles = remember(chapter, isPrivate) {
        if (isPrivate) emptyList() else getPublicPages(chapter)
    }
    val privateNames = remember(chapter, isPrivate) {
        if (isPrivate) getPrivatePageNames(chapter) else emptyList()
    }
    val pageCount = if (isPrivate) privateNames.size else publicFiles.size
    val currentPageIndex by remember(pageCount) {
        derivedStateOf {
            if (pageCount <= 0) 0 else (listState.firstVisibleItemIndex + 1).coerceIn(1, pageCount)
        }
    }

    val sortedNums = remember(availableChapters) { availableChapters.map { it.chapter }.sorted() }
    val curIdx = sortedNums.indexOf(chapter)
    val prevChapter = if (curIdx > 0) sortedNums[curIdx - 1] else null
    val nextChapter = if (curIdx >= 0 && curIdx < sortedNums.lastIndex) sortedNums[curIdx + 1] else null
    val latestOnSelect by rememberUpdatedState(onSelectChapter)
    val latestPrev by rememberUpdatedState(prevChapter)
    val latestNext by rememberUpdatedState(nextChapter)

    LaunchedEffect(swipeFeedback) {
        if (swipeFeedback != null) {
            delay(850L)
            swipeFeedback = null
        }
    }

    // Restore saved scroll position (or start at top) when chapter changes
    LaunchedEffect(chapter, pageCount) {
        zoomScale = 1f
        panX = 0f
        if (settings.resumeScrollEnabled && pageCount > 0) {
            val saved = onLoadScrollPosition(chapter)
            if (saved != null && saved.index in 0 until pageCount) {
                listState.scrollToItem(saved.index, saved.offset)
            } else {
                listState.scrollToItem(0)
            }
        } else {
            listState.scrollToItem(0)
        }
    }

    // Save scroll position as user scrolls
    LaunchedEffect(chapter, settings.resumeScrollEnabled, pageCount) {
        if (!settings.resumeScrollEnabled || pageCount == 0) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .debounce(500L)
            .collect { (idx, off) ->
                onSaveScrollPosition(chapter, idx, off)
            }
    }

    // Pause auto-scroll when leaving offline reader
    DisposableEffect(Unit) {
        onDispose {
            ReaderEventBus.setAutoScrollActive(false)
            if (settings.resumeScrollEnabled && pageCount > 0) {
                onSaveScrollPosition(chapter, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            }
        }
    }

    // Auto-scroll loop (Continuous or Chunk)
    LaunchedEffect(
        isAutoScrollActive,
        settings.autoScrollPresetKey,
        settings.autoScrollSpeed,
        settings.autoScrollChunkPauseMs,
        chapter
    ) {
        if (!isAutoScrollActive) return@LaunchedEffect
        val preset = AutoScrollPreset.fromKey(settings.autoScrollPresetKey)
        if (preset == AutoScrollPreset.CONTINUOUS) {
            var lastNanos = 0L
            while (isActive) {
                withFrameNanos { now ->
                    if (lastNanos == 0L) {
                        lastNanos = now
                        return@withFrameNanos
                    }
                    val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.06f)
                    lastNanos = now
                    val moved = listState.dispatchRawDelta(settings.autoScrollSpeed * dtSec)
                    if (moved == 0f && !listState.canScrollForward) {
                        ReaderEventBus.setAutoScrollActive(false)
                    }
                }
            }
        } else {
            val chunkPx = (viewportHeightPx * 0.65f).coerceIn(280f, 900f)
            while (isActive) {
                if (!listState.canScrollForward) {
                    ReaderEventBus.setAutoScrollActive(false)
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
                delay(settings.autoScrollChunkPauseMs.toLong())
            }
        }
    }

    // Hardware volume key navigation
    LaunchedEffect(prevChapter, nextChapter, viewportHeightPx) {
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
                VolumeKeyCommand.NEXT_CHAPTER -> if (nextChapter != null) onSelectChapter(nextChapter)
                VolumeKeyCommand.PREV_CHAPTER -> if (prevChapter != null) onSelectChapter(prevChapter)
            }
        }
    }

    BackHandler(onBack = onBack)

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
                onPrevChapter = { latestPrev?.let { latestOnSelect(it) } },
                onNextChapter = { latestNext?.let { latestOnSelect(it) } },
                onSwipeFeedback = { msg ->
                    val canMove = if (msg.startsWith("Next")) latestNext != null else latestPrev != null
                    if (canMove) swipeFeedback = msg
                }
            )
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                var lastTapTime = 0L
                var lastTapX = 0f
                var lastTapY = 0f
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                    val startX = down.position.x
                    val startY = down.position.y
                    val downTime = down.uptimeMillis
                    var upTime = downTime
                    var multiTouch = false
                    var movedTooFar = false

                    do {
                        val event = awaitPointerEvent(pass = PointerEventPass.Final)
                        if (event.changes.count { it.pressed } >= 2) multiTouch = true
                        val tracked = event.changes.firstOrNull { it.id == down.id }
                        if (tracked != null) {
                            upTime = tracked.uptimeMillis
                            if (hypot(tracked.position.x - startX, tracked.position.y - startY) > slop) {
                                movedTooFar = true
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (!multiTouch && !movedTooFar && (upTime - downTime) in 1..280L) {
                        val isDouble = (upTime - lastTapTime) in 1..280L &&
                            hypot(startX - lastTapX, startY - lastTapY) < 96f
                        if (isDouble) {
                            lastTapTime = 0L
                            if (zoomScale > 1.05f) {
                                zoomScale = 1f
                                panX = 0f
                            } else {
                                zoomScale = 2.2f
                            }
                        } else {
                            lastTapTime = upTime
                            lastTapX = startX
                            lastTapY = startY
                        }
                    }
                }
            }
            .clickable(
                enabled = !settings.tapZonesEnabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { showOverlay = !showOverlay }
    ) {
        if (pageCount == 0) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "No saved pages for Ch. $chapter",
                    style = MaterialTheme.typography.titleMedium,
                    color = ComicColors.TextPrimary
                )
                TextButton(onClick = onBack) {
                    Text("Go Back", color = ComicColors.Primary)
                }
            }
        } else {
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
                if (isPrivate) {
                    itemsIndexed(
                        items = privateNames,
                        key = { _, name -> "pv_${chapter}_$name" }
                    ) { _, fileName ->
                        PrivateOfflinePageItem(
                            chapter = chapter,
                            fileName = fileName,
                            loadBytes = loadPrivatePageBytes
                        )
                    }
                } else {
                    itemsIndexed(
                        items = publicFiles,
                        key = { _, file -> file.absolutePath }
                    ) { _, file ->
                        val request = remember(file.absolutePath) {
                            ImageRequest.Builder(context)
                                .data(file)
                                .memoryCacheKey("off_${file.absolutePath}")
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = request,
                            contentDescription = null,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp)
                        )
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(96.dp))
                }
            }
        }

        // Optional Tap Zones (Left=Up, Center=Menu, Right=Down)
        TapZonesOverlay(
            enabled = settings.tapZonesEnabled && pageCount > 0,
            onScrollUp = {
                ReaderEventBus.setAutoScrollActive(false)
                scope.launch { listState.animateScrollBy(-viewportHeightPx * 0.65f) }
            },
            onScrollDown = {
                ReaderEventBus.setAutoScrollActive(false)
                scope.launch { listState.animateScrollBy(viewportHeightPx * 0.65f) }
            },
            onToggleToolbar = { showOverlay = !showOverlay }
        )

        // Swipe chapter feedback pill
        AnimatedVisibility(
            visible = swipeFeedback != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xE611121A),
                border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.55f))
            ) {
                Text(
                    text = swipeFeedback.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }

        // Night Mode dimmer & warm tint over pages (underneath HUD so controls remain crisp)
        NightModeOverlay(
            enabled = settings.nightModeEnabled,
            dimLevel = settings.nightDimLevel,
            warmthLevel = settings.nightWarmthLevel
        )

        // Top overlay
        AnimatedVisibility(
            visible = showOverlay,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = Color(0xF011121A),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.10f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = ComicColors.TextPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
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
                                imageVector = Icons.Rounded.OfflinePin,
                                contentDescription = null,
                                tint = ComicColors.Emerald,
                                modifier = Modifier.size(12.dp)
                            )
                            val countPart = if (pageCount > 0) " • $currentPageIndex/$pageCount" else ""
                            val timerSuffix = readTimerRemaining?.let { " • ${formatReadTimerCountdown(it)}" }.orEmpty()
                            Text(
                                text = "Ch. $chapter$countPart • Offline$timerSuffix",
                                style = MaterialTheme.typography.labelSmall,
                                color = ComicColors.Emerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (pageCount > 0) {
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
                    if (pageCount > 0) {
                        IconButton(onClick = onOpenOverlay) {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = "Open floating overlay",
                                tint = ComicColors.TextSecondary
                            )
                        }
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete chapter",
                            tint = ComicColors.TextSecondary
                        )
                    }
                }
            }
        }

        // Bottom overlay
        AnimatedVisibility(
            visible = showOverlay,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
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
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        onClick = { if (prevChapter != null) onSelectChapter(prevChapter) },
                        enabled = prevChapter != null,
                        shape = RoundedCornerShape(12.dp),
                        color = if (prevChapter != null) ComicColors.SurfaceHigh else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronLeft,
                                contentDescription = "Previous chapter",
                                tint = if (prevChapter != null) ComicColors.TextPrimary else ComicColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = prevChapter?.let { "Ch. $it" } ?: "Start",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (prevChapter != null) ComicColors.TextPrimary else ComicColors.TextMuted,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        onClick = { if (sortedNums.size > 1) showChapterPicker = true },
                        enabled = sortedNums.size > 1,
                        shape = RoundedCornerShape(10.dp),
                        color = ComicColors.SurfaceHigh.copy(alpha = 0.72f),
                        border = BorderStroke(0.6.dp, ComicColors.Emerald.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "Ch. $chapter",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = ComicColors.Emerald,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        onClick = { if (nextChapter != null) onSelectChapter(nextChapter) },
                        enabled = nextChapter != null,
                        shape = RoundedCornerShape(12.dp),
                        color = if (nextChapter != null) ComicColors.Primary else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = nextChapter?.let { "Ch. $it" } ?: "End",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (nextChapter != null) Color.White else ComicColors.TextMuted,
                                fontWeight = if (nextChapter != null) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false
                            )
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Next chapter",
                                tint = if (nextChapter != null) Color.White else ComicColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showChapterPicker) {
        val pickerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showChapterPicker = false },
            sheetState = pickerSheetState,
            containerColor = ComicColors.SurfaceElevated,
            contentColor = ComicColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Jump to chapter (${sortedNums.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = ComicColors.TextPrimary
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(sortedNums, key = { _, ch -> "pick_$ch" }) { _, ch ->
                        val isCurrent = ch == chapter
                        val info = availableChapters.firstOrNull { it.chapter == ch }
                        Surface(
                            onClick = {
                                showChapterPicker = false
                                if (!isCurrent) onSelectChapter(ch)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isCurrent) ComicColors.Primary.copy(alpha = 0.2f) else ComicColors.Surface,
                            border = BorderStroke(
                                1.dp,
                                if (isCurrent) ComicColors.Primary.copy(alpha = 0.6f) else ComicColors.Border
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Chapter $ch",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCurrent) ComicColors.Primary else ComicColors.TextPrimary
                                )
                                if (info != null) {
                                    Text(
                                        text = "${info.pageCount} pages",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ComicColors.TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = ComicColors.SurfaceElevated,
            title = { Text("Delete Ch. $chapter?", color = ComicColors.TextPrimary) },
            text = {
                Text(
                    text = "Remove this saved offline chapter from device storage?",
                    color = ComicColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteChapter(chapter)
                    }
                ) {
                    Text("Delete", color = ComicColors.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = ComicColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun PrivateOfflinePageItem(
    chapter: Int,
    fileName: String,
    loadBytes: suspend (Int, String) -> ByteArray?
) {
    val context = LocalContext.current
    var bytes by remember(chapter, fileName) { mutableStateOf<ByteArray?>(null) }
    var loadFailed by remember(chapter, fileName) { mutableStateOf(false) }

    LaunchedEffect(chapter, fileName) {
        loadFailed = false
        val loaded = loadBytes(chapter, fileName)
        bytes = loaded
        if (loaded == null) loadFailed = true
    }

    val current = bytes
    when {
        loadFailed -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(Color(0xFF14141D)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Failed to load page",
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.Danger
                )
            }
        }
        current == null -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = ComicColors.Primary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        else -> {
            val request = remember(chapter, fileName, current) {
                ImageRequest.Builder(context)
                    .data(current)
                    .memoryCacheKey("pv_off_${chapter}_$fileName")
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp)
            )
        }
    }
}
