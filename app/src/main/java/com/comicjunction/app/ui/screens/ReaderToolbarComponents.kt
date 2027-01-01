package com.comicjunction.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.mangadex.MangaDexFeedResult
import com.comicjunction.app.ui.theme.ComicColors

@Composable
internal fun PickSourceBottomBar(
    currentUrl: String,
    onRefresh: () -> Unit,
    onSaveLink: () -> Unit,
    onCancel: () -> Unit
) {
    val host = remember(currentUrl) { UrlUtils.extractHost(currentUrl) ?: currentUrl }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ComicColors.ToolbarOverlay,
        border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.55f)),
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Open your series page",
                    style = MaterialTheme.typography.labelMedium,
                    color = ComicColors.TextPrimary
                )
                Text(
                    text = host,
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.height(36.dp),
                shape = RoundedCornerShape(11.dp),
                contentPadding = PaddingValues(horizontal = 9.dp),
                border = BorderStroke(1.dp, ComicColors.Border)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", modifier = Modifier.size(16.dp))
            }

            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.height(36.dp),
                shape = RoundedCornerShape(11.dp),
                contentPadding = PaddingValues(horizontal = 9.dp),
                border = BorderStroke(1.dp, ComicColors.Border)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Cancel", modifier = Modifier.size(16.dp))
            }

            Button(
                onClick = onSaveLink,
                modifier = Modifier.height(36.dp),
                shape = RoundedCornerShape(11.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Emerald, contentColor = Color(0xFF072118))
            ) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Save Link", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun ManualNavPromptStrip(
    dontAskAgain: Boolean,
    onDontAskAgainChange: (Boolean) -> Unit,
    onAnswerNext: () -> Unit,
    onAnswerPrev: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ComicColors.ToolbarOverlay,
        border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.5f)),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Did you tap:",
                    style = MaterialTheme.typography.labelMedium,
                    color = ComicColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                ToolbarPillButton(
                    onClick = onAnswerPrev,
                    containerColor = ComicColors.SurfaceHigh,
                    contentColor = ComicColors.TextPrimary,
                    modifier = Modifier.width(66.dp)
                ) {
                    Text("Prev", style = MaterialTheme.typography.labelMedium)
                }
                ToolbarPillButton(
                    onClick = onAnswerNext,
                    containerColor = ComicColors.Primary,
                    contentColor = Color.White,
                    modifier = Modifier.width(66.dp)
                ) {
                    Text("Next", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                ToolbarPillButton(
                    onClick = onDismiss,
                    containerColor = Color.Transparent,
                    contentColor = ComicColors.TextMuted,
                    modifier = Modifier.width(64.dp)
                ) {
                    Text("Not now", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onDontAskAgainChange(!dontAskAgain) }
                    .padding(end = 6.dp)
            ) {
                Checkbox(
                    checked = dontAskAgain,
                    onCheckedChange = onDontAskAgainChange,
                    modifier = Modifier.size(28.dp),
                    colors = CheckboxDefaults.colors(
                        checkedColor = ComicColors.Primary,
                        uncheckedColor = ComicColors.TextMuted
                    )
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Don't ask again for this series",
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextSecondary
                )
            }
        }
    }
}

