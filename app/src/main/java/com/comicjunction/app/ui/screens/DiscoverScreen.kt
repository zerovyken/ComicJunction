package com.comicjunction.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.catalog.CatalogCategory
import com.comicjunction.app.catalog.CatalogGenreTag
import com.comicjunction.app.catalog.CatalogItem
import com.comicjunction.app.catalog.CatalogRatingFilter
import com.comicjunction.app.catalog.CatalogSource
import com.comicjunction.app.ui.components.CompactDropdownSelector
import com.comicjunction.app.ui.components.DropdownOption
import com.comicjunction.app.ui.components.collapseWithTopBar
import com.comicjunction.app.ui.theme.ComicColors
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    items: List<CatalogItem>,
    genres: List<CatalogGenreTag>,
    selectedSource: CatalogSource,
    selectedCategory: CatalogCategory,
    selectedGenreId: String?,
    searchQuery: String,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    isFromCache: Boolean,
    errorMessage: String?,
    libraryTitlesLower: Set<String>,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSourceSelected: (CatalogSource) -> Unit,
    onCategorySelected: (CatalogCategory) -> Unit,
    onGenreSelected: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onAddItem: (CatalogItem) -> Unit,
    onFindAndRead: (CatalogItem, useDuckDuckGo: Boolean) -> Unit,
    onAddAndOpenDirect: (CatalogItem) -> Unit,
    selectedRating: CatalogRatingFilter? = null,
    onRatingSelected: ((CatalogRatingFilter) -> Unit)? = null
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    var isSearchVisible by remember { mutableStateOf(searchQuery.isNotBlank()) }
    var selectedItem by remember { mutableStateOf<CatalogItem?>(null) }
    val gridState = rememberLazyGridState()

    val categoryOptions = remember {
        CatalogCategory.entries.map { DropdownOption(it, it.label) }
    }
    val ratingOptions = remember {
        CatalogRatingFilter.entries.map { DropdownOption(it, it.label) }
    }
    val genreOptions = remember(genres) {
        buildList<DropdownOption<String?>> {
            add(DropdownOption(null, "All Genres"))
            genres.forEach { add(DropdownOption(it.id, it.name)) }
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 6
        }
    }

    LaunchedEffect(shouldLoadMore, hasMore, isLoading, isLoadingMore) {
        if (shouldLoadMore && hasMore && !isLoading && !isLoadingMore) {
            onLoadMore()
        }
    }

    LaunchedEffect(items.isEmpty(), isSearchVisible) {
        if (items.isEmpty() || isSearchVisible) {
            scrollBehavior.state.heightOffset = 0f
            scrollBehavior.state.contentOffset = 0f
        }
    }

    BackHandler(onBack = onBack)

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
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = ComicColors.TextPrimary
                            )
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Discover",
                                style = MaterialTheme.typography.titleLarge,
                                color = ComicColors.TextPrimary
                            )
                            if (isFromCache) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = ComicColors.AmberContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CloudOff,
                                            contentDescription = null,
                                            tint = ComicColors.Amber,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = "Offline",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ComicColors.Amber
                                        )
                                    }
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                if (isSearchVisible && searchQuery.isNotBlank()) {
                                    onSearchQueryChange("")
                                }
                                isSearchVisible = !isSearchVisible
                            }
                        ) {
                            Icon(
                                imageVector = if (isSearchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = if (isSearchVisible) "Close search" else "Search catalog",
                                tint = if (isSearchVisible) ComicColors.Primary else ComicColors.TextSecondary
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
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Search manhwa...", color = ComicColors.TextMuted) },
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
                                            contentDescription = "Clear",
                                            tint = ComicColors.TextSecondary
                                        )
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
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

                    val isPrivateDiscover = selectedRating != null && onRatingSelected != null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CatalogSource.entries.forEach { src ->
                            val active = src == selectedSource
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (active) {
                                    ComicColors.Primary.copy(alpha = 0.2f)
                                } else {
                                    ComicColors.Surface
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (active) ComicColors.Primary.copy(alpha = 0.7f) else ComicColors.Border
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        onSourceSelected(src)
                                        scrollBehavior.state.heightOffset = 0f
                                        scrollBehavior.state.contentOffset = 0f
                                    }
                            ) {
                                Text(
                                    text = src.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) ComicColors.Primary else ComicColors.TextSecondary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        if (isPrivateDiscover && selectedSource != CatalogSource.MANGADEX) {
                            Spacer(modifier = Modifier.weight(1f))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ComicColors.AmberContainer
                            ) {
                                Text(
                                    text = "18+ Only",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ComicColors.Amber,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    val showRatingDropdown = isPrivateDiscover && selectedSource == CatalogSource.MANGADEX
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (showRatingDropdown) 8.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactDropdownSelector(
                            options = categoryOptions,
                            selectedValue = selectedCategory,
                            leadingIcon = if (showRatingDropdown) null else Icons.AutoMirrored.Rounded.Sort,
                            isHighlighted = selectedCategory != CatalogCategory.POPULAR,
                            accentColor = ComicColors.Primary,
                            selectedLabelOverride = if (showRatingDropdown && selectedCategory == CatalogCategory.TOP_RATED) {
                                "Top"
                            } else {
                                null
                            },
                            horizontalPadding = if (showRatingDropdown) 10.dp else 12.dp,
                            onSelected = { category ->
                                onCategorySelected(category)
                                scrollBehavior.state.heightOffset = 0f
                                scrollBehavior.state.contentOffset = 0f
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (showRatingDropdown && selectedRating != null && onRatingSelected != null) {
                            val ratingAccent = when (selectedRating) {
                                CatalogRatingFilter.EROTICA,
                                CatalogRatingFilter.ADULT,
                                CatalogRatingFilter.MATURE_ALL -> ComicColors.Amber
                                CatalogRatingFilter.SUGGESTIVE -> ComicColors.Sky
                                else -> ComicColors.Primary
                            }
                            CompactDropdownSelector(
                                options = ratingOptions,
                                selectedValue = selectedRating,
                                isHighlighted = selectedRating != CatalogRatingFilter.ALL,
                                accentColor = ratingAccent,
                                selectedLabelOverride = selectedRating.shortLabel,
                                horizontalPadding = 10.dp,
                                onSelected = { rating ->
                                    onRatingSelected(rating)
                                    scrollBehavior.state.heightOffset = 0f
                                    scrollBehavior.state.contentOffset = 0f
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        CompactDropdownSelector(
                            options = genreOptions,
                            selectedValue = selectedGenreId,
                            leadingIcon = if (showRatingDropdown) null else Icons.Rounded.FilterList,
                            isHighlighted = selectedGenreId != null,
                            accentColor = ComicColors.Emerald,
                            selectedLabelOverride = if (showRatingDropdown && selectedGenreId == null) {
                                "Genre"
                            } else {
                                null
                            },
                            horizontalPadding = if (showRatingDropdown) 10.dp else 12.dp,
                            onSelected = { genreId ->
                                onGenreSelected(genreId)
                                scrollBehavior.state.heightOffset = 0f
                                scrollBehavior.state.contentOffset = 0f
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                isLoading && items.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                color = ComicColors.Primary,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = "Loading ${selectedSource.label}...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ComicColors.TextSecondary
                            )
                        }
                    }
                }

                items.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Explore,
                                contentDescription = null,
                                tint = ComicColors.TextMuted,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = errorMessage ?: "No titles found",
                                style = MaterialTheme.typography.titleMedium,
                                color = ComicColors.TextPrimary,
                                textAlign = TextAlign.Center
                            )
                            if (errorMessage != null) {
                                Text(
                                    text = "If ${selectedSource.label} can't be reached, try switching DNS in Settings → Network & DNS (or Android Private DNS → Automatic). If it still fails, use a VPN or another Discover source.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ComicColors.TextMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                            OutlinedButton(
                                onClick = onRefresh,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, ComicColors.Border)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 28.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(
                            items = items,
                            key = { it.id },
                            contentType = { "catalog_card" }
                        ) { item ->
                            val isAdded = item.title.trim().lowercase() in libraryTitlesLower
                            CatalogCard(
                                item = item,
                                isAdded = isAdded,
                                onClick = { selectedItem = item }
                            )
                        }

                        if (isLoadingMore) {
                            item(span = { GridItemSpan(2) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = ComicColors.Primary,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val sheetItem = selectedItem
    if (sheetItem != null) {
        val isAdded = sheetItem.title.trim().lowercase() in libraryTitlesLower
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedItem = null },
            sheetState = sheetState,
            containerColor = ComicColors.SurfaceElevated,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            CatalogDetailSheet(
                item = sheetItem,
                isAdded = isAdded,
                onAddClick = {
                    onAddItem(sheetItem)
                    selectedItem = null
                },
                onFindAndRead = { useDdg ->
                    selectedItem = null
                    onFindAndRead(sheetItem, useDdg)
                },
                onOpenDirect = {
                    selectedItem = null
                    onAddAndOpenDirect(sheetItem)
                }
            )
        }
    }
}

