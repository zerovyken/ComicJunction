package com.comicjunction.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
import com.comicjunction.app.data.ManhwaStatus
import com.comicjunction.app.ui.components.formatRelativeTimestamp
import com.comicjunction.app.ui.theme.ComicColors
import com.comicjunction.app.vault.PrivateManhwaItem
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun PrivateManhwaCard(
    item: PrivateManhwaItem,
    isTracking: Boolean,
    notificationsDisabled: Boolean,
    offlineCount: Int,
    onOfflineClick: () -> Unit,
    onLoadCoverBytes: suspend (String?) -> ByteArray?,
    onReadClick: () -> Unit,
    onNotifyClick: () -> Unit,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var decryptedBytes by remember(item.coverFileName) { mutableStateOf<ByteArray?>(null) }

    LaunchedEffect(item.coverFileName) {
        decryptedBytes = if (item.coverFileName != null) {
            onLoadCoverBytes(item.coverFileName)
        } else {
            null
        }
    }

    val coverRequest = remember(item.coverFileName, decryptedBytes) {
        decryptedBytes?.let { bytes ->
            ImageRequest.Builder(context)
                .data(bytes)
                .memoryCacheKey("pv_${item.coverFileName}")
                .crossfade(160)
                .build()
        }
    }

    val relativeTime = remember(item.lastUpdated) {
        formatRelativeTimestamp(item.lastUpdated)
    }

    val borderColor by animateColorAsState(
        targetValue = if (isTracking) ComicColors.Emerald.copy(alpha = 0.7f) else ComicColors.Border,
        animationSpec = tween(220),
        label = "private_card_border"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ComicColors.Surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onReadClick,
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
                PrivateCoverPlaceholder(title = item.title)

                if (coverRequest != null) {
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xAA0A0A12))
                            )
                        )
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(ComicColors.BadgeOverlay)
                        .border(
                            0.5.dp,
                            if (isTracking) ComicColors.Emerald.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f),
                            RoundedCornerShape(9.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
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
                        text = "Ch. ${item.currentChapter}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isTracking) ComicColors.Emerald else Color.White
                    )
                }

                Surface(
                    onClick = onEditClick,
                    shape = CircleShape,
                    color = ComicColors.BadgeOverlay,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit",
                            tint = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                if (item.status != ManhwaStatus.READING) {
                    val (bg, fg) = when (item.status) {
                        ManhwaStatus.COMPLETED -> ComicColors.SkyContainer to ComicColors.Sky
                        ManhwaStatus.ON_HOLD -> ComicColors.AmberContainer to ComicColors.Amber
                        else -> ComicColors.BadgeOverlay to ComicColors.TextSecondary
                    }
                    Text(
                        text = item.status,
                        style = MaterialTheme.typography.labelSmall,
                        color = fg,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(bg.copy(alpha = 0.92f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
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
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = ComicColors.TextPrimary,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = relativeTime,
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextMuted,
                    maxLines = 1
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = onReadClick,
                        modifier = Modifier
                            .weight(if (notificationsDisabled) 1f else 1f)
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
                        Text("Read", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }

                    if (!notificationsDisabled) {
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
                            Text("Notify", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PrivateCoverPlaceholder(title: String) {
    val gradients = remember {
        listOf(
            listOf(Color(0xFF282047), Color(0xFF141126)),
            listOf(Color(0xFF1B3045), Color(0xFF0E1A26)),
            listOf(Color(0xFF3E1C36), Color(0xFF1B0E18)),
            listOf(Color(0xFF1C3532), Color(0xFF0E1D1B))
        )
    }
    val palette = gradients[abs(title.hashCode()) % gradients.size]
    val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(palette, Offset.Zero, Offset(400f, 600f))),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White.copy(alpha = 0.9f)
            )
        }
    }
}
