package com.glass.widgets.core.glance

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.glass.widgets.core.style.FontStyleChoice
import com.glass.widgets.core.style.TextAlign as StyleAlign
import com.glass.widgets.core.style.WidgetStyle
import kotlin.math.roundToInt

/** Couleurs et typographie résolues pour le contenu posé sur le verre. */
data class GlassPalette(
    val onGlass: Color,
    val secondary: Color,
    val accent: Color,
    val dark: Boolean,
    val style: WidgetStyle,
) {
    val onGlassProvider get() = ColorProvider(onGlass)
    val secondaryProvider get() = ColorProvider(secondary)
    val accentProvider get() = ColorProvider(accent)

    val textAlign: TextAlign get() = when (style.align) {
        StyleAlign.START -> TextAlign.Start
        StyleAlign.CENTER -> TextAlign.Center
        StyleAlign.END -> TextAlign.End
    }

    val fontFamily: FontFamily get() = when (style.font) {
        FontStyleChoice.SANS, FontStyleChoice.ROUNDED, FontStyleChoice.CONDENSED -> FontFamily.SansSerif
        FontStyleChoice.MONO -> FontFamily.Monospace
        FontStyleChoice.SERIF -> FontFamily.Serif
    }

    /** Style de texte mis à l'échelle selon la taille de texte du Studio. */
    fun text(
        sizeSp: Float,
        weight: FontWeight = FontWeight.Normal,
        color: Color = onGlass,
        align: TextAlign = textAlign,
    ): TextStyle = TextStyle(
        color = ColorProvider(color),
        fontSize = (sizeSp * style.textScale).sp,
        fontWeight = weight,
        textAlign = align,
        fontFamily = fontFamily,
    )

    fun title(sizeSp: Float = 16f) = text(sizeSp, FontWeight.Bold)
    fun body(sizeSp: Float = 13f) = text(sizeSp)
    fun caption(sizeSp: Float = 11f) = text(sizeSp, color = secondary)

    companion object {
        fun from(style: WidgetStyle, dark: Boolean): GlassPalette {
            val s = style.normalized()
            val lightBackground = !dark && (s.transparency > 0.65f || luminance(averageColor(s)) > 0.62f)
            val base = if (lightBackground) Color(0xFF14161C) else Color.White
            val onGlass = base.copy(alpha = s.opacity)
            val secondary = base.copy(alpha = (s.opacity * 0.68f))
            return GlassPalette(onGlass, secondary, readableAccent(s.primaryColor.toInt()), dark || !lightBackground, s)
        }

        private fun averageColor(s: WidgetStyle): Int {
            val a = s.gradientStart.toInt(); val b = if (s.useGradient) s.gradientEnd.toInt() else a
            val r = (android.graphics.Color.red(a) + android.graphics.Color.red(b)) / 2
            val g = (android.graphics.Color.green(a) + android.graphics.Color.green(b)) / 2
            val bl = (android.graphics.Color.blue(a) + android.graphics.Color.blue(b)) / 2
            return android.graphics.Color.rgb(r, g, bl)
        }

        /**
         * Couleur d'accent utilisable comme fond de bouton sous un texte blanc : une couleur principale trop claire
         * (blanc du modèle « Clair », pastels) est assombrie en gardant sa teinte ; un gris/blanc devient le bleu GLASS.
         */
        fun readableAccent(argb: Int): Color {
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(argb, hsv)
            if (hsv[1] < 0.15f && luminance(argb) > 0.6f) return Color(0xFF3A7BFF)
            if (luminance(argb) <= 0.62f) return Color(argb)
            hsv[2] = minOf(hsv[2], 0.72f); hsv[1] = maxOf(hsv[1], 0.55f)
            return Color(android.graphics.Color.HSVToColor(hsv))
        }

        fun luminance(c: Int): Float =
            (0.2126f * android.graphics.Color.red(c) + 0.7152f * android.graphics.Color.green(c) + 0.0722f * android.graphics.Color.blue(c)) / 255f
    }
}

/**
 * Conteneur commun à tous les widgets : panneau de verre pré-rendu + contenu.
 * @param onClick action globale (souvent : ouvrir l'écran de la fonctionnalité).
 */
@Composable
fun GlassScaffold(
    style: WidgetStyle,
    backgroundImage: Bitmap? = null,
    onClick: Action? = null,
    content: @Composable (GlassPalette) -> Unit,
) {
    val context = LocalContext.current
    val size = LocalSize.current
    val dark = GlassRenderer.isDark(context, style)
    val density = context.resources.displayMetrics.density
    val wPx = (size.width.value * density).roundToInt().coerceAtLeast(16)
    val hPx = (size.height.value * density).roundToInt().coerceAtLeast(16)
    val bitmap = remember(wPx, hPx, style, dark, backgroundImage) {
        GlassRenderer.render(wPx, hPx, density, style, dark, backgroundImage)
    }
    val palette = remember(style, dark) { GlassPalette.from(style, dark) }
    // Marge intérieure proportionnelle : les formats d'une seule ligne (≈ 60 dp) gardent de la place pour 2 lignes de texte.
    val n = style.normalized()
    val shadowPadDp = n.shadow * 6f
    val minSide = minOf(size.width.value, size.height.value)
    val vInner = (minOf(n.spacingDp, minSide * 0.08f) + shadowPadDp * 0.6f).dp
    // Horizontalement on garde de quoi dégager les coins arrondis (pilules des formats d'une ligne).
    val hInner = (maxOf(minOf(n.spacingDp, size.width.value * 0.08f), minOf(n.cornerRadiusDp, size.height.value / 2f) * 0.45f) + shadowPadDp * 0.6f).dp
    var modifier = GlanceModifier.fillMaxSize()
    if (onClick != null) modifier = modifier.clickable(onClick)
    Box(modifier = modifier) {
        Image(
            provider = ImageProvider(bitmap),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxSize().cornerRadius(style.cornerRadiusDp.dp),
        )
        Box(modifier = GlanceModifier.fillMaxSize().padding(horizontal = hInner, vertical = vInner)) {
            content(palette)
        }
    }
}
