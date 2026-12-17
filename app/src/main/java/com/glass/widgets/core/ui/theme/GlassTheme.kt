package com.glass.widgets.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glass.widgets.core.style.ThemeMode

/** Jetons de design Liquid Glass. */
@Immutable
data class GlassTokens(
    val dark: Boolean,
    val accent: Color,
    val background: Color,
    val backgroundAlt: Color,
    /** Remplissage translucide des panneaux. */
    val glassFill: Color,
    val glassFillStrong: Color,
    /** Liseré clair (haut-gauche) et sombre (bas-droite) des panneaux. */
    val rimLight: Color,
    val rimDark: Color,
    val onGlass: Color,
    val onGlassSecondary: Color,
    val danger: Color,
    val success: Color,
    val warning: Color,
    val highContrast: Boolean,
    val reduceMotion: Boolean,
    /** Taille minimale des zones tactiles (accessibilité mobilité réduite). */
    val minTouch: Dp,
    val radiusLarge: Dp = 32.dp,
    val radiusMedium: Dp = 22.dp,
    val radiusSmall: Dp = 14.dp,
)

val LocalGlassTokens = staticCompositionLocalOf { glassTokens(dark = true) }

fun glassTokens(dark: Boolean, accent: Color = Color(0xFF8B5CFF), highContrast: Boolean = false, reduceMotion: Boolean = false, largeTouch: Boolean = true) =
    if (dark) GlassTokens(
        dark = true, accent = accent,
        background = Color(0xFF07070B), backgroundAlt = Color(0xFF12121A),
        glassFill = Color.White.copy(alpha = if (highContrast) 0.16f else 0.08f),
        glassFillStrong = Color.White.copy(alpha = if (highContrast) 0.24f else 0.14f),
        rimLight = Color.White.copy(alpha = if (highContrast) 0.7f else 0.32f),
        rimDark = Color.White.copy(alpha = 0.06f),
        onGlass = Color.White,
        onGlassSecondary = Color.White.copy(alpha = if (highContrast) 0.92f else 0.68f),
        danger = Color(0xFFFF6B6B), success = Color(0xFF4ADE80), warning = Color(0xFFFFC857),
        highContrast = highContrast, reduceMotion = reduceMotion, minTouch = if (largeTouch) 56.dp else 48.dp,
    ) else GlassTokens(
        dark = false, accent = accent,
        background = Color(0xFFEFF1F7), backgroundAlt = Color(0xFFFFFFFF),
        glassFill = Color.White.copy(alpha = if (highContrast) 0.85f else 0.55f),
        glassFillStrong = Color.White.copy(alpha = if (highContrast) 0.95f else 0.75f),
        rimLight = Color.White.copy(alpha = 0.95f),
        rimDark = Color.Black.copy(alpha = if (highContrast) 0.35f else 0.08f),
        onGlass = Color(0xFF101218),
        onGlassSecondary = Color(0xFF101218).copy(alpha = if (highContrast) 0.9f else 0.62f),
        danger = Color(0xFFD7263D), success = Color(0xFF138A4B), warning = Color(0xFFB7791F),
        highContrast = highContrast, reduceMotion = reduceMotion, minTouch = if (largeTouch) 56.dp else 48.dp,
    )

private val Display = FontFamily.SansSerif

val GlassTypography = Typography(
    displayLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 44.sp, letterSpacing = (-1).sp),
    headlineLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 24.sp),
    titleLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
    titleSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    bodyLarge = TextStyle(fontFamily = Display, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Display, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Display, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.6.sp),
    labelSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.8.sp),
)

/**
 * Thème de l'application. [textScale] multiplie l'échelle de police système (accessibilité) ;
 * [themeMode] suit le réglage de l'app (clair / sombre / automatique).
 */
@Composable
fun GlassTheme(
    themeMode: ThemeMode = ThemeMode.AUTO,
    accent: Color = Color(0xFF8B5CFF),
    textScale: Float = 1f,
    highContrast: Boolean = false,
    reduceMotion: Boolean = false,
    largeTouch: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) { ThemeMode.DARK -> true; ThemeMode.LIGHT -> false; ThemeMode.AUTO -> isSystemInDarkTheme() }
    // Texte blanc sur l'accent : on assombrit une couleur trop claire pour garder un contraste ≥ 4,5:1 (WCAG AA).
    val safeAccent = run {
        var c = accent
        repeat(6) { if (c.luminance() > 0.18f) c = androidx.compose.ui.graphics.lerp(c, Color.Black, 0.15f) }
        c
    }
    val tokens = glassTokens(dark, safeAccent, highContrast, reduceMotion, largeTouch)
    val scheme = if (dark) darkColorScheme(
        primary = safeAccent, onPrimary = Color.White, secondary = Color(0xFF5AA9FF),
        background = tokens.background, surface = tokens.backgroundAlt, onBackground = tokens.onGlass, onSurface = tokens.onGlass,
        surfaceVariant = Color(0xFF1C1C26), onSurfaceVariant = tokens.onGlassSecondary, error = tokens.danger,
    ) else lightColorScheme(
        primary = safeAccent, onPrimary = Color.White, secondary = Color(0xFF2F6FED),
        background = tokens.background, surface = tokens.backgroundAlt, onBackground = tokens.onGlass, onSurface = tokens.onGlass,
        surfaceVariant = Color(0xFFE3E6EF), onSurfaceVariant = tokens.onGlassSecondary, error = tokens.danger,
    )
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalGlassTokens provides tokens,
        LocalDensity provides Density(density.density, density.fontScale * textScale),
    ) {
        MaterialTheme(colorScheme = scheme, typography = GlassTypography, content = content)
    }
}

object Glass {
    val tokens: GlassTokens @Composable get() = LocalGlassTokens.current
}
