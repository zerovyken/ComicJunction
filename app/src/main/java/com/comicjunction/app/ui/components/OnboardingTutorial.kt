package com.comicjunction.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.ui.theme.ComicColors
import kotlinx.coroutines.launch

private data class TutorialSlide(
    val title: String,
    val subtitle: String,
    val accentColor: Color,
    val icon: ImageVector,
    val visualType: SlideVisual
)

private enum class SlideVisual {
    LIBRARY,
    DISCOVER,
    READER,
    OFFLINE,
    WEB_READER,
    BACKUPS_UPDATES
}

private val TUTORIAL_SLIDES = listOf(
    TutorialSlide(
        title = "Your Library",
        subtitle = "Add series by link or search, group them into Comic Lists (CLists), and check your reading list for new chapters.",
        accentColor = ComicColors.Primary,
        icon = Icons.Rounded.AutoStories,
        visualType = SlideVisual.LIBRARY
    ),
    TutorialSlide(
        title = "Discover",
        subtitle = "Browse MangaDex, AniList, and MangaUpdates to find series, track them, or pick a cover online.",
        accentColor = ComicColors.Sky,
        icon = Icons.Rounded.Explore,
        visualType = SlideVisual.DISCOVER
    ),
    TutorialSlide(
        title = "Ad-Free Reading",
        subtitle = "Read in native Panel Mode or built-in WebView with AdBlock, Night Mode, and chapter tracking.",
        accentColor = ComicColors.Emerald,
        icon = Icons.Rounded.Shield,
        visualType = SlideVisual.READER
    ),
    TutorialSlide(
        title = "Offline & PDF",
        subtitle = "Save single chapters or ranges to read offline. Manage queues in Download Manager or export public chapters as merged PDFs.",
        accentColor = ComicColors.Primary,
        icon = Icons.Rounded.Download,
        visualType = SlideVisual.OFFLINE
    ),
    TutorialSlide(
        title = "Wi-Fi Web Reader",
        subtitle = "Open your library and saved chapters from a PC or tablet on local Wi-Fi. No cables or cloud needed.",
        accentColor = ComicColors.Sky,
        icon = Icons.Rounded.Laptop,
        visualType = SlideVisual.WEB_READER
    ),
    TutorialSlide(
        title = "Backups & Updates",
        subtitle = "Export or restore your library and settings anytime. Built-in updates verify SHA-256 before installing.",
        accentColor = ComicColors.Amber,
        icon = Icons.Rounded.Backup,
        visualType = SlideVisual.BACKUPS_UPDATES
    )
)

/**
 * Clean, concise first-launch onboarding tutorial carousel.
 * Intentionally contains zero technical jargon and no hidden-feature references.
 */
@Composable
fun OnboardingTutorial(
    onFinished: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { TUTORIAL_SLIDES.size })
    val scope = rememberCoroutineScope()
    val isLastPage = pagerState.currentPage == TUTORIAL_SLIDES.lastIndex
    val activeAccent = TUTORIAL_SLIDES[pagerState.currentPage].accentColor

    BackHandler {
        if (pagerState.currentPage > 0) {
            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
        } else {
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF131124), ComicColors.Background, Color(0xFF09090F))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with subtle brand label and Skip button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ComicColors.Primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoStories,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = "Welcome to ComicJunction",
                        style = MaterialTheme.typography.titleSmall,
                        color = ComicColors.TextPrimary
                    )
                }

                if (!isLastPage) {
                    TextButton(onClick = onFinished) {
                        Text(
                            text = "Skip",
                            color = ComicColors.TextSecondary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.height(40.dp))
                }
            }

            // Swipeable tutorial slides
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                TutorialSlideContent(slide = TUTORIAL_SLIDES[page])
            }

            // Smooth animated dot indicators
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 18.dp)
            ) {
                repeat(TUTORIAL_SLIDES.size) { index ->
                    val selected = index == pagerState.currentPage
                    val width by animateDpAsState(
                        targetValue = if (selected) 26.dp else 8.dp,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "dot_width"
                    )
                    val color by animateColorAsState(
                        targetValue = if (selected) activeAccent else ComicColors.Border,
                        animationSpec = tween(220),
                        label = "dot_color"
                    )
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(color)
                    )
                }
            }

            // Primary Next / Get Started action
            val buttonColor by animateColorAsState(
                targetValue = activeAccent,
                animationSpec = tween(240),
                label = "cta_color"
            )
            Button(
                onClick = {
                    if (isLastPage) {
                        onFinished()
                    } else {
                        scope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = buttonColor,
                    contentColor = if (buttonColor == ComicColors.Primary) Color.White else Color(0xFF0A0C12)
                )
            ) {
                Text(
                    text = if (isLastPage) "Get Started" else "Next",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (!isLastPage) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun TutorialSlideContent(slide: TutorialSlide) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Stylized mini UI mockup card for each feature
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(ComicColors.Surface)
                .border(1.dp, slide.accentColor.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            when (slide.visualType) {
                SlideVisual.LIBRARY -> LibraryMockVisual()
                SlideVisual.DISCOVER -> DiscoverMockVisual()
                SlideVisual.READER -> ReaderMockVisual()
                SlideVisual.OFFLINE -> OfflineMockVisual()
                SlideVisual.WEB_READER -> WebReaderMockVisual()
                SlideVisual.BACKUPS_UPDATES -> BackupsUpdatesMockVisual()
            }
        }

        Spacer(modifier = Modifier.height(30.dp))

        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(slide.accentColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = slide.icon,
                contentDescription = null,
                tint = slide.accentColor,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = slide.title,
            style = MaterialTheme.typography.headlineSmall,
            color = ComicColors.TextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = slide.subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = ComicColors.TextSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 22.sp,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
    }
}

@Composable
private fun LibraryMockVisual() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("S" to "Ch. 42", "O" to "Ch. 18").forEachIndexed { idx, (letter, ch) ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ComicColors.SurfaceElevated,
                    border = BorderStroke(1.dp, ComicColors.Border),
                    modifier = Modifier.width(110.dp)
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (idx == 0) Color(0xFF2B2258) else Color(0xFF1A3447)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = letter,
                                color = Color.White.copy(alpha = 0.85f),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 26.sp
                            )
                            Text(
                                text = ch,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(5.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xBB0C0C12))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(ComicColors.Primary),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Read", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ComicColors.Primary
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                Text("Add", style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
        }
    }
}

