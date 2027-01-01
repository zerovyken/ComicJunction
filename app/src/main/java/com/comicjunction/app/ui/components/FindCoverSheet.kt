package com.comicjunction.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.comicjunction.app.catalog.CatalogItem
import com.comicjunction.app.catalog.CatalogRepository
import com.comicjunction.app.catalog.CatalogSource
import com.comicjunction.app.ui.theme.ComicColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FindCoverSheet(
    seriesTitle: String,
    isPrivate: Boolean,
    onSearch: suspend (query: String) -> List<CatalogItem>,
    onSelectCover: suspend (item: CatalogItem) -> Result<Unit>,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var query by remember(seriesTitle) { mutableStateOf(seriesTitle.trim()) }
    var selectedSource by remember { mutableStateOf<CatalogSource?>(null) }
    var results by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var savingKey by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var hasSearched by remember { mutableStateOf(false) }

    fun runSearch(rawQuery: String) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty() || isLoading) return
        scope.launch {
            isLoading = true
            errorMessage = null
            hasSearched = true
            runCatching { onSearch(trimmed) }
                .onSuccess { list -> results = list }
                .onFailure { err ->
                    results = emptyList()
                    errorMessage = err.message ?: "Could not search covers right now."
                }
            isLoading = false
        }
    }

    LaunchedEffect(seriesTitle) {
        if (seriesTitle.isNotBlank() && !hasSearched) {
            runSearch(seriesTitle)
        }
    }

    val filtered = remember(results, selectedSource) {
        if (selectedSource == null) results else results.filter { it.source == selectedSource }
    }

    ModalBottomSheet(
        onDismissRequest = { if (savingKey == null) onDismiss() },
        sheetState = sheetState,
        containerColor = ComicColors.SurfaceElevated,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ImageSearch,
                    contentDescription = null,
                    tint = ComicColors.Primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Find Cover Online",
                        style = MaterialTheme.typography.titleMedium,
                        color = ComicColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isPrivate) {
                            "Searching MangaDex, AniList & MangaUpdates (encrypted on save)"
                        } else {
                            "Searching MangaDex, AniList & MangaUpdates"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { if (savingKey == null) onDismiss() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = ComicColors.TextSecondary
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search series title…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch(query) }),
                trailingIcon = {
                    IconButton(
                        onClick = { runSearch(query) },
                        enabled = query.isNotBlank() && !isLoading
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search covers",
                            tint = ComicColors.Primary
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ComicColors.Primary,
                    unfocusedBorderColor = ComicColors.Border
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedSource == null,
                    onClick = { selectedSource = null },
                    label = { Text("All (${results.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = ComicColors.SurfaceHigh,
                        selectedContainerColor = ComicColors.Primary.copy(alpha = 0.22f),
                        selectedLabelColor = ComicColors.Primary
                    )
                )
                CatalogSource.entries.forEach { src ->
                    val count = results.count { it.source == src }
                    FilterChip(
                        selected = selectedSource == src,
                        onClick = { selectedSource = src },
                        label = { Text("${src.shortLabel} ($count)") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ComicColors.SurfaceHigh,
                            selectedContainerColor = ComicColors.Primary.copy(alpha = 0.22f),
                            selectedLabelColor = ComicColors.Primary
                        )
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.Danger,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { runSearch(query) }) {
                        Text("Retry", color = ComicColors.Primary)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = 220.dp, max = 420.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isLoading -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                color = ComicColors.Primary,
                                modifier = Modifier.size(30.dp),
                                strokeWidth = 3.dp
                            )
                            Text(
                                text = "Finding covers…",
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextSecondary
                            )
                        }
                    }
                    filtered.isEmpty() && hasSearched -> {
                        Text(
                            text = if (selectedSource != null && results.isNotEmpty()) {
                                "No covers from ${selectedSource?.label}. Try another tab."
                            } else {
                                "No covers found. Try a shorter title."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.TextMuted
                        )
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                items = filtered,
                                key = { "${it.source.name}_${it.id}_${it.coverUrl}" }
                            ) { item ->
                                val itemKey = "${item.source.name}_${item.id}"
                                val isSavingThis = savingKey == itemKey
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = ComicColors.Surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSavingThis) ComicColors.Primary else ComicColors.Border
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = savingKey == null) {
                                            savingKey = itemKey
                                            errorMessage = null
                                            scope.launch {
                                                val res = onSelectCover(item)
                                                res.onSuccess {
                                                    savingKey = null
                                                    onDismiss()
                                                }.onFailure { err ->
                                                    savingKey = null
                                                    errorMessage = err.message ?: "Failed to save cover."
                                                }
                                            }
                                        }
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        SubcomposeAsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(item.coverUrl)
                                                .addHeader("User-Agent", CatalogRepository.USER_AGENT)
                                                .addHeader("Referer", item.source.baseReferer)
                                                .crossfade(120)
                                                .build(),
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                            loading = {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(ComicColors.SurfaceHigh)
                                                )
                                            },
                                            error = {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(ComicColors.SurfaceHigh),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "No image",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = ComicColors.TextMuted
                                                    )
                                                }
                                            }
                                        )

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(44.dp)
                                                .align(Alignment.BottomCenter)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color.Transparent, Color(0xCC090910))
                                                    )
                                                )
                                        )

                                        Surface(
                                            shape = RoundedCornerShape(5.dp),
                                            color = Color(0xB8090910),
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(4.dp)
                                        ) {
                                            Text(
                                                text = item.source.shortLabel,
                                                color = Color.White,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                            )
                                        }

                                        Text(
                                            text = item.title,
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            lineHeight = 12.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(horizontal = 5.dp, vertical = 4.dp)
                                        )

                                        if (isSavingThis) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color(0x88000000)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                CircularProgressIndicator(
                                                    color = ComicColors.Primary,
                                                    modifier = Modifier.size(24.dp),
                                                    strokeWidth = 2.5.dp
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
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
