package com.comicjunction.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.data.LibrarySort
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.download.DownloadQueueStatus
import com.comicjunction.app.ui.LibraryFilter
import com.comicjunction.app.ui.components.DownloadProgressBanner
import com.comicjunction.app.ui.components.collapseWithTopBar
import com.comicjunction.app.ui.theme.ComicColors
import com.comicjunction.app.updates.SeriesUpdateRecord
import com.comicjunction.app.updates.UpdateCheckState
import com.comicjunction.app.vault.TriggerAction
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    items: List<ManhwaEntity>,
    totalCount: Int,
    searchQuery: String,
    isSearchVisible: Boolean,
    selectedFilter: LibraryFilter,
    activeTrackedId: Long?,
    snackbarHostState: SnackbarHostState,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onDiscoverClick: () -> Unit = {},
    onSettingsClick: () -> Unit,
    onFilterSelected: (LibraryFilter) -> Unit,
    onTriggerAction: (TriggerAction) -> Unit = {},
    onAddClick: () -> Unit,
    onReadClick: (ManhwaEntity) -> Unit,
    onNotifyClick: (ManhwaEntity) -> Unit,
    onEditClick: (ManhwaEntity) -> Unit,
    onDownloadClick: (ManhwaEntity) -> Unit = {},
    offlineCounts: Map<Long, Int> = emptyMap(),
    onOfflineClick: (ManhwaEntity) -> Unit = {},
    downloadStatus: DownloadQueueStatus = DownloadQueueStatus(),
    onCancelDownload: () -> Unit = {},
    onDismissDownloadStatus: () -> Unit = {},
    onTogglePauseDownload: () -> Unit = {},
    activeDownloadCount: Int = 0,
    failedDownloadCount: Int = 0,
    onOpenDownloadManager: () -> Unit = {},
    updateRecords: Map<Long, SeriesUpdateRecord> = emptyMap(),
    updatesCount: Int = 0,
    updateCheckState: UpdateCheckState = UpdateCheckState(),
    onCheckUpdates: () -> Unit = {},
    onCancelUpdateCheck: () -> Unit = {},
    librarySort: LibrarySort = LibrarySort.LAST_UPDATED,
    onSortSelected: (LibrarySort) -> Unit = {},
    activeCListName: String? = null,
    onOpenCLists: () -> Unit = {},
    onAddToCList: (ManhwaEntity) -> Unit = {},
    isAwaitingPrivateExportUnlock: Boolean = false,
    onExportMainOnly: () -> Unit = {},
    onCancelPrivateExport: () -> Unit = {}
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    BackHandler(enabled = isAwaitingPrivateExportUnlock) {
        onCancelPrivateExport()
    }

    LaunchedEffect(items.isEmpty(), isSearchVisible, isAwaitingPrivateExportUnlock) {
        if (items.isEmpty() || isSearchVisible || isAwaitingPrivateExportUnlock) {
            scrollBehavior.state.heightOffset = 0f
            scrollBehavior.state.contentOffset = 0f
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = ComicColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ComicColors.Background)
            ) {
                TopAppBar(
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = ComicColors.Background,
                        scrolledContainerColor = ComicColors.Background,
                        titleContentColor = ComicColors.TextPrimary
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.combinedClickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = { onTriggerAction(TriggerAction.LOGO_TAP) },
                                onLongClick = { onTriggerAction(TriggerAction.LOGO_LONG_PRESS) }
                            )
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(ComicColors.Primary, Color(0xFFB39DFF))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoStories,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Text(
                                text = "CJ",
                                style = MaterialTheme.typography.titleLarge,
                                color = ComicColors.TextPrimary
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                if (updateCheckState.isChecking) onCancelUpdateCheck()
                                else onCheckUpdates()
                            }
                        ) {
                            if (updateCheckState.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = ComicColors.Sky
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Sync,
                                        contentDescription = "Check chapter updates",
                                        tint = if (updatesCount > 0) ComicColors.Sky else ComicColors.TextSecondary
                                    )
                                    if (updatesCount > 0) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(ComicColors.Sky)
                                        )
                                    }
                                }
                            }
                        }
                        IconButton(onClick = onDiscoverClick) {
                            Icon(
                                imageVector = Icons.Rounded.Explore,
                                contentDescription = "Discover manhwa",
                                tint = ComicColors.TextSecondary
                            )
                        }
                        IconButton(
                            onClick = {
                                onTriggerAction(TriggerAction.SEARCH_TAP)
                                onToggleSearch()
                            }
                        ) {
                            Icon(
                                imageVector = if (isSearchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = if (isSearchVisible) "Close search" else "Search library",
                                tint = if (isSearchVisible) ComicColors.Primary else ComicColors.TextSecondary
                            )
                        }
                        IconButton(onClick = onSettingsClick) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = ComicColors.TextSecondary
                            )
                        }
                    }
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .collapseWithTopBar(scrollBehavior.state.collapsedFraction)
                ) {
                    AnimatedVisibility(
                        visible = isSearchVisible,
                        enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Search manhwa titles...", color = ComicColors.TextMuted) },
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = ComicColors.TextMuted
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear search",
                                            tint = ComicColors.TextSecondary
                                        )
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ComicColors.Primary,
                                unfocusedBorderColor = ComicColors.Border,
                                focusedContainerColor = ComicColors.Surface,
                                unfocusedContainerColor = ComicColors.Surface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val offlineSeriesCount = remember(offlineCounts) {
                            offlineCounts.count { it.value > 0 }
                        }
                        LibraryFilter.entries.forEach { filter ->
                            val selected = filter == selectedFilter
                            val chipLabel = when {
                                filter == LibraryFilter.OFFLINE && offlineSeriesCount > 0 -> "Offline ($offlineSeriesCount)"
                                filter == LibraryFilter.UPDATES && updatesCount > 0 -> "Updates ($updatesCount)"
                                else -> filter.label
                            }
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    when (filter) {
                                        LibraryFilter.ALL -> onTriggerAction(TriggerAction.FILTER_ALL)
                                        LibraryFilter.READING -> onTriggerAction(TriggerAction.FILTER_READING)
                                        LibraryFilter.COMPLETED -> onTriggerAction(TriggerAction.FILTER_COMPLETED)
                                        LibraryFilter.ON_HOLD -> onTriggerAction(TriggerAction.FILTER_ON_HOLD)
                                        LibraryFilter.OFFLINE -> Unit
                                        LibraryFilter.UPDATES -> Unit
                                    }
                                    onFilterSelected(filter)
                                    scrollBehavior.state.heightOffset = 0f
                                    scrollBehavior.state.contentOffset = 0f
                                },
                                label = {
                                    Text(
                                        text = chipLabel,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ComicColors.Surface,
                                    labelColor = if (filter == LibraryFilter.UPDATES && updatesCount > 0 && !selected) {
                                        ComicColors.Sky
                                    } else {
                                        ComicColors.TextSecondary
                                    },
                                    selectedContainerColor = when (filter) {
                                        LibraryFilter.OFFLINE -> ComicColors.EmeraldContainer
                                        LibraryFilter.UPDATES -> ComicColors.SkyContainer
                                        else -> ComicColors.Primary.copy(alpha = 0.2f)
                                    },
                                    selectedLabelColor = when (filter) {
                                        LibraryFilter.OFFLINE -> ComicColors.Emerald
                                        LibraryFilter.UPDATES -> ComicColors.Sky
                                        else -> ComicColors.Primary
                                    }
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = if (filter == LibraryFilter.UPDATES && updatesCount > 0 && !selected) {
                                        ComicColors.Sky.copy(alpha = 0.45f)
                                    } else {
                                        ComicColors.Border
                                    },
                                    selectedBorderColor = when (filter) {
                                        LibraryFilter.OFFLINE -> ComicColors.Emerald.copy(alpha = 0.65f)
                                        LibraryFilter.UPDATES -> ComicColors.Sky.copy(alpha = 0.65f)
                                        else -> ComicColors.Primary.copy(alpha = 0.6f)
                                    }
                                )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = activeCListName != null,
                            onClick = onOpenCLists,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = activeCListName ?: "CLists",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (activeCListName != null) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ComicColors.Surface,
                                labelColor = ComicColors.TextSecondary,
                                iconColor = ComicColors.TextSecondary,
                                selectedContainerColor = ComicColors.Primary.copy(alpha = 0.22f),
                                selectedLabelColor = ComicColors.Primary,
                                selectedLeadingIconColor = ComicColors.Primary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = activeCListName != null,
                                borderColor = ComicColors.Border,
                                selectedBorderColor = ComicColors.Primary.copy(alpha = 0.65f)
                            )
                        )
                        val dlBadgeCount = activeDownloadCount + failedDownloadCount
                        val dlChipActive = dlBadgeCount > 0
                        FilterChip(
                            selected = dlChipActive,
                            onClick = onOpenDownloadManager,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (dlBadgeCount > 0) "Downloads ($dlBadgeCount)" else "Downloads",
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = if (dlChipActive) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ComicColors.Surface,
                                labelColor = ComicColors.TextSecondary,
                                iconColor = ComicColors.TextSecondary,
                                selectedContainerColor = if (failedDownloadCount > 0) ComicColors.DangerContainer else ComicColors.SkyContainer,
                                selectedLabelColor = if (failedDownloadCount > 0) ComicColors.Danger else ComicColors.Sky,
                                selectedLeadingIconColor = if (failedDownloadCount > 0) ComicColors.Danger else ComicColors.Sky
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = dlChipActive,
                                borderColor = ComicColors.Border,
                                selectedBorderColor = (if (failedDownloadCount > 0) ComicColors.Danger else ComicColors.Sky).copy(alpha = 0.6f)
                            )
                        )
                        var showSortMenu by remember { mutableStateOf(false) }
                        Box {
                            FilterChip(
                                selected = librarySort != LibrarySort.LAST_UPDATED,
                                onClick = { showSortMenu = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (librarySort == LibrarySort.LAST_UPDATED) "Sort" else librarySort.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        fontWeight = if (librarySort != LibrarySort.LAST_UPDATED) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ComicColors.Surface,
                                    labelColor = ComicColors.TextSecondary,
                                    iconColor = ComicColors.TextSecondary,
                                    selectedContainerColor = ComicColors.AmberContainer,
                                    selectedLabelColor = ComicColors.Amber,
                                    selectedLeadingIconColor = ComicColors.Amber
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = librarySort != LibrarySort.LAST_UPDATED,
                                    borderColor = ComicColors.Border,
                                    selectedBorderColor = ComicColors.Amber.copy(alpha = 0.6f)
                                )
                            )
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                                containerColor = ComicColors.SurfaceElevated
                            ) {
                                LibrarySort.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = option.label,
                                                color = if (option == librarySort) ComicColors.Primary else ComicColors.TextPrimary,
                                                fontWeight = if (option == librarySort) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            showSortMenu = false
                                            onSortSelected(option)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddClick,
                containerColor = ComicColors.Primary,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null
                    )
                },
                text = {
                    Text(
                        text = "Add",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedVisibility(
                visible = isAwaitingPrivateExportUnlock,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = ComicColors.SurfaceElevated,
                    border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = ComicColors.Primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Confirm unlock to export",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                        }
                        Text(
                            text = "Do your private vault unlock sequence here to include it in the backup, or export the main library only.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onCancelPrivateExport) {
                                Text("Cancel", color = ComicColors.TextMuted)
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            OutlinedButton(
                                onClick = onExportMainOnly,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ComicColors.Border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = ComicColors.TextPrimary
                                )
                            ) {
                                Text("Export main only")
                            }
                        }
                    }
                }
            }

            if (!downloadStatus.isPrivate && (downloadStatus.isRunning || !downloadStatus.message.isNullOrBlank())) {
                DownloadProgressBanner(
                    status = downloadStatus,
                    onCancel = onCancelDownload,
                    onDismiss = onDismissDownloadStatus,
                    onTogglePause = onTogglePauseDownload,
                    onOpenManager = onOpenDownloadManager,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            AnimatedVisibility(
                visible = updateCheckState.isChecking,
                enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = ComicColors.SurfaceElevated,
                    border = BorderStroke(1.dp, ComicColors.Sky.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = ComicColors.Sky
                                )
                                Column {
                                    Text(
                                        text = "Checking Reading (${updateCheckState.currentIndex}/${updateCheckState.totalCount})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ComicColors.TextPrimary
                                    )
                                    val titleNow = updateCheckState.currentTitle
                                    if (!titleNow.isNullOrBlank()) {
                                        Text(
                                            text = titleNow,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ComicColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            TextButton(
                                onClick = onCancelUpdateCheck,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text("Cancel", color = ComicColors.Sky, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        val progress = if (updateCheckState.totalCount > 0) {
                            (updateCheckState.currentIndex.toFloat() / updateCheckState.totalCount.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = ComicColors.Sky,
                            trackColor = ComicColors.SkyContainer
                        )
                    }
                }
            }

            if (items.isEmpty()) {
                EmptyLibraryState(
                    hasAnySeries = totalCount > 0,
                    isOfflineTab = selectedFilter == LibraryFilter.OFFLINE,
                    isUpdatesTab = selectedFilter == LibraryFilter.UPDATES,
                    isCheckingUpdates = updateCheckState.isChecking,
                    onCheckUpdates = onCheckUpdates,
                    onAddClick = onAddClick
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 96.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(
                        items = items,
                        key = { it.id },
                        contentType = { "manhwa_card" }
                    ) { manhwa ->
                        ManhwaCard(
                            manhwa = manhwa,
                            isTracking = activeTrackedId == manhwa.id,
                            offlineCount = offlineCounts[manhwa.id] ?: 0,
                            isOfflineTab = selectedFilter == LibraryFilter.OFFLINE,
                            isUpdatesTab = selectedFilter == LibraryFilter.UPDATES,
                            updateRecord = updateRecords[manhwa.id],
                            onOfflineClick = { onOfflineClick(manhwa) },
                            onDownloadClick = { onDownloadClick(manhwa) },
                            onAddToCListClick = { onAddToCList(manhwa) },
                            onReadClick = { onReadClick(manhwa) },
                            onNotifyClick = { onNotifyClick(manhwa) },
                            onEditClick = { onEditClick(manhwa) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}
