package com.comicjunction.app.ui.screens

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.comicjunction.app.panel.PanelExtractor
import com.comicjunction.app.ui.theme.ComicColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Streaming vertical strip viewer for Panel Mode.
 * Loads extracted panel images with WebView cookies, User-Agent, and Referer
 * headers using RAM cache only (`CachePolicy.DISABLED` for disk).
 *
 * Gestures:
 * - Single tap: toggle HUD
 * - Double tap: toggle zoom (1x ↔ 2.2x)
 * - Two-finger pinch: zoom (1x–3x) & pan horizontally
 * - Lower-screen edge-safe swipe left/right: Next / Prev chapter
 * - Long press panel: Set as Cover or Hide & Block
 */
@Composable
internal fun LivePanelItem(
    pageNumber: Int,
    imageUrl: String,
    userAgent: String?,
    cookies: String?,
    refererUrl: String,
    isPrivate: Boolean,
    onTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onLongPress: () -> Unit
) {
    val context = LocalContext.current
    var retryTick by remember(imageUrl) { mutableIntStateOf(0) }
    var lastErrorText by remember(imageUrl, retryTick) { mutableStateOf<String?>(null) }

    val isMangaDexImage = remember(imageUrl) {
        imageUrl.contains("mangadex.network", ignoreCase = true) ||
            imageUrl.contains("uploads.mangadex.org", ignoreCase = true)
    }

    val request = remember(imageUrl, userAgent, cookies, refererUrl, retryTick, isPrivate) {
        val builder = ImageRequest.Builder(context)
            .data(imageUrl)
            // Software bitmaps prevent MIUI/GPU solid-black rendering on tall comic strips & zoom layers
            .allowHardware(false)
            .diskCachePolicy(CachePolicy.DISABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .memoryCacheKey(PanelExtractor.cacheKeyFor(imageUrl, isPrivate, retryTick))
            .crossfade(false)
            .listener(
                onError = { _, result ->
                    val t = result.throwable
                    lastErrorText = (t.message ?: t.javaClass.simpleName).take(120)
                }
            )
        com.comicjunction.app.panel.PanelNetworkSniffer.applyPanelHeaders(
            builder = builder,
            imageUrl = imageUrl,
            refererUrl = refererUrl,
            userAgent = userAgent,
            cookies = cookies
        ).build()
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(imageUrl) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { onDoubleTap() },
                    onLongPress = { onLongPress() }
                )
            }
    ) {
        SubcomposeAsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp),
            loading = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .background(Color(0xFF14141E)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = ComicColors.Primary.copy(alpha = 0.85f),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Loading page $pageNumber...",
                            style = MaterialTheme.typography.labelSmall,
                            color = ComicColors.TextMuted
                        )
                    }
                }
            },
            error = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .background(Color(0xFF17141E))
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Page $pageNumber failed to load",
                            style = MaterialTheme.typography.labelMedium,
                            color = ComicColors.TextPrimary
                        )
                        lastErrorText?.takeIf { it.isNotBlank() }?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { retryTick++ },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ComicColors.Border)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = ComicColors.TextSecondary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Tap to retry",
                                style = MaterialTheme.typography.labelSmall,
                                color = ComicColors.TextSecondary
                            )
                        }
                    }
                }
            }
        )
    }
}
