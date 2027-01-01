package com.comicjunction.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comicjunction.app.data.CList
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.ui.theme.ComicColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CListsSheet(
    lists: List<CList>,
    activeListId: String?,
    allItems: List<ManhwaEntity>,
    onSelectList: (String?) -> Unit,
    onCreateList: (name: String, tags: List<String>) -> Unit,
    onUpdateList: (id: String, name: String, tags: List<String>) -> Unit,
    onDeleteList: (id: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editingList by remember { mutableStateOf<CList?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var activeTagFilter by remember { mutableStateOf<String?>(null) }

    val allTags = remember(lists) {
        lists.flatMap { it.tags }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
    }
    val visibleLists = remember(lists, activeTagFilter) {
        val t = activeTagFilter
        if (t == null) lists else lists.filter { l -> l.tags.any { it.equals(t, ignoreCase = true) } }
    }
    val existingIds = remember(allItems) { allItems.map { it.id }.toSet() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ComicColors.SurfaceElevated,
        contentColor = ComicColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = null,
                        tint = ComicColors.Primary
                    )
                    Text(
                        text = "CLists",
                        style = MaterialTheme.typography.titleLarge,
                        color = ComicColors.TextPrimary
                    )
                }
                Button(
                    onClick = { showCreateDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New")
                }
            }

            if (allTags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = activeTagFilter == null,
                        onClick = { activeTagFilter = null },
                        label = { Text("All tags") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ComicColors.Surface,
                            selectedContainerColor = ComicColors.Primary.copy(alpha = 0.2f),
                            selectedLabelColor = ComicColors.Primary
                        )
                    )
                    allTags.forEach { tag ->
                        val sel = activeTagFilter.equals(tag, ignoreCase = true)
                        FilterChip(
                            selected = sel,
                            onClick = { activeTagFilter = if (sel) null else tag },
                            label = { Text("#$tag") },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ComicColors.Surface,
                                selectedContainerColor = ComicColors.SkyContainer,
                                selectedLabelColor = ComicColors.Sky
                            )
                        )
                    }
                }
            }

            if (activeListId != null) {
                OutlinedButton(
                    onClick = {
                        onSelectList(null)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ComicColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Show entire library", color = ComicColors.TextPrimary)
                }
            }

            if (visibleLists.isEmpty()) {
                Text(
                    text = if (lists.isEmpty()) {
                        "Create a CList (like a playlist with tags) to group your series."
                    } else {
                        "No CLists match #$activeTagFilter."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = ComicColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    visibleLists.forEach { list ->
                        val isSelected = list.id == activeListId
                        val memberCount = list.manhwaIds.count { it in existingIds }
                        Surface(
                            onClick = {
                                onSelectList(if (isSelected) null else list.id)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) ComicColors.Primary.copy(alpha = 0.16f) else ComicColors.Surface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) ComicColors.Primary.copy(alpha = 0.6f) else ComicColors.Border
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = list.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = ComicColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "($memberCount)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ComicColors.TextMuted
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = ComicColors.Primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    if (list.tags.isNotEmpty()) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            list.tags.forEach { tag ->
                                                Text(
                                                    text = "#$tag",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ComicColors.Sky,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(ComicColors.SkyContainer)
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Row {
                                    IconButton(onClick = { editingList = list }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Edit ${list.name}",
                                            tint = ComicColors.TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { onDeleteList(list.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete ${list.name}",
                                            tint = ComicColors.Danger,
                                            modifier = Modifier.size(18.dp)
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

    if (showCreateDialog) {
        CListEditDialog(
            initialName = "",
            initialTags = emptyList(),
            dialogTitle = "New CList",
            onConfirm = { name, tags ->
                onCreateList(name, tags)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    editingList?.let { target ->
        CListEditDialog(
            initialName = target.name,
            initialTags = target.tags,
            dialogTitle = "Edit CList",
            onConfirm = { name, tags ->
                onUpdateList(target.id, name, tags)
                editingList = null
            },
            onDismiss = { editingList = null }
        )
    }
}

@Composable
fun CListEditDialog(
    initialName: String,
    initialTags: List<String>,
    dialogTitle: String,
    onConfirm: (name: String, tags: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var tagsRaw by remember(initialTags) { mutableStateOf(initialTags.joinToString(", ")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ComicColors.SurfaceElevated,
        title = { Text(dialogTitle, color = ComicColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("List name") },
                    placeholder = { Text("e.g. Weekend Binge") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ComicColors.Primary,
                        unfocusedBorderColor = ComicColors.Border,
                        focusedContainerColor = ComicColors.Surface,
                        unfocusedContainerColor = ComicColors.Surface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tagsRaw,
                    onValueChange = { tagsRaw = it },
                    label = { Text("Tags (comma-separated)") },
                    placeholder = { Text("action, peak, short") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ComicColors.Primary,
                        unfocusedBorderColor = ComicColors.Border,
                        focusedContainerColor = ComicColors.Surface,
                        unfocusedContainerColor = ComicColors.Surface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ComicColors.TextSecondary)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tags = tagsRaw.split(",")
                        .map { it.trim().removePrefix("#").trim() }
                        .filter { it.isNotEmpty() }
                    onConfirm(name.trim(), tags)
                },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
            ) {
                Text("Save")
            }
        }
    )
}

@Composable
fun AssignCListDialog(
    manhwa: ManhwaEntity,
    lists: List<CList>,
    onSave: (Set<String>) -> Unit,
    onCreateAndAssign: (name: String, tags: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember(manhwa.id, lists) {
        mutableStateOf(lists.filter { manhwa.id in it.manhwaIds }.map { it.id }.toSet())
    }
    var showQuickCreate by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ComicColors.SurfaceElevated,
        title = {
            Column {
                Text("Add to CList", style = MaterialTheme.typography.titleMedium, color = ComicColors.TextPrimary)
                Text(
                    text = manhwa.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (lists.isEmpty()) {
                    Text(
                        text = "No CLists yet. Create one below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ComicColors.TextSecondary
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        lists.forEach { list ->
                            val checked = list.id in selected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        selected = if (checked) selected - list.id else selected + list.id
                                    }
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selected = if (isChecked) selected + list.id else selected - list.id
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = ComicColors.Primary)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = list.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ComicColors.TextPrimary
                                    )
                                    if (list.tags.isNotEmpty()) {
                                        Text(
                                            text = list.tags.joinToString(" ") { "#$it" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ComicColors.Sky,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = ComicColors.Border)
                TextButton(onClick = { showQuickCreate = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = ComicColors.Primary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New CList", color = ComicColors.Primary)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ComicColors.TextSecondary)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selected) },
                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
            ) {
                Text("Done")
            }
        }
    )

    if (showQuickCreate) {
        CListEditDialog(
            initialName = "",
            initialTags = emptyList(),
            dialogTitle = "New CList",
            onConfirm = { name, tags ->
                onCreateAndAssign(name, tags)
                showQuickCreate = false
            },
            onDismiss = { showQuickCreate = false }
        )
    }
}
