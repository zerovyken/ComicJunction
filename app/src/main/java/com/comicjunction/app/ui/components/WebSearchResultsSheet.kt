package com.comicjunction.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.search.SearchResultKind
import com.comicjunction.app.search.SeriesChapterLink
import com.comicjunction.app.search.WebSearchResult
import com.comicjunction.app.ui.theme.ComicColors

@Immutable
data class NativeWebSearchState(
    val title: String,
    val startingChapter: Int,
    val query: String,
    val googleFallbackUrl: String,
    val isPrivate: Boolean,
    val suggestedCoverUrl: String? = null,
    val existingManhwaId: Long? = null,
    val existingStatus: String? = null,
    val isLoading: Boolean = false,
    val results: List<WebSearchResult> = emptyList(),
    val fromCache: Boolean = false,
    val errorMessage: String? = null,
    val selectedSeries: WebSearchResult? = null,
    val isLoadingChapters: Boolean = false,
    val chapterLoadStatus: String? = null,
    val chapters: List<SeriesChapterLink> = emptyList()
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebSearchResultsSheet(
    state: NativeWebSearchState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onOpenGoogleWebView: () -> Unit,
    onTapResult: (WebSearchResult) -> Unit,
    onSaveUrlAsIs: (String, Int?) -> Unit,
    onOpenUrlInWebView: (String) -> Unit,
    onBackFromChapters: () -> Unit,
    onSelectChapter: (SeriesChapterLink) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val inChapterPicker = state.selectedSeries != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ComicColors.Surface,
        contentColor = ComicColors.TextPrimary,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 640.dp)
                .imePadding()
                .padding(top = 14.dp, bottom = 18.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (inChapterPicker) {
                    IconButton(
                        onClick = onBackFromChapters,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to results",
                            tint = ComicColors.TextPrimary
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (inChapterPicker) "Pick Chapter" else "Source Results",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ComicColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.isPrivate) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = ComicColors.AmberContainer
                            ) {
                                Text(
                                    text = "RAM Only",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ComicColors.Amber,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = if (inChapterPicker) {
                            state.selectedSeries?.domain.orEmpty()
                        } else {
                            state.query
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = ComicColors.TextSecondary
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (!inChapterPicker) {
                // Quick fallback actions row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactActionPill(
                        label = "Google WebView",
                        icon = Icons.Rounded.OpenInBrowser,
                        accent = ComicColors.Sky,
                        onClick = onOpenGoogleWebView
                    )
                    if (!state.isLoading) {
                        CompactActionPill(
                            label = "Retry",
                            icon = Icons.Rounded.Refresh,
                            accent = ComicColors.TextSecondary,
                            onClick = onRetry
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (state.results.isNotEmpty()) {
                        Text(
                            text = if (state.fromCache) "${state.results.size} (cached)" else "${state.results.size} found",
                            fontSize = 11.sp,
                            color = ComicColors.TextMuted
                        )
                    }
                }
            } else {
                state.selectedSeries?.let { series ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactActionPill(
                            label = "Open in WebView",
                            icon = Icons.Rounded.OpenInBrowser,
                            accent = ComicColors.Sky,
                            onClick = { onOpenUrlInWebView(series.url) }
                        )
                        CompactActionPill(
                            label = "Save Series Page",
                            icon = Icons.Rounded.BookmarkAdd,
                            accent = ComicColors.Primary,
                            onClick = { onSaveUrlAsIs(series.url, null) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = ComicColors.Border)

            when {
                inChapterPicker && state.isLoadingChapters -> {
                    LoadingPane(text = state.chapterLoadStatus ?: "Loading chapter list…")
                }

                inChapterPicker -> {
                    ChapterPickerList(
                        chapters = state.chapters,
                        startingChapter = state.startingChapter,
                        onSelectChapter = onSelectChapter
                    )
                }

                state.isLoading -> {
                    LoadingPane(text = "Searching sources…")
                }

                state.results.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = state.errorMessage ?: "No sources found.",
                            color = ComicColors.TextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        TextButton(onClick = onOpenGoogleWebView) {
                            Text("Open Google WebView", color = ComicColors.Primary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.results, key = { it.url }) { result ->
                            SearchResultCard(
                                result = result,
                                onTap = { onTapResult(result) },
                                onSaveAsIs = { onSaveUrlAsIs(result.url, result.detectedChapter) },
                                onOpenInWebView = { onOpenUrlInWebView(result.url) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingPane(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                color = ComicColors.Primary,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(30.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = ComicColors.TextSecondary
            )
        }
    }
}

@Composable
private fun SearchResultCard(
    result: WebSearchResult,
    onTap: () -> Unit,
    onSaveAsIs: () -> Unit,
    onOpenInWebView: () -> Unit
) {
    val isChapter = result.kind == SearchResultKind.CHAPTER
    val badgeBg = if (isChapter) ComicColors.EmeraldContainer else ComicColors.SkyContainer
    val badgeFg = if (isChapter) ComicColors.Emerald else ComicColors.Sky
    val badgeText = if (isChapter) {
        result.detectedChapter?.let { "CHAPTER $it" } ?: "CHAPTER"
    } else {
        "SERIES"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ComicColors.SurfaceElevated,
        border = BorderStroke(1.dp, ComicColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTap)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeBg
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    tint = ComicColors.TextMuted,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = result.domain,
                    fontSize = 11.sp,
                    color = ComicColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = ComicColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = result.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = ComicColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (result.snippet.isNotBlank()) {
                Text(
                    text = result.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isChapter) "Tap to save & open" else "Tap to pick chapter",
                    fontSize = 11.sp,
                    color = if (isChapter) ComicColors.Emerald else ComicColors.Primary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Web",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ComicColors.Sky,
                    modifier = Modifier
                        .clickable(onClick = onOpenInWebView)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Text(
                    text = "Save As-Is",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ComicColors.TextSecondary,
                    modifier = Modifier
                        .clickable(onClick = onSaveAsIs)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun ChapterPickerList(
    chapters: List<SeriesChapterLink>,
    startingChapter: Int,
    onSelectChapter: (SeriesChapterLink) -> Unit
) {
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var latestFirst by rememberSaveable { mutableStateOf(startingChapter > 1) }

    val exactMatch = remember(chapters, startingChapter) {
        if (startingChapter > 0) {
            chapters.firstOrNull { it.chapterNumber == startingChapter }
        } else {
            null
        }
    }

    val filtered = remember(chapters, filterQuery, latestFirst) {
        val q = filterQuery.trim().lowercase()
        val matching = if (q.isEmpty()) {
            chapters
        } else {
            chapters.filter { ch ->
                ch.label.lowercase().contains(q) ||
                    ch.chapterNumber?.toString()?.contains(q) == true
            }
        }
        if (latestFirst) {
            matching.sortedWith(compareByDescending<SeriesChapterLink> { it.chapterNumber ?: -1 }.thenBy { it.label })
        } else {
            matching.sortedWith(compareBy<SeriesChapterLink> { it.chapterNumber ?: Int.MAX_VALUE }.thenBy { it.label })
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (chapters.size > 10) {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text("Filter chapter…", fontSize = 12.sp, color = ComicColors.TextMuted) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = ComicColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ComicColors.Primary,
                        unfocusedBorderColor = ComicColors.Border,
                        focusedTextColor = ComicColors.TextPrimary,
                        unfocusedTextColor = ComicColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    text = "${chapters.size} chapters found",
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
            CompactActionPill(
                label = if (latestFirst) "Latest" else "Oldest",
                icon = Icons.Rounded.SwapVert,
                accent = ComicColors.Primary,
                onClick = { latestFirst = !latestFirst }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (exactMatch != null && filterQuery.isBlank()) {
                item(key = "exact_match") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ComicColors.EmeraldContainer,
                        border = BorderStroke(1.dp, ComicColors.Emerald.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectChapter(exactMatch) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "EXACT MATCH · CH. $startingChapter",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ComicColors.Emerald
                                )
                                Text(
                                    text = exactMatch.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ComicColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = ComicColors.Emerald
                            )
                        }
                    }
                }
            }

            items(filtered, key = { it.url }) { ch ->
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = ComicColors.SurfaceElevated,
                    border = BorderStroke(1.dp, ComicColors.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectChapter(ch) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = ch.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ComicColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        ch.chapterNumber?.let { num ->
                            Text(
                                text = "#$num",
                                fontSize = 11.sp,
                                color = ComicColors.TextMuted,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = ComicColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = ComicColors.SurfaceHigh,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
        }
    }
}
