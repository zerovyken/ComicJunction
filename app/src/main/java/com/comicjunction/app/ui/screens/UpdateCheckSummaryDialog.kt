package com.comicjunction.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comicjunction.app.ui.theme.ComicColors
import com.comicjunction.app.updates.UpdateCheckSummary
import com.comicjunction.app.updates.UpdateLookupStatus

@Composable
fun UpdateCheckSummaryDialog(
    summary: UpdateCheckSummary,
    onViewUpdates: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ComicColors.SurfaceElevated,
        titleContentColor = ComicColors.TextPrimary,
        textContentColor = ComicColors.TextSecondary,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = null,
                    tint = if (summary.updatedCount > 0) ComicColors.Sky else ComicColors.Emerald,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Chapter Updates",
                    style = MaterialTheme.typography.titleMedium,
                    color = ComicColors.TextPrimary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = buildString {
                        append("${summary.updatedCount} new")
                        append(" • ${summary.upToDateCount} up to date")
                        if (summary.notFoundCount > 0) append(" • ${summary.notFoundCount} not found")
                        if (summary.errorCount > 0) append(" • ${summary.errorCount} failed")
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (summary.updatedCount > 0) ComicColors.Sky else ComicColors.TextPrimary
                )

                val banner = summary.bannerMessage
                if (!banner.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ComicColors.AmberContainer,
                        border = BorderStroke(1.dp, ComicColors.Amber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = banner,
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.Amber,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                if (summary.rows.isNotEmpty()) {
                    HorizontalDivider(color = ComicColors.Border)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        summary.rows.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = row.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ComicColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = when (row.status) {
                                        UpdateLookupStatus.HAS_UPDATE -> {
                                            val latest = row.latestChapterRaw?.takeIf { it.isNotBlank() }
                                                ?: row.latestChapter?.toString().orEmpty()
                                            "Ch. ${row.currentChapter} → $latest • ${row.source?.label ?: "New"}"
                                        }
                                        UpdateLookupStatus.UP_TO_DATE -> {
                                            val latest = row.latestChapterRaw?.takeIf { it.isNotBlank() }
                                                ?: row.latestChapter?.toString().orEmpty()
                                            "Up to date (Ch. $latest) • ${row.source?.label ?: ""}"
                                        }
                                        UpdateLookupStatus.NOT_FOUND -> "Not found on MangaDex or MangaUpdates"
                                        UpdateLookupStatus.ERROR -> row.note ?: "Check failed"
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = when (row.status) {
                                            UpdateLookupStatus.HAS_UPDATE -> ComicColors.Sky
                                            UpdateLookupStatus.UP_TO_DATE -> ComicColors.Emerald
                                            UpdateLookupStatus.ERROR -> ComicColors.Amber
                                            UpdateLookupStatus.NOT_FOUND -> ComicColors.TextMuted
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (row.status == UpdateLookupStatus.HAS_UPDATE && row.latestChapter != null) {
                                    val delta = row.latestChapter - row.currentChapter
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ComicColors.SkyContainer,
                                        border = BorderStroke(0.6.dp, ComicColors.Sky.copy(alpha = 0.6f))
                                    ) {
                                        Text(
                                            text = if (delta > 0) "+$delta" else "NEW",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ComicColors.Sky,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (summary.updatedCount > 0) {
                TextButton(onClick = onDismiss) {
                    Text("Close", color = ComicColors.TextSecondary)
                }
            }
        },
        confirmButton = {
            if (summary.updatedCount > 0) {
                Button(
                    onClick = onViewUpdates,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ComicColors.SkyContainer,
                        contentColor = ComicColors.Sky
                    ),
                    border = BorderStroke(1.dp, ComicColors.Sky.copy(alpha = 0.55f))
                ) {
                    Text("View Updates")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Close", color = ComicColors.Primary)
                }
            }
        }
    )
}
