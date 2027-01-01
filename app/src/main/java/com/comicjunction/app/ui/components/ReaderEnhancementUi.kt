package com.comicjunction.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comicjunction.app.data.AutoScrollPreset
import com.comicjunction.app.data.CList
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.ui.theme.ComicColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Non-interactive Night Mode dimmer + warm blue-light tint overlay.
 * Does NOT consume touches, so scrolling/taps/zoom continue working untouched.
 */
@Composable
fun NightModeOverlay(
    enabled: Boolean,
    dimLevel: Float,
    warmthLevel: Float,
    modifier: Modifier = Modifier
) {
    if (!enabled) return
    val safeDim = dimLevel.coerceIn(0f, 0.80f)
    val safeWarm = (warmthLevel.coerceIn(0f, 0.65f) * 0.55f)
    Box(modifier = modifier.fillMaxSize()) {
        if (safeWarm > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFF9E44).copy(alpha = safeWarm))
            )
        }
        if (safeDim > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = safeDim))
            )
        }
    }
}

/**
 * Live blank white screen preview used while dragging Night Mode dim/warmth sliders
 * (matches system brightness slider visual feedback).
 */
@Composable
fun NightModeLivePreviewOverlay(
    dimLevel: Float,
    warmthLevel: Float,
    label: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        NightModeOverlay(
            enabled = true,
            dimLevel = dimLevel,
            warmthLevel = warmthLevel
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xCC0D0D16),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Night Mode Preview",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ComicColors.Primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Live alternating white/black page auto-scroll preview box for Settings.
 * Supports Continuous and Chunk (scroll → pause → scroll → pause) presets.
 */
@Composable
fun AutoScrollLivePreviewBox(
    preset: AutoScrollPreset,
    speedPxPerSec: Float,
    chunkPauseMs: Int,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var isPlaying by remember { mutableStateOf(true) }

    LaunchedEffect(preset, speedPxPerSec, chunkPauseMs, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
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
                    val delta = speedPxPerSec * dtSec
                    listState.dispatchRawDelta(delta)
                }
            }
        } else {
            val chunkPx = (160f + speedPxPerSec * 0.9f).coerceIn(140f, 380f)
            while (isActive) {
                var moved = 0f
                var lastNanos = 0L
                val stepSpeed = (speedPxPerSec * 2.2f).coerceIn(120f, 650f)
                while (isActive && moved < chunkPx) {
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
                delay(chunkPauseMs.toLong())
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(170.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, ComicColors.Border, RoundedCornerShape(14.dp))
    ) {
        LazyColumn(
            state = listState,
            userScrollEnabled = false,
            modifier = Modifier.fillMaxSize()
        ) {
            items(count = Int.MAX_VALUE) { idx ->
                val isWhite = idx % 2 == 0
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .background(if (isWhite) Color(0xFFF6F6F9) else Color(0xFF101016)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isWhite) "White Page ${(idx % 10) + 1}" else "Black Page ${(idx % 10) + 1}",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isWhite) Color(0xFF1A1A26) else Color(0xFFD8D8E6)
                    )
                }
            }
        }

        Surface(
            onClick = { isPlaying = !isPlaying },
            shape = RoundedCornerShape(10.dp),
            color = ComicColors.BadgeOverlay,
            border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.18f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (preset == AutoScrollPreset.CHUNK) "Chunk" else "Continuous",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
        }
    }
}

/**
 * Passive 28% / 44% / 28% tap zones layer:
 * - Never consumes down, drag, fling, swipe, or pinch events so normal scrolling and chapter swipes work.
 * - Fires only on a short single-finger tap (< touchSlop movement, < 300 ms).
 */