@Composable
internal fun CloudflareReturnBanner(
    onReturnToPanelMode: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = ComicColors.ToolbarOverlay,
        border = BorderStroke(1.dp, ComicColors.Emerald.copy(alpha = 0.7f)),
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = ComicColors.Emerald,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Check cleared",
                style = MaterialTheme.typography.labelMedium,
                color = ComicColors.TextPrimary
            )
            Surface(
                onClick = onReturnToPanelMode,
                shape = RoundedCornerShape(999.dp),
                color = ComicColors.Emerald,
                contentColor = Color(0xFF072118)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(13.dp))
                    Text(
                        text = "Back to Panel Mode",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = ComicColors.TextMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
internal fun PanelLongPressSheet(
    hostLabel: String,
    canBlock: Boolean,
    onSetCover: () -> Unit,
    onBlockPanel: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ComicColors.SurfaceElevated,
        title = {
            Text(
                text = "Panel options",
                style = MaterialTheme.typography.titleMedium,
                color = ComicColors.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = onSetCover,
                    shape = RoundedCornerShape(12.dp),
                    color = ComicColors.SurfaceHigh,
                    border = BorderStroke(1.dp, ComicColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, tint = ComicColors.Primary)
                        Column {
                            Text(
                                text = "Set as Cover",
                                style = MaterialTheme.typography.labelLarge,
                                color = ComicColors.TextPrimary
                            )
                            Text(
                                text = "Use this image for the series card",
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                    }
                }
                if (canBlock) {
                    Surface(
                        onClick = onBlockPanel,
                        shape = RoundedCornerShape(12.dp),
                        color = ComicColors.Danger.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, ComicColors.Danger.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.Block, contentDescription = null, tint = ComicColors.Danger)
                            Column {
                                Text(
                                    text = "Hide & Block on this site",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ComicColors.Danger
                                )
                                Text(
                                    text = "Stop showing this banner on $hostLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ComicColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ComicColors.TextSecondary)
            }
        }
    )
}

@Composable
internal fun MangaDexNoEnglishCard(
    info: MangaDexFeedResult.NoEnglishChapters,
    onSearchGoogle: () -> Unit,
    onSearchDdg: () -> Unit,
    onOpenWebView: () -> Unit
) {
    val bodyText = when {
        info.hasExternalEnglish ->
            "This series doesn't host English chapters directly on MangaDex (they link to external sites). Search for another site instead or open it in WebView."
        info.hasOtherLanguages ->
            "English chapters aren't available on MangaDex for this series yet — only other languages were found. Search another site for English."
        else ->
            "No English chapters are available on MangaDex for this series. Search another site instead or open it in WebView."
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        shape = RoundedCornerShape(18.dp),
        color = ComicColors.Surface,
        border = BorderStroke(1.dp, ComicColors.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(ComicColors.Amber.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    tint = ComicColors.Amber,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = "English not available on MangaDex",
                style = MaterialTheme.typography.titleMedium,
                color = ComicColors.TextPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodySmall,
                color = ComicColors.TextSecondary,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onSearchDdg,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Search Sources", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = onOpenWebView) {
                Icon(Icons.Rounded.Web, contentDescription = null, modifier = Modifier.size(16.dp), tint = ComicColors.TextSecondary)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open WebView", color = ComicColors.TextSecondary)
            }
        }
    }
}

@Composable
internal fun ChapterLivePill(
    chapter: Int,
    isAutoTracking: Boolean,
    sessionDelta: Int
) {
    val borderColor by animateColorAsState(
        targetValue = if (isAutoTracking) {
            ComicColors.Emerald.copy(alpha = 0.65f)
        } else {
            Color.White.copy(alpha = 0.14f)
        },
        animationSpec = tween(220),
        label = "pill_border"
    )

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = ComicColors.ToolbarOverlay,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 5.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isAutoTracking) PulsingDot(color = ComicColors.Emerald)

            Text("Ch.", style = MaterialTheme.typography.labelMedium, color = ComicColors.TextSecondary)

            AnimatedContent(
                targetState = chapter,
                transitionSpec = {
                    val goingUp = targetState >= initialState
                    val slideIn = slideInVertically(tween(180)) { h -> if (goingUp) h else -h } + fadeIn(tween(160))
                    val slideOut = slideOutVertically(tween(180)) { h -> if (goingUp) -h else h } + fadeOut(tween(120))
                    (slideIn togetherWith slideOut).using(SizeTransform(clip = false))
                },
                label = "chapter_number_flip"
            ) { value ->
                Text(
                    text = value.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isAutoTracking) ComicColors.Emerald else ComicColors.TextPrimary
                )
            }

            if (isAutoTracking) {
                val deltaText = when {
                    sessionDelta > 0 -> "AUTO +$sessionDelta"
                    sessionDelta < 0 -> "AUTO $sessionDelta"
                    else -> "AUTO"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(ComicColors.EmeraldContainer)
                        .border(0.5.dp, ComicColors.Emerald.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = deltaText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = ComicColors.Emerald
                    )
                }
            }
        }
    }
}

