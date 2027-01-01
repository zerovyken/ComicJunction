package com.comicjunction.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comicjunction.app.download.ChapterExporter
import com.comicjunction.app.download.OfflineChapterInfo
import com.comicjunction.app.ui.theme.ComicColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineChaptersSheet(
    title: String,
    chapters: List<OfflineChapterInfo>,
    isPrivate: Boolean = false,
    isExporting: Boolean = false,
    exportProgressText: String? = null,
    onExportPdf: ((chapters: List<Int>) -> Unit)? = null,
    exportQuality: com.comicjunction.app.data.ExportQuality = com.comicjunction.app.data.ExportQuality.BALANCED,
    onExportQualityChange: (com.comicjunction.app.data.ExportQuality) -> Unit = {},
    onReadChapter: (Int) -> Unit,
    onDeleteChapter: (Int) -> Unit,
    onDeleteAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val totalBytes = chapters.sumOf { it.totalBytes }
    var pendingExportChapters by remember(chapters) { mutableStateOf<List<Int>?>(null) }
    val canExport = !isPrivate && onExportPdf != null && chapters.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = { if (!isExporting) onDismiss() },
        sheetState = sheetState,
        containerColor = ComicColors.SurfaceElevated,
        contentColor = ComicColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.DownloadDone,
                    contentDescription = null,
                    tint = ComicColors.Emerald,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Offline Chapters",
                        style = MaterialTheme.typography.titleMedium,
                        color = ComicColors.TextPrimary
                    )
                    Text(
                        text = "$title • ${chapters.size} saved • ${formatBytes(totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (chapters.isNotEmpty()) {
                    TextButton(onClick = onDeleteAll, enabled = !isExporting) {
                        Text("Clear All", color = ComicColors.Danger)
                    }
                }
            }

            if (isExporting && !exportProgressText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ComicColors.Primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = exportProgressText,
                            style = MaterialTheme.typography.labelMedium,
                            color = ComicColors.TextPrimary
                        )
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = ComicColors.Primary,
                            trackColor = ComicColors.SurfaceHigh
                        )
                    }
                }
            } else if (isPrivate && chapters.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = ComicColors.Surface,
                    border = BorderStroke(1.dp, ComicColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = ComicColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "PDF export is disabled in Private Hub to keep chapters encrypted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.TextMuted
                        )
                    }
                }
            } else if (canExport) {
                val chosen = pendingExportChapters
                if (chosen != null) {
                    val label = if (chosen.size == 1) {
                        "Export Ch. ${chosen.first()} as PDF"
                    } else {
                        "Export ${chosen.size} chapters (${ChapterExporter.formatChaptersLabel(chosen)}) as PDF"
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ComicColors.Primary.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ComicColors.TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { pendingExportChapters = null },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Cancel export",
                                        tint = ComicColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                com.comicjunction.app.data.ExportQuality.entries.forEach { q ->
                                    val selected = q == exportQuality
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onExportQualityChange(q) },
                                        label = { Text(q.label, style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = ComicColors.Surface,
                                            selectedContainerColor = ComicColors.Primary.copy(alpha = 0.24f),
                                            selectedLabelColor = ComicColors.Primary
                                        ),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    pendingExportChapters = null
                                    onExportPdf?.invoke(chosen)
                                },
                                enabled = !isExporting,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export Series")
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = { pendingExportChapters = chapters.map { it.chapter } },
                        enabled = !isExporting,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureAsPdf,
                            contentDescription = null,
                            tint = ComicColors.Primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (chapters.size == 1) {
                                "Export Ch. ${chapters.first().chapter}"
                            } else {
                                "Export All ${chapters.size} Chapters"
                            },
                            color = ComicColors.Primary
                        )
                    }
                }
            }

            if (chapters.isEmpty()) {
                Text(
                    text = "No saved chapters yet. Open the reader and tap Save to download.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ComicColors.TextMuted,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(chapters, key = { it.chapter }) { info ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ComicColors.Surface,
                            border = BorderStroke(1.dp, ComicColors.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !isExporting) {
                                    onDismiss()
                                    onReadChapter(info.chapter)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Chapter ${info.chapter}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ComicColors.TextPrimary
                                    )
                                    Text(
                                        text = "${info.pageCount} pages • ${formatBytes(info.totalBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ComicColors.TextMuted
                                    )
                                }
                                if (canExport) {
                                    IconButton(
                                        onClick = { pendingExportChapters = listOf(info.chapter) },
                                        enabled = !isExporting
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.IosShare,
                                            contentDescription = "Export chapter ${info.chapter}",
                                            tint = ComicColors.Primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteChapter(info.chapter) },
                                    enabled = !isExporting
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete chapter ${info.chapter}",
                                        tint = ComicColors.TextSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
