package com.glass.widgets.core.style

import kotlinx.serialization.Serializable

enum class ThemeMode { LIGHT, DARK, AUTO }
enum class TextAlign { START, CENTER, END }
enum class FontStyleChoice { SANS, ROUNDED, MONO, SERIF, CONDENSED }
enum class IconStyle { FILLED, OUTLINED, NONE }
enum class ProgressShape { CIRCULAR, HORIZONTAL }

/**
 * Style visuel d'une instance de widget (Widget Studio).
 * Les couleurs sont des ARGB Long pour être sérialisables en JSON.
 * Toutes les valeurs sont bornées par [normalized].
 */
@Serializable
data class WidgetStyle(
    val primaryColor: Long = 0xFF5AA9FF,
    val gradientStart: Long = 0xFF3A7BFF,
    val gradientEnd: Long = 0xFFB15CFF,
    val useGradient: Boolean = true,
    /** Opacité du contenu (texte/icônes) 0.3..1. */
    val opacity: Float = 1f,
    /** Transparence du panneau de verre 0 (opaque) .. 1 (invisible). */
    val transparency: Float = 0.55f,
    /** Intensité de l'effet verre (dépoli, grain, reflets) 0..1. */
    val glassIntensity: Float = 0.7f,
    val borderWidthDp: Float = 1f,
    val borderOpacity: Float = 0.35f,
    val reflection: Float = 0.6f,
    val shadow: Float = 0.4f,
    val cornerRadiusDp: Float = 28f,
    val textScale: Float = 1f,
    val font: FontStyleChoice = FontStyleChoice.SANS,
    val align: TextAlign = TextAlign.START,
    val spacingDp: Float = 12f,
    val iconStyle: IconStyle = IconStyle.FILLED,
    val backgroundImageUri: String? = null,
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val progressShape: ProgressShape = ProgressShape.CIRCULAR,
) {
    fun normalized(): WidgetStyle = copy(
        opacity = opacity.coerceIn(0.3f, 1f),
        transparency = transparency.coerceIn(0f, 1f),
        glassIntensity = glassIntensity.coerceIn(0f, 1f),
        borderWidthDp = borderWidthDp.coerceIn(0f, 4f),
        borderOpacity = borderOpacity.coerceIn(0f, 1f),
        reflection = reflection.coerceIn(0f, 1f),
        shadow = shadow.coerceIn(0f, 1f),
        cornerRadiusDp = cornerRadiusDp.coerceIn(0f, 48f),
        textScale = textScale.coerceIn(0.7f, 1.6f),
        spacingDp = spacingDp.coerceIn(0f, 32f),
    )

    companion object {
        val Default = WidgetStyle()
    }
}

/** Modèles prêts à l'emploi (galerie de modèles). Inspirés du panneau « Customize » : Default / Dark / Clear / Tinted. */
object StylePresets {
    val Default = WidgetStyle()
    val Dark = WidgetStyle(primaryColor = 0xFFFFFFFF, gradientStart = 0xFF15161C, gradientEnd = 0xFF2A2B36,
        transparency = 0.15f, themeMode = ThemeMode.DARK, reflection = 0.35f)
    val Clear = WidgetStyle(primaryColor = 0xFFFFFFFF, useGradient = false, gradientStart = 0xFFFFFFFF,
        gradientEnd = 0xFFFFFFFF, transparency = 0.82f, glassIntensity = 0.9f, reflection = 0.8f)
    val Tinted = WidgetStyle(primaryColor = 0xFF8FC8FF, gradientStart = 0xFF1E3C72, gradientEnd = 0xFF2A5298,
        transparency = 0.45f, reflection = 0.5f)
    val Neon = WidgetStyle(primaryColor = 0xFFB15CFF, gradientStart = 0xFF6A00F4, gradientEnd = 0xFFFF2E93,
        transparency = 0.4f, reflection = 0.7f)
    val Sunset = WidgetStyle(primaryColor = 0xFFFFC371, gradientStart = 0xFFFF5F6D, gradientEnd = 0xFFFFC371,
        transparency = 0.5f)
    val Mono = WidgetStyle(primaryColor = 0xFFEDEDED, useGradient = false, gradientStart = 0xFF000000,
        gradientEnd = 0xFF000000, transparency = 0.05f, reflection = 0.2f, themeMode = ThemeMode.DARK)

    val all: List<Pair<String, WidgetStyle>> = listOf(
        "Défaut" to Default, "Sombre" to Dark, "Clair" to Clear, "Teinté" to Tinted,
        "Néon" to Neon, "Sunset" to Sunset, "Mono" to Mono,
    )
}
