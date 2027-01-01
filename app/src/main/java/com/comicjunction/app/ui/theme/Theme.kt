package com.comicjunction.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val LocalAmoledBlack = compositionLocalOf { false }

object ComicColors {
    private var _amoledBlack by mutableStateOf(false)

    fun setAmoledBlack(enabled: Boolean) {
        _amoledBlack = enabled
    }

    val Background: Color
        get() = if (_amoledBlack) Color(0xFF000000) else Color(0xFF0C0C12)
    val Surface: Color
        get() = if (_amoledBlack) Color(0xFF060608) else Color(0xFF14141F)
    val SurfaceElevated: Color
        get() = if (_amoledBlack) Color(0xFF0E0E14) else Color(0xFF1C1C2B)
    val SurfaceHigh: Color
        get() = if (_amoledBlack) Color(0xFF171722) else Color(0xFF252538)
    val Border: Color
        get() = if (_amoledBlack) Color(0xFF1F1F2E) else Color(0xFF2A2A40)

    val Primary = Color(0xFF8B7CFF)
    val PrimaryDark = Color(0xFF6B5CE7)
    val OnPrimary = Color(0xFFFFFFFF)

    val TextPrimary = Color(0xFFF3F4FA)
    val TextSecondary = Color(0xFFA0A3BD)
    val TextMuted = Color(0xFF6E718A)

    val Emerald = Color(0xFF34D399)
    val EmeraldContainer = Color(0xFF0F2E24)
    val Amber = Color(0xFFFBBF24)
    val AmberContainer = Color(0xFF2F240D)
    val Sky = Color(0xFF38BDF8)
    val SkyContainer = Color(0xFF0D2836)
    val Danger = Color(0xFFFF6B7A)
    val DangerContainer = Color(0xFF38161C)

    val ToolbarOverlay: Color
        get() = if (_amoledBlack) Color(0xF0000000) else Color(0xE813131E)
    val BadgeOverlay = Color(0xCC0D0D16)
}

private fun buildDarkColorScheme(amoled: Boolean) = darkColorScheme(
    primary = ComicColors.Primary,
    onPrimary = ComicColors.OnPrimary,
    primaryContainer = Color(0xFF2C2657),
    onPrimaryContainer = Color(0xFFE7E3FF),
    secondary = ComicColors.Emerald,
    onSecondary = Color(0xFF072118),
    secondaryContainer = ComicColors.EmeraldContainer,
    onSecondaryContainer = ComicColors.Emerald,
    tertiary = ComicColors.Sky,
    background = if (amoled) Color(0xFF000000) else Color(0xFF0C0C12),
    onBackground = ComicColors.TextPrimary,
    surface = if (amoled) Color(0xFF060608) else Color(0xFF14141F),
    onSurface = ComicColors.TextPrimary,
    surfaceVariant = if (amoled) Color(0xFF0E0E14) else Color(0xFF1C1C2B),
    onSurfaceVariant = ComicColors.TextSecondary,
    surfaceContainerLowest = if (amoled) Color(0xFF000000) else Color(0xFF0C0C12),
    surfaceContainerLow = if (amoled) Color(0xFF060608) else Color(0xFF14141F),
    surfaceContainer = if (amoled) Color(0xFF0E0E14) else Color(0xFF1C1C2B),
    surfaceContainerHigh = if (amoled) Color(0xFF171722) else Color(0xFF252538),
    surfaceContainerHighest = if (amoled) Color(0xFF20202E) else Color(0xFF2F2F46),
    outline = if (amoled) Color(0xFF1F1F2E) else Color(0xFF2A2A40),
    outlineVariant = if (amoled) Color(0xFF161622) else Color(0xFF222235),
    error = ComicColors.Danger,
    onError = Color(0xFF29090D),
    errorContainer = ComicColors.DangerContainer,
    onErrorContainer = ComicColors.Danger
)

private val ComicTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.3.sp
    )
)

@Composable
fun ComicJunctionTheme(
    amoledBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    ComicColors.setAmoledBlack(amoledBlack)
    SideEffect {
        ComicColors.setAmoledBlack(amoledBlack)
    }
    CompositionLocalProvider(LocalAmoledBlack provides amoledBlack) {
        MaterialTheme(
            colorScheme = buildDarkColorScheme(amoledBlack),
            typography = ComicTypography,
            content = content
        )
    }
}
