package com.comicjunction.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.data.ManhwaStatus
import com.comicjunction.app.storage.PrivateCoverStorage
import com.comicjunction.app.ui.theme.ComicColors

/**
 * Simple "+ Add Manhwa" dialog asking ONLY for:
 * 1. Manhwa Name
 * 2. Target Reading URL (with one-tap Paste button)
 * 3. Starting Chapter (optional, defaults to 0)
 */
@Composable
fun AddManhwaDialog(
    onDismiss: () -> Unit,
    onAdd: (title: String, url: String, startingChapter: Int) -> Unit,
    onSearchWeb: ((title: String, startingChapter: Int, useDuckDuckGo: Boolean) -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    var title by remember { mutableStateOf("") }
    var targetUrl by remember { mutableStateOf("") }
    var chapterText by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    var showTitleOnlyError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ComicColors.SurfaceElevated,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "Add Manhwa",
                style = MaterialTheme.typography.titleLarge,
                color = ComicColors.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        if (showError) showError = false
                        if (showTitleOnlyError) showTitleOnlyError = false
                    },
                    label = { Text("Manhwa Name") },
                    placeholder = { Text("e.g. Solo Leveling") },
                    singleLine = true,
                    isError = (showError || showTitleOnlyError) && title.isBlank(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                if (onSearchWeb != null) {
                    OutlinedButton(
                        onClick = {
                            if (title.isBlank()) {
                                showTitleOnlyError = true
                            } else {
                                onSearchWeb(title.trim(), chapterText.toIntOrNull() ?: 0, true)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.Primary)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Search Sources", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    if (showTitleOnlyError) {
                        Text(
                            text = "Enter a name first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.Danger
                        )
                    }
                }

                OutlinedTextField(
                    value = targetUrl,
                    onValueChange = {
                        targetUrl = it
                        if (showError) showError = false
                    },
                    label = { Text("Reading URL", maxLines = 1, softWrap = false) },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    isError = showError && targetUrl.isBlank(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    trailingIcon = {
                        TextButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text?.trim()
                                if (!pasted.isNullOrEmpty()) {
                                    targetUrl = pasted
                                    if (showError) showError = false
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = "Paste URL",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Paste", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = chapterText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() }) {
                            chapterText = input
                        }
                    },
                    label = { Text("Start Ch. (Optional)", maxLines = 1, softWrap = false) },
                    placeholder = { Text("0") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                if (showError) {
                    Text(
                        text = "Please enter both a name and a reading URL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.Danger
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isBlank() || targetUrl.isBlank()) {
                        showError = true
                    } else {
                        val chapter = chapterText.toIntOrNull() ?: 0
                        onAdd(title, targetUrl, chapter)
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ComicColors.TextSecondary)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditManhwaDialog(
    manhwa: ManhwaEntity,
    onDismiss: () -> Unit,
    onSave: (title: String, url: String, chapter: Int, status: String) -> Unit,
    onDelete: () -> Unit,
    onSearchWeb: ((title: String, chapter: Int, status: String, useDuckDuckGo: Boolean) -> Unit)? = null,
    onFindCover: ((title: String) -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    var title by remember(manhwa.id) { mutableStateOf(manhwa.title) }
    var targetUrl by remember(manhwa.id) { mutableStateOf(manhwa.targetUrl) }
    var chapterText by remember(manhwa.id) { mutableStateOf(manhwa.currentChapter.toString()) }
    var status by remember(manhwa.id) { mutableStateOf(manhwa.status) }
    var confirmDelete by remember(manhwa.id) { mutableStateOf(false) }
    var showError by remember { mutableStateOf(false) }
    var showTitleOnlyError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ComicColors.SurfaceElevated,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "Edit Series",
                style = MaterialTheme.typography.titleLarge,
                color = ComicColors.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        if (showError) showError = false
                        if (showTitleOnlyError) showTitleOnlyError = false
                    },
                    label = { Text("Title") },
                    singleLine = true,
                    isError = (showError || showTitleOnlyError) && title.isBlank(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = chapterText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() }) {
                            chapterText = input
                        }
                    },
                    label = { Text("Current Chapter") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                if (onSearchWeb != null || onFindCover != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onSearchWeb != null) {
                            OutlinedButton(
                                onClick = {
                                    if (title.isBlank()) {
                                        showTitleOnlyError = true
                                    } else {
                                        onSearchWeb(title.trim(), chapterText.toIntOrNull() ?: 0, status, true)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp),
                                shape = RoundedCornerShape(11.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.Primary)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Search Sources", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (onFindCover != null) {
                            OutlinedButton(
                                onClick = {
                                    if (title.isBlank()) {
                                        showTitleOnlyError = true
                                    } else {
                                        onFindCover(title.trim())
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp),
                                shape = RoundedCornerShape(11.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, ComicColors.Emerald.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.Emerald)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ImageSearch,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Find Cover", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (showTitleOnlyError) {
                        Text(
                            text = "Enter a title first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.Danger
                        )
                    }
                }

                OutlinedTextField(
                    value = targetUrl,
                    onValueChange = {
                        targetUrl = it
                        if (showError) showError = false
                    },
                    label = { Text("Target Reading URL") },
                    singleLine = true,
                    isError = showError && targetUrl.isBlank(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    trailingIcon = {
                        TextButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text?.trim()
                                if (!pasted.isNullOrEmpty()) {
                                    targetUrl = pasted
                                    if (showError) showError = false
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = "Paste URL",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Paste", style = MaterialTheme.typography.labelMedium)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Status",
                        style = MaterialTheme.typography.labelLarge,
                        color = ComicColors.TextSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ManhwaStatus.all.forEach { option ->
                            val selected = status == option
                            FilterChip(
                                selected = selected,
                                onClick = { status = option },
                                label = { Text(option) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ComicColors.Primary.copy(alpha = 0.22f),
                                    selectedLabelColor = ComicColors.Primary
                                )
                            )
                        }
                    }
                }

                if (showError) {
                    Text(
                        text = "Title and URL cannot be empty.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.Danger
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                if (!confirmDelete) {
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.Danger),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            ComicColors.Danger.copy(alpha = 0.5f)
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete Series")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { confirmDelete = false },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Keep")
                        }
                        Button(
                            onClick = onDelete,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ComicColors.Danger,
                                contentColor = ComicColors.Background
                            )
                        ) {
                            Text("Confirm Delete", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isBlank() || targetUrl.isBlank()) {
                        showError = true
                    } else {
                        val chapter = chapterText.toIntOrNull() ?: 0
                        onSave(title, targetUrl, chapter, status)
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ComicColors.TextSecondary)
            }
        }
    )
}

@Composable
fun SetCoverDialog(
    manhwaTitle: String,
    imageSource: String,
    userAgent: String?,
    cookies: String?,
    refererUrl: String?,
    isSaving: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    val imageModel = remember(imageSource, userAgent, cookies, refererUrl) {
        if (imageSource.startsWith("data:", ignoreCase = true)) {
            runCatching { PrivateCoverStorage.decodeDataUri(imageSource) }.getOrNull()
        } else {
            ImageRequest.Builder(context)
                .data(imageSource)
                .apply {
                    if (!userAgent.isNullOrBlank()) addHeader("User-Agent", userAgent)
                    if (!cookies.isNullOrBlank()) addHeader("Cookie", cookies)
                    if (!refererUrl.isNullOrBlank()) addHeader("Referer", refererUrl)
                }
                .crossfade(true)
                .build()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = ComicColors.SurfaceElevated,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "Set Cover Image",
                style = MaterialTheme.typography.titleLarge,
                color = ComicColors.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ComicColors.Surface)
                        .border(1.dp, ComicColors.Border, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    SubcomposeAsyncImage(
                        model = imageModel,
                        contentDescription = "Cover preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                        loading = {
                            Box(
                                modifier = Modifier.matchParentSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = ComicColors.Primary,
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp
                                )
                            }
                        },
                        error = {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Preview unavailable.\nYou can still try saving.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ComicColors.TextMuted
                                )
                            }
                        }
                    )
                }

                Text(
                    text = "Set this image as cover for $manhwaTitle?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ComicColors.TextPrimary,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = ComicColors.OnPrimary,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...")
                } else {
                    Text("Set Cover")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving
            ) {
                Text("Cancel", color = ComicColors.TextSecondary)
            }
        }
    )
}
