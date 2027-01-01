package com.comicjunction.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.download.DownloadQueueStatus
import com.comicjunction.app.ui.LibraryFilter
import com.comicjunction.app.ui.components.DownloadProgressBanner
import com.comicjunction.app.ui.components.collapseWithTopBar
import com.comicjunction.app.ui.theme.ComicColors
import com.comicjunction.app.vault.PrivateManhwaItem
import com.comicjunction.app.vault.VaultConfig
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateHubScreen(
    items: List<PrivateManhwaItem>,
    config: VaultConfig,
    activeTrackedId: Long?,
    activeTrackedIsPrivate: Boolean,
    snackbarHostState: SnackbarHostState,
    onLoadCoverBytes: suspend (String?) -> ByteArray?,
    onAddClick: () -> Unit,
    onReadClick: (PrivateManhwaItem) -> Unit,
    onNotifyClick: (PrivateManhwaItem) -> Unit,
    onEditClick: (PrivateManhwaItem) -> Unit,
    onDiscoverClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onLockAndExit: () -> Unit,
    offlineCounts: Map<Long, Int> = emptyMap(),
    onOfflineClick: (PrivateManhwaItem) -> Unit = {},
    downloadStatus: DownloadQueueStatus = DownloadQueueStatus(),
    onCancelDownload: () -> Unit = {},
    onDismissDownloadStatus: () -> Unit = {},
    onTogglePauseDownload: () -> Unit = {},
    onOpenDownloadManager: () -> Unit = {}
) {
    var selectedFilter by remember { mutableStateOf(LibraryFilter.ALL) }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val filteredItems = remember(items, selectedFilter, offlineCounts) {
        when (selectedFilter) {
            LibraryFilter.OFFLINE -> items.filter { (offlineCounts[it.id] ?: 0) > 0 }
            LibraryFilter.UPDATES -> items
            else -> {
                val statusValue = selectedFilter.statusValue
                if (statusValue == null) items else items.filter { it.status == statusValue }
            }
        }
    }

    LaunchedEffect(filteredItems.isEmpty()) {
        if (filteredItems.isEmpty()) {
            scrollBehavior.state.heightOffset = 0f
            scrollBehavior.state.contentOffset = 0f
        }
    }

    BackHandler(onBack = onLockAndExit)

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
                    navigationIcon = {
                        IconButton(onClick = onLockAndExit) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Lock and exit",
                                tint = ComicColors.Primary
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "Private Hub",
                            style = MaterialTheme.typography.titleLarge,
                            color = ComicColors.TextPrimary
                        )
                    },
                    actions = {
                        IconButton(onClick = onDiscoverClick) {
                            Icon(
                                imageVector = Icons.Rounded.Explore,
                                contentDescription = "Discover",
                                tint = ComicColors.TextSecondary
                            )
                        }
                        IconButton(onClick = onSettingsClick) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Private settings",
                                tint = ComicColors.TextSecondary
                            )
                        }
                    }
                )

                if (items.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .collapseWithTopBar(scrollBehavior.state.collapsedFraction)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LibraryFilter.entries.filterNot { it == LibraryFilter.UPDATES }.forEach { filter ->
                            val selected = filter == selectedFilter
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedFilter = filter
                                    scrollBehavior.state.heightOffset = 0f
                                    scrollBehavior.state.contentOffset = 0f
                                },
                                label = {
                                    Text(
                                        text = filter.label,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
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
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddClick,
                containerColor = ComicColors.Primary,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Add", fontWeight = FontWeight.SemiBold) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (downloadStatus.isPrivate && (downloadStatus.isRunning || !downloadStatus.message.isNullOrBlank())) {
                DownloadProgressBanner(
                    status = downloadStatus,
                    onCancel = onCancelDownload,
                    onDismiss = onDismissDownloadStatus,
                    onTogglePause = onTogglePauseDownload,
                    onOpenManager = onOpenDownloadManager,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            if (items.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(ComicColors.SurfaceElevated)
                            .border(1.dp, ComicColors.Border, RoundedCornerShape(22.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = ComicColors.Primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Private Hub is empty",
                        style = MaterialTheme.typography.titleLarge,
                        color = ComicColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Add series here to keep them separate from your main library.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ComicColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = onAddClick,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Series")
                    }
                }
            } else if (filteredItems.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "No series in ${selectedFilter.label}",
                        style = MaterialTheme.typography.titleMedium,
                        color = ComicColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { selectedFilter = LibraryFilter.ALL },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ComicColors.Border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.TextPrimary)
                    ) {
                        Text("Show All")
                    }
                }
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
                        items = filteredItems,
                        key = { it.id },
                        contentType = { "private_card" }
                    ) { item ->
                        PrivateManhwaCard(
                            item = item,
                            isTracking = activeTrackedIsPrivate && activeTrackedId == item.id,
                            notificationsDisabled = config.disableNotifications,
                            offlineCount = offlineCounts[item.id] ?: 0,
                            onOfflineClick = { onOfflineClick(item) },
                            onLoadCoverBytes = onLoadCoverBytes,
                            onReadClick = { onReadClick(item) },
                            onNotifyClick = { onNotifyClick(item) },
                            onEditClick = { onEditClick(item) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}