@Composable
fun TapZonesOverlay(
    enabled: Boolean,
    onScrollUp: () -> Unit,
    onScrollDown: () -> Unit,
    onToggleToolbar: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!enabled) return
    val latestUp by rememberUpdatedState(onScrollUp)
    val latestDown by rememberUpdatedState(onScrollDown)
    val latestToggle by rememberUpdatedState(onToggleToolbar)

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(enabled) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                    val startX = down.position.x
                    val startY = down.position.y
                    val downTime = down.uptimeMillis
                    var upTime = downTime
                    var lastX = startX
                    var lastY = startY
                    var multiTouch = false
                    var movedTooFar = false

                    do {
                        val event = awaitPointerEvent(pass = PointerEventPass.Final)
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) multiTouch = true
                        val tracked = event.changes.firstOrNull { it.id == down.id }
                        if (tracked != null) {
                            lastX = tracked.position.x
                            lastY = tracked.position.y
                            upTime = tracked.uptimeMillis
                            if (hypot(lastX - startX, lastY - startY) > slop) {
                                movedTooFar = true
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    val dt = upTime - downTime
                    val widthF = size.width.toFloat()
                    if (!multiTouch && !movedTooFar && dt in 1..300L && widthF > 0f) {
                        val frac = startX / widthF
                        when {
                            frac < 0.28f -> latestUp()
                            frac > 0.72f -> latestDown()
                            else -> latestToggle()
                        }
                    }
                }
            }
    )
}

/**
 * Shared pinch-zoom (1x..3x), zoomed horizontal pan, and edge-safe lower-half chapter swipe
 * gesture modifier used by both PanelReaderOverlay and OfflineReaderScreen.
 */
fun Modifier.readerZoomAndSwipe(
    edgeMarginPx: Float,
    swipeThresholdPx: Float,
    getZoomScale: () -> Float,
    setZoomScale: (Float) -> Unit,
    getPanX: () -> Float,
    setPanX: (Float) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSwipeFeedback: (String) -> Unit
): Modifier = this.pointerInput(edgeMarginPx, swipeThresholdPx) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val startX = down.position.x
        val startY = down.position.y
        val widthF = size.width.toFloat()
        val heightF = size.height.toFloat()

        val eligibleForSwipe = startY >= heightF * 0.52f &&
            startX > edgeMarginPx &&
            startX < (widthF - edgeMarginPx)

        var totalDx = 0f
        var totalDy = 0f
        var multiTouchSeen = false
        var lastX = startX
        var lastY = startY

        do {
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val pressed = event.changes.filter { it.pressed }
            if (pressed.size >= 2) {
                multiTouchSeen = true
                val zoomChange = event.calculateZoom()
                val panChange = event.calculatePan()
                val nextScale = (getZoomScale() * zoomChange).coerceIn(1f, 3f)
                setZoomScale(nextScale)
                if (nextScale <= 1.01f) {
                    setPanX(0f)
                } else {
                    val maxPan = (size.width * (nextScale - 1f)) / 2f
                    setPanX((getPanX() + panChange.x).coerceIn(-maxPan, maxPan))
                }
                event.changes.forEach { it.consume() }
            } else if (pressed.size == 1 && !multiTouchSeen) {
                val p = pressed[0].position
                val stepDx = p.x - lastX
                val stepDy = p.y - lastY
                lastX = p.x
                lastY = p.y
                totalDx += stepDx
                totalDy += stepDy

                val curScale = getZoomScale()
                if (curScale > 1.02f && abs(stepDx) > abs(stepDy)) {
                    val maxPan = (size.width * (curScale - 1f)) / 2f
                    setPanX((getPanX() + stepDx).coerceIn(-maxPan, maxPan))
                    pressed[0].consume()
                }
            }
        } while (event.changes.any { it.pressed })

        if (!multiTouchSeen && eligibleForSwipe && getZoomScale() <= 1.02f &&
            abs(totalDx) >= swipeThresholdPx && abs(totalDx) > abs(totalDy) * 1.5f
        ) {
            if (totalDx < 0f) {
                onSwipeFeedback("Next Chapter →")
                onNextChapter()
            } else {
                onSwipeFeedback("← Prev Chapter")
                onPrevChapter()
            }
        }
    }
}

fun formatReadTimerCountdown(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val m = safe / 60
    val s = safe % 60
    return if (m >= 60) {
        val h = m / 60
        val rm = m % 60
        String.format("%d:%02d:%02d", h, rm, s)
    } else {
        String.format("%d:%02d", m, s)
    }
}