@Composable
internal fun PulsingDot(color: Color) {
    val infinite = rememberInfiniteTransition(label = "auto_pulse")
    val alpha by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )
    Box(
        modifier = Modifier
            .size(7.dp)
            .graphicsLayer { this.alpha = alpha }
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
internal fun ReaderFloatingToolbar(
    isAutoTracking: Boolean,
    adBlockEnabled: Boolean,
    onPrevClick: () -> Unit,
    onStartStopClick: () -> Unit,
    onNextClick: () -> Unit,
    onToggleAdBlock: () -> Unit,
    onLibraryClick: () -> Unit,
    onCollapseClick: () -> Unit
) {
    val startStopBg by animateColorAsState(
        targetValue = if (isAutoTracking) ComicColors.Danger else ComicColors.Primary,
        animationSpec = tween(220),
        label = "start_stop_bg"
    )
    val startStopFg by animateColorAsState(
        targetValue = if (isAutoTracking) Color(0xFF1F070B) else Color.White,
        animationSpec = tween(220),
        label = "start_stop_fg"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ComicColors.ToolbarOverlay,
        border = BorderStroke(
            1.dp,
            if (isAutoTracking) ComicColors.Emerald.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.14f)
        ),
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ToolbarPillButton(
                onClick = onPrevClick,
                containerColor = ComicColors.SurfaceHigh,
                contentColor = ComicColors.TextPrimary,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous chapter", modifier = Modifier.size(16.dp))
                Text("Prev", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }

            ToolbarPillButton(
                onClick = onStartStopClick,
                containerColor = startStopBg,
                contentColor = startStopFg,
                modifier = Modifier.weight(1.22f)
            ) {
                AnimatedContent(
                    targetState = isAutoTracking,
                    transitionSpec = {
                        (scaleIn(initialScale = 0.8f, animationSpec = tween(160)) + fadeIn(tween(150))) togetherWith
                            (scaleOut(targetScale = 0.8f, animationSpec = tween(130)) + fadeOut(tween(120)))
                    },
                    label = "start_stop_morph"
                ) { active ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (active) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = if (active) "Stop tracking" else "Start tracking",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = if (active) "Stop" else "Start",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            ToolbarPillButton(
                onClick = onNextClick,
                containerColor = ComicColors.SurfaceHigh,
                contentColor = ComicColors.TextPrimary,
                modifier = Modifier.weight(1f)
            ) {
                Text("Next", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next chapter", modifier = Modifier.size(16.dp))
            }

            ToolbarIconSquare(
                onClick = onToggleAdBlock,
                containerColor = if (adBlockEnabled) ComicColors.EmeraldContainer else ComicColors.SurfaceHigh,
                borderColor = if (adBlockEnabled) ComicColors.Emerald.copy(alpha = 0.6f) else ComicColors.Border
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = if (adBlockEnabled) "AdBlock ON" else "AdBlock OFF",
                    tint = if (adBlockEnabled) ComicColors.Emerald else ComicColors.TextMuted,
                    modifier = Modifier.size(17.dp)
                )
            }

            ToolbarIconSquare(
                onClick = onLibraryClick,
                containerColor = ComicColors.SurfaceHigh,
                borderColor = ComicColors.Border
            ) {
                Icon(Icons.Rounded.GridView, contentDescription = "Back to Library", tint = ComicColors.TextPrimary, modifier = Modifier.size(17.dp))
            }

            ToolbarIconSquare(
                onClick = onCollapseClick,
                containerColor = ComicColors.SurfaceHigh,
                borderColor = ComicColors.Border
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Hide reader toolbar", tint = ComicColors.TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun ToolbarIconSquare(
    onClick: () -> Unit,
    containerColor: Color,
    borderColor: Color,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
internal fun ToolbarPillButton(
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.height(36.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) { content() }
    }
}
