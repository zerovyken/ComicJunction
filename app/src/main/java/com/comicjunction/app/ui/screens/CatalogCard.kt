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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogCard(
    item: CatalogItem,
    isAdded: Boolean,
    onClick: () -> Unit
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

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ComicColors.Surface,
        border = BorderStroke(
            1.dp,
            if (isAdded) ComicColors.Emerald.copy(alpha = 0.55f) else ComicColors.Border
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(ComicColors.SurfaceElevated)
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

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xAA0A0A12))
                            )
                        )
                )

                val (bg, fg) = when (item.status) {
                    "Completed" -> ComicColors.SkyContainer to ComicColors.Sky
                    "Hiatus" -> ComicColors.AmberContainer to ComicColors.Amber
                    else -> ComicColors.BadgeOverlay to ComicColors.TextPrimary
                }
                Text(
                    text = item.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(bg.copy(alpha = 0.92f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )

                if (isAdded) {
                    Surface(
                        shape = CircleShape,
                        color = ComicColors.EmeraldContainer,
                        border = BorderStroke(1.dp, ComicColors.Emerald.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                            .size(24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "In Library",
                                tint = ComicColors.Emerald,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = ComicColors.TextPrimary,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val metaText = buildList {
                    if (item.year != null) add(item.year.toString())
                    if (!item.lastChapter.isNullOrBlank()) add("Ch. ${item.lastChapter}")
                    else if (item.tags.isNotEmpty()) add(item.tags.first())
                }.joinToString(" • ")

                Text(
                    text = metaText.ifEmpty { "Manhwa" },
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)

@Composable
internal fun CatalogCoverPlaceholder(title: String) {
    val gradients = remember {
        listOf(
            listOf(Color(0xFF2E2356), Color(0xFF17132B)),
            listOf(Color(0xFF1B3A4B), Color(0xFF0E1D28)),
            listOf(Color(0xFF4A1F3D), Color(0xFF1E0F1B)),
            listOf(Color(0xFF1E3F35), Color(0xFF0E211C))
        )
    }
    val palette = gradients[abs(title.hashCode()) % gradients.size]
    val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(palette, Offset.Zero, Offset(400f, 600f))),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White.copy(alpha = 0.9f)
            )
        }
    }
}
