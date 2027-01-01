package com.comicjunction.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comicjunction.app.download.DownloadQueueStatus
import com.comicjunction.app.download.DownloadTask
import com.comicjunction.app.download.DownloadTaskState
import com.comicjunction.app.ui.theme.ComicColors

private enum class DownloadManagerTab(val label: String) {
    ACTIVE("Active"),
    FAILED("Failed"),
    SAVED("Saved")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadManagerSheet(
    isPrivate: Boolean,
    tasks: List<DownloadTask>,
    status: DownloadQueueStatus,
    onTogglePause: () -> Unit,
    onCancelActive: () -> Unit,
    onRetryTask: (String) -> Unit,
    onRemoveTask: (String) -> Unit,
    onClearCompleted: () -> Unit,
    onOpenSeries: (manhwaId: Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activeTasks = remember(tasks) {
        tasks.filter {
            it.state == DownloadTaskState.DOWNLOADING ||
                it.state == DownloadTaskState.PREPARING ||
                it.state == DownloadTaskState.QUEUED ||
                it.state == DownloadTaskState.PAUSED
        }
    }
    val failedTasks = remember(tasks) {
        tasks.filter { it.state.isRetryable }
    }
    val savedTasks = remember(tasks) {
        tasks.filter { it.state == DownloadTaskState.COMPLETED }
    }

    var selectedTab by remember {
        mutableStateOf(
            when {
                activeTasks.isNotEmpty() -> DownloadManagerTab.ACTIVE
                failedTasks.isNotEmpty() -> DownloadManagerTab.FAILED
                savedTasks.isNotEmpty() -> DownloadManagerTab.SAVED
                else -> DownloadManagerTab.ACTIVE
            }
        )
    }

    // Auto-switch away from empty Active tab when downloads finish or fail while the sheet is open
    androidx.compose.runtime.LaunchedEffect(activeTasks.size, failedTasks.size, savedTasks.size) {
        if (selectedTab == DownloadManagerTab.ACTIVE && activeTasks.isEmpty()) {
            when {
                failedTasks.isNotEmpty() -> selectedTab = DownloadManagerTab.FAILED
                savedTasks.isNotEmpty() -> selectedTab = DownloadManagerTab.SAVED
            }
        }
    }

    val shownTasks = when (selectedTab) {
        DownloadManagerTab.ACTIVE -> activeTasks
        DownloadManagerTab.FAILED -> failedTasks
        DownloadManagerTab.SAVED -> savedTasks
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ComicColors.SurfaceElevated,
        contentColor = ComicColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ComicColors.Primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = ComicColors.Primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isPrivate) "Private Downloads" else "Download Manager",
                        style = MaterialTheme.typography.titleMedium,
                        color = ComicColors.TextPrimary
                    )
                    Text(
                        text = if (isPrivate) {
                            "RAM-only queue • cleared on lock"
                        } else {
                            "${activeTasks.size} active • ${failedTasks.size} failed • ${savedTasks.size} saved"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary
                    )
                }
                if (status.isRunning && status.isPrivate == isPrivate) {
                    IconButton(onClick = onTogglePause) {
                        Icon(
                            imageVector = if (status.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (status.isPaused) "Resume" else "Pause",
                            tint = ComicColors.Primary
                        )
                    }
                    IconButton(onClick = onCancelActive) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cancel active download",
                            tint = ComicColors.Danger
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DownloadManagerTab.entries.forEach { tab ->
                        val count = when (tab) {
                            DownloadManagerTab.ACTIVE -> activeTasks.size
                            DownloadManagerTab.FAILED -> failedTasks.size
                            DownloadManagerTab.SAVED -> savedTasks.size
                        }
                        val selected = selectedTab == tab
                        FilterChip(
                            selected = selected,
                            onClick = { selectedTab = tab },
                            label = {
                                Text(
                                    text = "${tab.label} ($count)",
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ComicColors.Surface,
                                labelColor = ComicColors.TextSecondary,
                                selectedContainerColor = if (tab == DownloadManagerTab.FAILED) {
                                    ComicColors.DangerContainer
                                } else {
                                    ComicColors.Primary.copy(alpha = 0.2f)
                                },
                                selectedLabelColor = if (tab == DownloadManagerTab.FAILED) {
                                    ComicColors.Danger
                                } else {
                                    ComicColors.Primary
                                }
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ComicColors.Border,
                                selectedBorderColor = if (tab == DownloadManagerTab.FAILED) {
                                    ComicColors.Danger.copy(alpha = 0.55f)
                                } else {
                                    ComicColors.Primary.copy(alpha = 0.55f)
                                }
                            )
                        )
                    }
                }
                if (selectedTab == DownloadManagerTab.SAVED && savedTasks.isNotEmpty()) {
                    TextButton(onClick = onClearCompleted) {
                        Text(
                            "Clear",
                            color = ComicColors.TextSecondary,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else if (selectedTab == DownloadManagerTab.FAILED && failedTasks.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            failedTasks.forEach { onRemoveTask(it.id) }
                        }
                    ) {
                        Text(
                            "Clear Failed",
                            color = ComicColors.Danger,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            HorizontalDivider(color = ComicColors.Border.copy(alpha = 0.65f))

            if (shownTasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when (selectedTab) {
                            DownloadManagerTab.ACTIVE -> "No active or queued downloads"
                            DownloadManagerTab.FAILED -> "No failed chapters"
                            DownloadManagerTab.SAVED -> "No recently saved chapters"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = ComicColors.TextMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(shownTasks, key = { it.id }) { task ->
                        DownloadTaskRow(
                            task = task,
                            onRetry = { onRetryTask(task.id) },
                            onOpenSeries = {
                                onDismiss()
                                onOpenSeries(task.manhwaId)
                            },
                            onRemove = { onRemoveTask(task.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTaskRow(
    task: DownloadTask,
    onRetry: () -> Unit,
    onOpenSeries: () -> Unit,
    onRemove: () -> Unit
) {
    val accent: Color = when (task.state) {
        DownloadTaskState.COMPLETED -> ComicColors.Emerald
        DownloadTaskState.FAILED -> ComicColors.Danger
        DownloadTaskState.NEEDS_CHECK -> ComicColors.Amber
        DownloadTaskState.PAUSED -> ComicColors.TextSecondary
        DownloadTaskState.QUEUED -> ComicColors.Sky
        DownloadTaskState.PREPARING, DownloadTaskState.DOWNLOADING -> ComicColors.Primary
    }
    val stateIcon = when (task.state) {
        DownloadTaskState.COMPLETED -> Icons.Rounded.CheckCircle
        DownloadTaskState.FAILED -> Icons.Rounded.ErrorOutline
        DownloadTaskState.NEEDS_CHECK -> Icons.Rounded.VerifiedUser
        DownloadTaskState.PAUSED -> Icons.Rounded.Pause
        DownloadTaskState.QUEUED -> Icons.Rounded.Schedule
        DownloadTaskState.PREPARING, DownloadTaskState.DOWNLOADING -> Icons.Rounded.Download
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ComicColors.Surface,
        border = BorderStroke(1.dp, ComicColors.Border.copy(alpha = 0.85f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = stateIcon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${task.title} • Ch. ${task.chapter}",
                        style = MaterialTheme.typography.titleSmall,
                        color = ComicColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildString {
                        append(task.state.label)
                        if (task.pagesTotal > 0) append(" • ${task.pagesDone}/${task.pagesTotal}")
                        if (task.bytesSaved > 0L) append(" • ${formatBytes(task.bytesSaved)}")
                        if (!task.errorMessage.isNullOrBlank()) append(" • ${task.errorMessage}")
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (task.state == DownloadTaskState.FAILED) ComicColors.Danger else ComicColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (task.state.isRetryable || task.state == DownloadTaskState.PAUSED) {
                    IconButton(onClick = onRetry, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (task.state == DownloadTaskState.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Refresh,
                            contentDescription = if (task.state == DownloadTaskState.PAUSED) "Resume" else "Retry",
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (task.state == DownloadTaskState.NEEDS_CHECK) {
                    TextButton(onClick = onOpenSeries) {
                        Text("Open", color = ComicColors.Amber, style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (!task.state.isActive) {
                    IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Remove",
                            tint = ComicColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (task.state.isActive || (task.state == DownloadTaskState.PAUSED && task.pagesTotal > 0)) {
                LinearProgressIndicator(
                    progress = { task.progressFraction },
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
