package com.comicjunction.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.comicjunction.app.data.CList
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.data.ManhwaStatus
import com.comicjunction.app.ui.components.formatRelativeTimestamp
import com.comicjunction.app.ui.theme.ComicColors
import com.comicjunction.app.updates.SeriesUpdateRecord
import java.io.File
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun ManhwaCard(
    manhwa: ManhwaEntity,
    isTracking: Boolean,
    offlineCount: Int,
    isOfflineTab: Boolean,
    isUpdatesTab: Boolean,
    updateRecord: SeriesUpdateRecord?,
    onOfflineClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onAddToCListClick: () -> Unit,
    onReadClick: () -> Unit,
    onNotifyClick: () -> Unit,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val hasNewChapter = manhwa.status == ManhwaStatus.READING &&
        updateRecord?.hasNewChapter(manhwa.currentChapter) == true

    val coverRequest = remember(manhwa.coverImagePath) {
        manhwa.coverImagePath
            ?.takeIf { it.isNotBlank() }
            ?.let { path ->
                ImageRequest.Builder(context)
                    .data(File(path))
                    .memoryCacheKey(path)
                    .crossfade(160)
                    .build()
            }
    }

    val relativeTime = remember(manhwa.lastUpdated) {
        formatRelativeTimestamp(manhwa.lastUpdated)
    }

    val borderColor by animateColorAsState(
        targetValue = if (isTracking) ComicColors.Emerald.copy(alpha = 0.7f) else ComicColors.Border,
        animationSpec = tween(220),
        label = "card_border"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ComicColors.Surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = if (isOfflineTab && offlineCount > 0) onOfflineClick else onReadClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onEditClick()
                }
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(ComicColors.SurfaceElevated)
            ) {
                // Always-ready lightweight stylized placeholder behind AsyncImage
                StylizedCoverPlaceholder(title = manhwa.title)

                if (coverRequest != null) {
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = manhwa.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xCC090910))
                            )
                        )
                )

                BoxWithConstraints(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(6.dp)
                ) {
                    val isCompactCard = maxWidth < 172.dp
                    val buttonSize = if (isCompactCard) 24.dp else 28.dp
                    val iconSize = if (isCompactCard) 12.5.dp else 14.dp
                    val buttonGap = if (isCompactCard) 2.dp else 4.dp
                    val badgePadH = if (isCompactCard) 6.dp else 8.dp

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(end = 4.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(ComicColors.BadgeOverlay)
                                .border(
                                    0.5.dp,
                                    if (isTracking) ComicColors.Emerald.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f),
                                    RoundedCornerShape(9.dp)
                                )
                                .padding(horizontal = badgePadH, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isTracking) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(ComicColors.Emerald)
                                )
                            }
                            Text(
                                text = "Ch. ${manhwa.currentChapter}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isTracking) ComicColors.Emerald else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(buttonGap),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = onAddToCListClick,
                                shape = CircleShape,
                                color = ComicColors.BadgeOverlay,
                                modifier = Modifier.size(buttonSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                        contentDescription = "Add ${manhwa.title} to CList",
                                        tint = Color.White.copy(alpha = 0.9f),
                                        modifier = Modifier.size(iconSize)
                                    )
                                }
                            }
                            Surface(
                                onClick = onDownloadClick,
                                shape = CircleShape,
                                color = ComicColors.BadgeOverlay,
                                modifier = Modifier.size(buttonSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Download ${manhwa.title}",
                                        tint = Color.White.copy(alpha = 0.92f),
                                        modifier = Modifier.size(iconSize)
                                    )
                                }
                            }
                            Surface(
                                onClick = onEditClick,
                                shape = CircleShape,
                                color = ComicColors.BadgeOverlay,
                                modifier = Modifier.size(buttonSize)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit ${manhwa.title}",
                                        tint = Color.White.copy(alpha = 0.9f),
                                        modifier = Modifier.size(iconSize)
                                    )
                                }
                            }
                        }
                    }
                }

                if (manhwa.status != ManhwaStatus.READING) {
                    val (bg, fg) = when (manhwa.status) {
                        ManhwaStatus.COMPLETED -> ComicColors.SkyContainer to ComicColors.Sky
                        ManhwaStatus.ON_HOLD -> ComicColors.AmberContainer to ComicColors.Amber
                        else -> ComicColors.BadgeOverlay to ComicColors.TextSecondary
                    }
                    Text(
                        text = manhwa.status,
                        style = MaterialTheme.typography.labelSmall,
                        color = fg,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(bg.copy(alpha = 0.92f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                } else if (hasNewChapter && updateRecord?.latestChapter != null) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = ComicColors.SkyContainer.copy(alpha = 0.95f),
                        border = BorderStroke(0.6.dp, ComicColors.Sky.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    ) {
                        val delta = updateRecord.latestChapter - manhwa.currentChapter
                        Text(
                            text = if (delta > 0) "NEW +$delta" else "NEW",
                            style = MaterialTheme.typography.labelSmall,
                            color = ComicColors.Sky,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                if (offlineCount > 0) {
                    Surface(
                        onClick = onOfflineClick,
                        shape = RoundedCornerShape(8.dp),
                        color = ComicColors.EmeraldContainer.copy(alpha = 0.94f),
                        border = BorderStroke(0.6.dp, ComicColors.Emerald.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DownloadDone,
                                contentDescription = "Offline chapters",
                                tint = ComicColors.Emerald,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = offlineCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = ComicColors.Emerald,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = manhwa.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = ComicColors.TextPrimary,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val subtitleText = when {
                    isOfflineTab && offlineCount > 0 -> "$offlineCount ch. saved • $relativeTime"
                    hasNewChapter && updateRecord?.latestChapter != null -> {
                        val srcLabel = updateRecord.source?.label ?: "New"
                        val latestLabel = updateRecord.latestChapterRaw?.takeIf { it.isNotBlank() }
                            ?: updateRecord.latestChapter.toString()
                        if (isUpdatesTab) {
                            "Ch. ${manhwa.currentChapter} → $latestLabel • $srcLabel"
                        } else {
                            "New Ch. $latestLabel • $srcLabel"
                        }
                    }
                    else -> relativeTime
                }
                val subtitleColor = when {
                    isOfflineTab && offlineCount > 0 -> ComicColors.Emerald
                    hasNewChapter -> ComicColors.Sky
                    else -> ComicColors.TextMuted
                }
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isOfflineTab) {
                        Button(
                            onClick = onOfflineClick,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ComicColors.EmeraldContainer,
                                contentColor = ComicColors.Emerald
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DownloadDone,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Offline",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = onReadClick,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = ComicColors.TextPrimary
                            ),
                            border = BorderStroke(1.dp, ComicColors.Border)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Online",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    } else {
                        Button(
                            onClick = onReadClick,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ComicColors.Primary,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Read",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = onNotifyClick,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isTracking) ComicColors.EmeraldContainer else Color.Transparent,
                                contentColor = if (isTracking) ComicColors.Emerald else ComicColors.TextSecondary
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isTracking) ComicColors.Emerald.copy(alpha = 0.65f) else ComicColors.Border
                            )
                        ) {
                            Icon(
                                imageVector = if (isTracking) {
                                    Icons.Rounded.NotificationsActive
                                } else {
                                    Icons.Rounded.NotificationsNone
                                },
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Notify",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

