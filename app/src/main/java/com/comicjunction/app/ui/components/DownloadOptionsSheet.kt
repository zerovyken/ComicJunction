package com.comicjunction.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comicjunction.app.download.ChapterDownloadManager
import com.comicjunction.app.download.CompressionPreset
import com.comicjunction.app.ui.theme.ComicColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadOptionsSheet(
    title: String,
    currentChapter: Int,
    selectedCompression: CompressionPreset,
    hasCurrentOffline: Boolean,
    isDownloading: Boolean,
    onCompressionChange: (CompressionPreset) -> Unit,
    onDownloadCount: (Int) -> Unit,
    onDownloadRange: (fromChapter: Int, toChapter: Int) -> Unit,
    onOpenOfflineCurrent: () -> Unit,
    onDismiss: () -> Unit,
    skipExisting: Boolean = true,
    onSkipExistingChange: (Boolean) -> Unit = {},
    onOpenDownloadManager: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val defaultFrom = currentChapter.coerceAtLeast(1)
    var showCustomRange by remember { mutableStateOf(false) }
    var fromText by remember(currentChapter) { mutableStateOf(defaultFrom.toString()) }
    var toText by remember(currentChapter) { mutableStateOf((defaultFrom + 4).toString()) }

    val parsedFrom = fromText.trim().toIntOrNull()
    val parsedTo = toText.trim().toIntOrNull()
    val rangeError = when {
        fromText.isBlank() || toText.isBlank() -> "Enter both chapter numbers"
        parsedFrom == null || parsedTo == null -> "Use whole numbers only"
        parsedFrom < 1 -> "Start chapter must be 1 or higher"
        parsedTo < parsedFrom -> "End chapter must be ≥ $parsedFrom"
        (parsedTo - parsedFrom + 1) > ChapterDownloadManager.MAX_CHAIN_CHAPTERS ->
            "Max ${ChapterDownloadManager.MAX_CHAIN_CHAPTERS} chapters per batch"
        else -> null
    }
    val rangeCount = if (rangeError == null && parsedFrom != null && parsedTo != null) {
        parsedTo - parsedFrom + 1
    } else {
        0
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
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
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
                        text = "Save Offline",
                        style = MaterialTheme.typography.titleMedium,
                        color = ComicColors.TextPrimary
                    )
                    Text(
                        text = "$title • Ch. $currentChapter",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (hasCurrentOffline) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenOfflineCurrent()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ComicColors.Emerald.copy(alpha = 0.6f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OfflinePin,
                        contentDescription = null,
                        tint = ComicColors.Emerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Read Ch. $currentChapter Offline", color = ComicColors.Emerald)
                }
            }

            Text(
                text = "Quality",
                style = MaterialTheme.typography.labelLarge,
                color = ComicColors.TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompressionPreset.entries.forEach { preset ->
                    val selected = preset == selectedCompression
                    FilterChip(
                        selected = selected,
                        onClick = { onCompressionChange(preset) },
                        label = {
                            Text(
                                text = preset.label,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ComicColors.Surface,
                            labelColor = ComicColors.TextSecondary,
                            selectedContainerColor = ComicColors.Primary.copy(alpha = 0.2f),
                            selectedLabelColor = ComicColors.Primary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = ComicColors.Border,
                            selectedBorderColor = ComicColors.Primary.copy(alpha = 0.6f)
                        )
                    )
                }
            }
            Text(
                text = selectedCompression.summary,
                style = MaterialTheme.typography.bodySmall,
                color = ComicColors.TextMuted
            )

            DownloadOptionRow(
                label = "This Chapter (Ch. $currentChapter)",
                subtitle = "Full background scan so every page is saved",
                enabled = !isDownloading,
                highlight = true,
                onClick = {
                    onDismiss()
                    onDownloadCount(1)
                }
            )
            DownloadOptionRow(
                label = "Next 3 Chapters",
                subtitle = "Ch. $currentChapter – ${currentChapter + 2} in background",
                enabled = !isDownloading,
                onClick = {
                    onDismiss()
                    onDownloadCount(3)
                }
            )
            DownloadOptionRow(
                label = "Next 5 Chapters",
                subtitle = "Ch. $currentChapter – ${currentChapter + 4} in background",
                enabled = !isDownloading,
                onClick = {
                    onDismiss()
                    onDownloadCount(5)
                }
            )
            DownloadOptionRow(
                label = "Next 10 Chapters",
                subtitle = "Ch. $currentChapter – ${currentChapter + 9} in background",
                enabled = !isDownloading,
                onClick = {
                    onDismiss()
                    onDownloadCount(10)
                }
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (showCustomRange) ComicColors.Primary.copy(alpha = 0.1f) else ComicColors.Surface,
                border = BorderStroke(
                    1.dp,
                    if (showCustomRange) ComicColors.Primary.copy(alpha = 0.55f) else ComicColors.Border
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = !isDownloading) {
                                showCustomRange = !showCustomRange
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = when {
                                isDownloading -> ComicColors.TextMuted
                                showCustomRange -> ComicColors.Primary
                                else -> ComicColors.TextSecondary
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Custom Range",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (!isDownloading) ComicColors.TextPrimary else ComicColors.TextMuted
                            )
                            Text(
                                text = "Choose start & end chapter (up to ${ChapterDownloadManager.MAX_CHAIN_CHAPTERS})",
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                        if (showCustomRange) {
                            Button(
                                onClick = {
                                    val from = parsedFrom ?: return@Button
                                    val to = parsedTo ?: return@Button
                                    onDismiss()
                                    onDownloadRange(from, to)
                                },
                                enabled = !isDownloading && rangeError == null,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Download custom range",
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Go", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    if (showCustomRange) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = fromText,
                                    onValueChange = { raw ->
                                        fromText = raw.filter { it.isDigit() }.take(5)
                                    },
                                    label = { Text("From Ch.") },
                                    singleLine = true,
                                    enabled = !isDownloading,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = ComicColors.Primary,
                                        unfocusedBorderColor = ComicColors.Border,
                                        focusedTextColor = ComicColors.TextPrimary,
                                        unfocusedTextColor = ComicColors.TextPrimary,
                                        focusedLabelColor = ComicColors.Primary,
                                        unfocusedLabelColor = ComicColors.TextMuted,
                                        cursorColor = ComicColors.Primary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "–",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ComicColors.TextSecondary
                                )
                                OutlinedTextField(
                                    value = toText,
                                    onValueChange = { raw ->
                                        toText = raw.filter { it.isDigit() }.take(5)
                                    },
                                    label = { Text("To Ch.") },
                                    singleLine = true,
                                    enabled = !isDownloading,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = ComicColors.Primary,
                                        unfocusedBorderColor = ComicColors.Border,
                                        focusedTextColor = ComicColors.TextPrimary,
                                        unfocusedTextColor = ComicColors.TextPrimary,
                                        focusedLabelColor = ComicColors.Primary,
                                        unfocusedLabelColor = ComicColors.TextMuted,
                                        cursorColor = ComicColors.Primary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Text(
                                text = rangeError ?: "Downloads $rangeCount chapter${if (rangeCount == 1) "" else "s"} (Ch. $parsedFrom–$parsedTo)",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (rangeError != null) ComicColors.Danger else ComicColors.TextSecondary
                            )

                            Button(
                                onClick = {
                                    val from = parsedFrom ?: return@Button
                                    val to = parsedTo ?: return@Button
                                    onDismiss()
                                    onDownloadRange(from, to)
                                },
                                enabled = !isDownloading && rangeError == null,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (rangeCount > 0) {
                                        "Download Range (Ch. $parsedFrom–$parsedTo)"
                                    } else {
                                        "Download Range"
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ComicColors.Surface,
                border = BorderStroke(1.dp, ComicColors.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSkipExistingChange(!skipExisting) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Skip already saved chapters",
                            style = MaterialTheme.typography.titleSmall,
                            color = ComicColors.TextPrimary
                        )
                        Text(
                            text = "Saves bandwidth and avoids duplicates",
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.TextMuted
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = skipExisting,
                        onCheckedChange = onSkipExistingChange
                    )
                }
            }

            if (onOpenDownloadManager != null) {
                androidx.compose.material3.TextButton(
                    onClick = {
                        onDismiss()
                        onOpenDownloadManager()
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = "Open Download Manager",
                        color = ComicColors.Sky,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadOptionRow(
    label: String,
    subtitle: String,
    enabled: Boolean,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (highlight) ComicColors.Primary.copy(alpha = 0.14f) else ComicColors.Surface,
        border = BorderStroke(
            1.dp,
            if (highlight) ComicColors.Primary.copy(alpha = 0.55f) else ComicColors.Border
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                tint = when {
                    !enabled -> ComicColors.TextMuted
                    highlight -> ComicColors.Primary
                    else -> ComicColors.TextSecondary
                },
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) ComicColors.TextPrimary else ComicColors.TextMuted
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextMuted
                )
            }
        }
    }
}
