package com.comicjunction.app.ui.screens

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.comicjunction.app.catalog.CatalogItem
import com.comicjunction.app.catalog.CatalogRepository
import com.comicjunction.app.ui.theme.ComicColors
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CatalogDetailSheet(
    item: CatalogItem,
    isAdded: Boolean,
    onAddClick: () -> Unit,
    onFindAndRead: (useDuckDuckGo: Boolean) -> Unit,
    onOpenDirect: () -> Unit
) {
    val context = LocalContext.current
    val coverRequest = remember(item.coverUrl) {
        item.coverUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .addHeader("User-Agent", CatalogRepository.USER_AGENT)
                .crossfade(160)
                .build()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ComicColors.Surface)
                    .border(1.dp, ComicColors.Border, RoundedCornerShape(12.dp))
            ) {
                CatalogCoverPlaceholder(title = item.title)
                if (coverRequest != null) {
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = ComicColors.TextPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                val infoLine = buildList {
                    add(item.status)
                    if (item.year != null) add(item.year.toString())
                    if (!item.lastChapter.isNullOrBlank()) add("Ch. ${item.lastChapter}")
                }.joinToString(" • ")

                Text(
                    text = infoLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextSecondary
                )

                if (item.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item.tags.forEach { tag ->
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = ComicColors.Primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(ComicColors.Primary.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        if (item.description.isNotBlank()) {
            Text(
                text = item.description,
                style = MaterialTheme.typography.bodyMedium,
                color = ComicColors.TextSecondary,
                maxLines = 7,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Primary action: Search Sources (Lite DDG -> Google WebView fallback)
        Button(
            onClick = { onFindAndRead(true) },
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            shape = RoundedCornerShape(13.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Search Sources", fontWeight = FontWeight.SemiBold)
        }

        // Secondary actions: Open MangaDex & + Add to Library
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenDirect,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ComicColors.Border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.TextPrimary)
            ) {
                Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text(item.source.label, maxLines = 1)
            }

            OutlinedButton(
                onClick = onAddClick,
                enabled = !isAdded,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (isAdded) ComicColors.Emerald.copy(alpha = 0.5f) else ComicColors.Emerald.copy(alpha = 0.7f)
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = ComicColors.Emerald,
                    disabledContentColor = ComicColors.Emerald.copy(alpha = 0.75f)
                )
            ) {
                Icon(
                    imageVector = if (isAdded) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(if (isAdded) "In Library" else "Add", maxLines = 1)
            }
        }
    }
}