@Composable
private fun ReaderMockVisual() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            shape = CircleShape,
            color = ComicColors.SurfaceElevated,
            border = BorderStroke(1.dp, ComicColors.Emerald.copy(alpha = 0.6f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(ComicColors.Emerald)
                )
                Text("Ch. 42", style = MaterialTheme.typography.labelLarge, color = ComicColors.Emerald)
                Text("AUTO +2", style = MaterialTheme.typography.labelSmall, color = ComicColors.Emerald)
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ComicColors.ToolbarOverlay,
            border = BorderStroke(1.dp, ComicColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MockPill(Modifier.weight(1f), ComicColors.SurfaceHigh) {
                    Icon(Icons.Rounded.ChevronLeft, null, tint = ComicColors.TextPrimary, modifier = Modifier.size(14.dp))
                    Text("Prev", style = MaterialTheme.typography.labelSmall, color = ComicColors.TextPrimary)
                }
                MockPill(Modifier.weight(1.2f), ComicColors.Primary) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Text("Start", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                }
                MockPill(Modifier.weight(1f), ComicColors.SurfaceHigh) {
                    Text("Next", style = MaterialTheme.typography.labelSmall, color = ComicColors.TextPrimary)
                    Icon(Icons.Rounded.ChevronRight, null, tint = ComicColors.TextPrimary, modifier = Modifier.size(14.dp))
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(ComicColors.EmeraldContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Shield, null, tint = ComicColors.Emerald, modifier = Modifier.size(14.dp))
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(ComicColors.SurfaceHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.GridView, null, tint = ComicColors.TextPrimary, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun OfflineMockVisual() {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ComicColors.SurfaceElevated,
        border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ComicColors.Primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = ComicColors.Primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Download Manager",
                        style = MaterialTheme.typography.titleSmall,
                        color = ComicColors.TextPrimary
                    )
                    Text(
                        text = "Active • Failed • Saved",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MockPill(Modifier.weight(1f), ComicColors.SurfaceHigh) {
                    Icon(Icons.Rounded.Download, null, tint = ComicColors.Emerald, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Ch. 1–10", style = MaterialTheme.typography.labelSmall, color = ComicColors.TextPrimary)
                }
                MockPill(Modifier.weight(1f), ComicColors.SurfaceHigh) {
                    Icon(Icons.Rounded.PictureAsPdf, null, tint = ComicColors.Primary, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Merged PDF", style = MaterialTheme.typography.labelSmall, color = ComicColors.TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun WebReaderMockVisual() {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ComicColors.SurfaceElevated,
        border = BorderStroke(1.dp, ComicColors.Sky.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ComicColors.SkyContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Laptop,
                    contentDescription = null,
                    tint = ComicColors.Sky,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = "http://192.168.1.x:8765",
                style = MaterialTheme.typography.labelMedium,
                color = ComicColors.Sky
            )
            Text(
                text = "Library & offline chapters on local Wi-Fi",
                style = MaterialTheme.typography.labelSmall,
                color = ComicColors.TextSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun DiscoverMockVisual() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "MangaDex" to ComicColors.Primary,
                "AniList" to ComicColors.Sky,
                "MU" to ComicColors.Emerald
            ).forEach { (label, tint) ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = tint.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, tint.copy(alpha = 0.55f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            listOf(Color(0xFF1D3248), Color(0xFF282047), Color(0xFF18362D)).forEach { bg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = bg,
                    border = BorderStroke(1.dp, ComicColors.Border),
                    modifier = Modifier
                        .weight(1f)
                        .height(92.dp)
                ) {
                    Box(contentAlignment = Alignment.BottomStart, modifier = Modifier.padding(8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.7f)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.55f))
                        )
                    }
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, null, tint = ComicColors.Sky, modifier = Modifier.size(14.dp))
            Text("Find series & covers online", style = MaterialTheme.typography.labelSmall, color = ComicColors.TextSecondary)
        }
    }
}

@Composable
private fun BackupsUpdatesMockVisual() {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ComicColors.SurfaceElevated,
        border = BorderStroke(1.dp, ComicColors.Amber.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MockPill(Modifier.weight(1f), ComicColors.SurfaceHigh) {
                    Icon(Icons.Rounded.Backup, null, tint = ComicColors.Amber, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Backups", style = MaterialTheme.typography.labelSmall, color = ComicColors.TextPrimary, maxLines = 1)
                }
                MockPill(Modifier.weight(1f), ComicColors.SurfaceHigh) {
                    Icon(Icons.Rounded.SystemUpdate, null, tint = ComicColors.Emerald, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Updates", style = MaterialTheme.typography.labelSmall, color = ComicColors.TextPrimary, maxLines = 1)
                }
            }
            Text(
                text = "Manage both in Settings",
                style = MaterialTheme.typography.labelSmall,
                color = ComicColors.TextSecondary
            )
        }
    }
}

@Composable
private fun MockPill(
    modifier: Modifier,
    color: Color,
    content: @Composable () -> Unit
) {
    Row(
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(color),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        content()
    }
}
