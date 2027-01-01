package com.comicjunction.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.ui.theme.ComicColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

private class VortexParticle(
    val angleRad: Float,
    val startRadiusFactor: Float,
    val speedTwist: Float,
    val sizeDp: Float,
    val color: Color,
    val delay: Float
)

private class OrbitPanel(
    val angleRad: Float,
    val startRadiusFactor: Float,
    val widthDp: Float,
    val heightDp: Float,
    val initialRotation: Float,
    val spinDelta: Float,
    val accentColor: Color,
    val delay: Float
)

/**
 * GPU-accelerated boot-up animation where a 3D comic book swings open in the center
 * and surrounding comic panels, ink streaks, and light particles spiral inward into it.
 *
 * Pre-allocates all particles outside the draw loop for steady 60/120fps playback.
 * Tap anywhere to skip instantly.
 */
@Composable
fun BookPortalSplash(
    onFirstFrameReady: () -> Unit = {},
    onFinished: () -> Unit
) {
    val progress = remember { Animatable(0f) }

    val particles = remember {
        val rng = Random(4207)
        val palette = listOf(
            Color(0xFF9F92FF),
            Color(0xFF7C6CFF),
            Color(0xFF38BDF8),
            Color(0xFF34D399),
            Color(0xFFC4B5FD),
            Color(0xFFFFFFFF)
        )
        List(44) { i ->
            VortexParticle(
                angleRad = (i / 44f) * (2f * PI.toFloat()) + (rng.nextFloat() - 0.5f) * 0.28f,
                startRadiusFactor = 0.36f + rng.nextFloat() * 0.42f,
                speedTwist = 1.6f + rng.nextFloat() * 2.2f,
                sizeDp = 2.2f + rng.nextFloat() * 3.8f,
                color = palette[i % palette.size],
                delay = rng.nextFloat() * 0.18f
            )
        }
    }

    val orbitPanels = remember {
        val rng = Random(991)
        val accents = listOf(
            Color(0xFF8B7CFF),
            Color(0xFF38BDF8),
            Color(0xFFA78BFA),
            Color(0xFF34D399)
        )
        List(8) { i ->
            OrbitPanel(
                angleRad = (i / 8f) * (2f * PI.toFloat()) + 0.28f,
                startRadiusFactor = 0.34f + (i % 2) * 0.11f,
                widthDp = 42f + rng.nextFloat() * 20f,
                heightDp = 58f + rng.nextFloat() * 22f,
                initialRotation = (rng.nextFloat() - 0.5f) * 32f,
                spinDelta = if (i % 2 == 0) 220f else -220f,
                accentColor = accents[i % accents.size],
                delay = i * 0.025f
            )
        }
    }

    LaunchedEffect(Unit) {
        // Wait for 2 clean frames before starting the wall-clock animation so initial
        // cold-start work never skips the book opening frames.
        androidx.compose.runtime.withFrameNanos { }
        onFirstFrameReady()
        androidx.compose.runtime.withFrameNanos { }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 2600, easing = LinearEasing)
        )
        onFinished()
    }

    val t = progress.value

    // Carefully paced motion curves across 2.6 seconds:
    // 0.00-0.20: closed book glow & breathing rise
    // 0.18-0.72: front 3D cover opens smoothly while pages glow
    // 0.16-0.84: surrounding panels, rings & streaks spiral into the spine
    // 0.72-1.00: open book portal zooms out smoothly into the loaded Library
    val bookAppear = smoothStep(0.0f, 0.18f, t)
    val openProgress = easeOutCubic(segmentProgress(0.18f, 0.72f, t))
    val suctionProgress = easeInCubic(segmentProgress(0.16f, 0.84f, t))
    val portalZoom = easeInCubic(segmentProgress(0.72f, 1.0f, t))
    val backdropFade = 1f - smoothStep(0.78f, 1.0f, t)
    val titleFade = (smoothStep(0.03f, 0.22f, t) * (1f - smoothStep(0.56f, 0.74f, t))).coerceIn(0f, 1f)
    val titleScale = 1f - easeInCubic(segmentProgress(0.48f, 0.78f, t)) * 0.65f
    val bookScale = 0.78f + bookAppear * 0.22f + portalZoom * 2.6f
    val bookAlpha = (bookAppear * (1f - smoothStep(0.86f, 1.0f, t))).coerceIn(0f, 1f)
    val coverAngleDeg = -openProgress * 162f
    val glowIntensity = (smoothStep(0.18f, 0.56f, t) * (1f - smoothStep(0.88f, 1.0f, t))).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = backdropFade }
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF1D1838),
                        Color(0xFF0E0D17),
                        Color(0xFF07070B)
                    )
                )
            )
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onFinished
            ),
        contentAlignment = Alignment.Center
    ) {
        // Vortex canvas: concentric pulling rings, comic panel silhouettes, and ink particles
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val maxDim = maxOf(size.width, size.height)
            val centerOffset = Offset(cx, cy)

            // 1. Center portal glow behind the opening book
            if (glowIntensity > 0.01f) {
                val glowRadius = maxDim * (0.14f + openProgress * 0.26f + portalZoom * 0.55f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFDDD6FE).copy(alpha = 0.52f * glowIntensity),
                            Color(0xFF7C6CFF).copy(alpha = 0.34f * glowIntensity),
                            Color(0xFF38BDF8).copy(alpha = 0.14f * glowIntensity),
                            Color.Transparent
                        ),
                        center = centerOffset,
                        radius = glowRadius
                    ),
                    radius = glowRadius,
                    center = centerOffset
                )
            }

            // 2. Concentric gravity rings collapsing inward into the book
            for (rIdx in 0 until 4) {
                val phase = ((suctionProgress * 1.35f) + rIdx * 0.25f) % 1f
                val ringRadius = maxDim * 0.60f * (1f - phase)
                val ringAlpha = (sin(phase * PI.toFloat()) * 0.28f * (1f - portalZoom)).coerceIn(0f, 1f)
                if (ringRadius > 8f && ringAlpha > 0.01f) {
                    drawCircle(
                        color = if (rIdx % 2 == 0) Color(0xFF8B7CFF) else Color(0xFF38BDF8),
                        radius = ringRadius,
                        center = centerOffset,
                        alpha = ringAlpha,
                        style = Stroke(width = (2.5f - phase * 1.5f).dp.toPx())
                    )
                }
            }

            // 3. Surrounding comic panel silhouettes dragged & twisted into the open book
            for (panel in orbitPanels) {
                val localP = segmentProgress(panel.delay, 0.84f, t)
                val pull = easeInCubic(localP)
                val radius = maxDim * panel.startRadiusFactor * (1f - pull)
                val swirlAngle = panel.angleRad + pull * 2.15f
                val px = cx + cos(swirlAngle) * radius
                val py = cy + sin(swirlAngle) * radius
                val panelScale = (1f - pull * 0.90f).coerceAtLeast(0.05f)
                val panelAlpha = (smoothStep(0f, 0.12f, t) * (1f - smoothStep(0.75f, 1f, localP))).coerceIn(0f, 1f)

                if (panelAlpha > 0.02f && radius > 6f) {
                    val pw = panel.widthDp.dp.toPx() * panelScale
                    val ph = panel.heightDp.dp.toPx() * panelScale
                    // Elongate slightly along the inward pull direction (spaghettification feel!)
                    val stretch = 1f + pull * 0.85f
                    val drawAngleDeg = Math.toDegrees(swirlAngle.toDouble()).toFloat() + panel.initialRotation * (1f - pull)

                    rotate(degrees = drawAngleDeg, pivot = Offset(px, py)) {
                        val topLeft = Offset(px - pw * stretch * 0.5f, py - ph * 0.5f)
                        val rectSize = Size(pw * stretch, ph)
                        drawRoundRect(
                            color = Color(0xFF1D1B32).copy(alpha = 0.88f * panelAlpha),
                            topLeft = topLeft,
                            size = rectSize,
                            cornerRadius = CornerRadius(6.dp.toPx() * panelScale)
                        )
                        drawRoundRect(
                            color = panel.accentColor.copy(alpha = 0.72f * panelAlpha),
                            topLeft = topLeft,
                            size = rectSize,
                            cornerRadius = CornerRadius(6.dp.toPx() * panelScale),
                            style = Stroke(width = 1.4.dp.toPx() * panelScale.coerceAtLeast(0.5f))
                        )
                        // Subtle inner manga strip lines
                        val pad = pw * 0.16f
                        drawLine(
                            color = Color.White.copy(alpha = 0.25f * panelAlpha),
                            start = Offset(topLeft.x + pad, topLeft.y + ph * 0.38f),
                            end = Offset(topLeft.x + rectSize.width - pad, topLeft.y + ph * 0.38f),
                            strokeWidth = 1.dp.toPx()
                        )
                        drawLine(
                            color = Color.White.copy(alpha = 0.18f * panelAlpha),
                            start = Offset(topLeft.x + pad, topLeft.y + ph * 0.68f),
                            end = Offset(topLeft.x + rectSize.width - pad, topLeft.y + ph * 0.68f),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
            }

            // 4. Spiral vortex streaks / sparks dragged rapidly into the spine
            for (p in particles) {
                val localP = segmentProgress(p.delay, 0.86f, t)
                val pull = easeInCubic(localP)
                val radius = maxDim * p.startRadiusFactor * (1f - pull)
                val angle = p.angleRad + pull * p.speedTwist
                val tailRadius = radius + (18f + pull * 64f).dp.toPx()
                val tailAngle = angle - 0.12f * (0.4f + pull)

                val head = Offset(
                    cx + cos(angle) * radius,
                    cy + sin(angle) * radius
                )
                val tail = Offset(
                    cx + cos(tailAngle) * tailRadius,
                    cy + sin(tailAngle) * tailRadius
                )
                val alpha = (smoothStep(0f, 0.15f, localP) * (1f - smoothStep(0.80f, 1f, localP))).coerceIn(0f, 1f)

                if (alpha > 0.02f && radius > 4f) {
                    drawLine(
                        color = p.color.copy(alpha = alpha * 0.85f),
                        start = tail,
                        end = head,
                        strokeWidth = p.sizeDp.dp.toPx() * (1f - pull * 0.45f),
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        // Center 3D Opening Book
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                scaleX = bookScale
                scaleY = bookScale
                alpha = bookAlpha
            }
        ) {
            Box(
                modifier = Modifier
                    .width(126.dp)
                    .height(168.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                // Back cover + spine glow
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 16.dp, bottomEnd = 16.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF2B2258), Color(0xFF17132E))
                            )
                        )
                        .border(
                            1.5.dp,
                            Color(0xFF8B7CFF).copy(alpha = 0.65f),
                            RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 16.dp, bottomEnd = 16.dp)
                        )
                )

                // Luminous inner pages revealed as the cover opens
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 6.dp, top = 6.dp, end = 6.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xFFFFFFFF),
                                    Color(0xFFE7E2FF),
                                    Color(0xFFC4B5FD),
                                    Color(0xFF8B7CFF)
                                )
                            )
                        )
                        .graphicsLayer {
                            alpha = (0.35f + openProgress * 0.65f).coerceIn(0f, 1f)
                        }
                ) {
                    // Delicate page comic lines
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1.2f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF6B5CE7).copy(alpha = 0.20f))
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF38BDF8).copy(alpha = 0.25f))
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF6B5CE7).copy(alpha = 0.28f))
                            )
                        }
                    }
                }

                // Secondary fanning page leaf in 3D
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 4.dp, horizontal = 3.dp)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            cameraDistance = 14f * density
                            rotationY = coverAngleDeg * 0.58f
                            alpha = smoothStep(0.15f, 0.35f, openProgress) * 0.85f
                        }
                        .clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFFF3EFFE), Color(0xFFD8D0FE))
                            )
                        )
                )

                // Front 3D hinged hardcover swinging open around the left spine
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            cameraDistance = 14f * density
                            rotationY = coverAngleDeg
                        }
                        .clip(RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 16.dp, bottomEnd = 16.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF4C3DA8), Color(0xFF281F5C), Color(0xFF171333))
                            )
                        )
                        .border(
                            1.5.dp,
                            Color(0xFFA78BFA).copy(alpha = 0.85f),
                            RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 16.dp, bottomEnd = 16.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    // Spine ridge
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(12.dp)
                            .fillMaxHeight()
                            .background(Color.Black.copy(alpha = 0.28f))
                    )
                    // Embossed emblem on cover
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(ComicColors.Primary, Color(0xFF38BDF8))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "CJ",
                                color = Color.White,
                                fontWeight = FontWeight.Black,
                                fontSize = 22.sp,
                                letterSpacing = 1.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color.White.copy(alpha = 0.35f))
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Brand wordmark pulled softly into the book as portal expands
            Text(
                text = "ComicJunction",
                color = ComicColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                modifier = Modifier.graphicsLayer {
                    alpha = titleFade
                    scaleX = titleScale
                    scaleY = titleScale
                    translationY = -easeInCubic(segmentProgress(0.45f, 0.78f, t)) * 36.dp.toPx()
                }
            )
        }
    }
}

private fun segmentProgress(start: Float, end: Float, value: Float): Float {
    if (end <= start) return if (value >= end) 1f else 0f
    return ((value - start) / (end - start)).coerceIn(0f, 1f)
}

private fun easeInCubic(x: Float): Float = x * x * x

private fun easeOutCubic(x: Float): Float = 1f - (1f - x).pow(3)

private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val t = segmentProgress(edge0, edge1, x)
    return t * t * (3f - 2f * t)
}
