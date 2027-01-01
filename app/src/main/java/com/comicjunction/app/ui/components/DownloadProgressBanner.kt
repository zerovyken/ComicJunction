package com.comicjunction.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comicjunction.app.download.DownloadQueueStatus
import com.comicjunction.app.ui.theme.ComicColors

@Composable
fun DownloadProgressBanner(
    status: DownloadQueueStatus,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onTogglePause: (() -> Unit)? = null,
    onOpenManager: (() -> Unit)? = null
) {
    if (!status.isRunning && status.message.isNullOrBlank()) return

    val accent = when {
        status.isError -> ComicColors.Danger
        status.isPaused -> ComicColors.Amber
        status.isRunning -> ComicColors.Primary
        else -> ComicColors.Emerald
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ComicColors.ToolbarOverlay,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onOpenManager != null) Modifier.clickable(onClick = onOpenManager) else Modifier
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = when {
                        status.isError -> Icons.Rounded.ErrorOutline
                        status.isPaused -> Icons.Rounded.Pause
                        status.isRunning -> Icons.Rounded.Download
                        else -> Icons.Rounded.CheckCircle
                    },
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = status.title.ifBlank { "Offline Download" },
                            style = MaterialTheme.typography.labelLarge,
                            color = ComicColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (status.isRunning && status.queuedCount > 0) {
                            Text(
                                text = "+${status.queuedCount} queued",
                                style = MaterialTheme.typography.labelSmall,
                                color = ComicColors.Sky,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Text(
                        text = status.message.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status.isError) ComicColors.Danger else ComicColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (status.isRunning) {
                    if (onTogglePause != null) {
                        IconButton(onClick = onTogglePause, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = if (status.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = if (status.isPaused) "Resume download" else "Pause download",
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    TextButton(onClick = onCancel) {
                        Text(
                            "Cancel",
                            color = ComicColors.Danger,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            tint = ComicColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            if (status.isRunning) {
                LinearProgressIndicator(
                    progress = { status.fraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = accent,
                    trackColor = ComicColors.SurfaceHigh
                )
            }
        }
    }
}
