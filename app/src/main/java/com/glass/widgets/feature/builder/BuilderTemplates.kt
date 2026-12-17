package com.glass.widgets.feature.builder

import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.style.WidgetStyle

/** Modèle de départ : de vrais composants, alimentés par de vraies données une fois posés. */
data class BuilderTemplate(
    val name: String,
    val description: String,
    val emoji: String,
    val layout: BuilderLayout,
    val style: WidgetStyle,
)

object BuilderTemplates {
    private fun el(kind: ElementKind, x: Int, y: Int, w: Int, h: Int, f: BuilderElement.() -> BuilderElement = { this }) =
        BuilderElement(kind = kind, x = x, y = y, w = w, h = h).f()

    val clockWeather = BuilderTemplate(
        "Horloge + météo", "Grande heure, date du jour et météo locale", "🕒",
        BuilderLayout(
            sizeClass = WidgetSizeClass.S4x2,
            elements = listOf(
                el(ElementKind.CLOCK, 0, 0, 7, 4) { copy(textSizeSp = 44f, bold = true, clockFormat = ClockFormat.TIME) },
                el(ElementKind.CLOCK, 0, 4, 7, 2) { copy(textSizeSp = 14f, clockFormat = ClockFormat.DATE) },
                el(ElementKind.WEATHER, 7, 0, 5, 6) { copy(textSizeSp = 26f, align = ElementAlign.END) },
            ),
        ),
        StylePresets.Default,
    )

    val countdown = BuilderTemplate(
        "Compte à rebours", "Jours restants avant une date importante", "⏳",
        BuilderLayout(
            sizeClass = WidgetSizeClass.S2x2,
            elements = listOf(
                el(ElementKind.ICON, 0, 0, 3, 3) { copy(emoji = "🎉", textSizeSp = 28f) },
                el(ElementKind.TEXT, 0, 3, 8, 2) { copy(text = "Mon grand jour", textSizeSp = 14f, bold = true) },
                el(ElementKind.COUNTER, 0, 5, 8, 3) { copy(counterMode = CounterMode.COUNTDOWN, textSizeSp = 24f, bold = true) },
            ),
        ),
        StylePresets.Sunset,
    )

    val shortcutBar = BuilderTemplate(
        "Barre de raccourcis", "Vos applications favorites à portée de pouce", "🚀",
        BuilderLayout(
            sizeClass = WidgetSizeClass.S4x1,
            elements = (0 until 4).map { i -> el(ElementKind.SHORTCUT, i * 3, 0, 3, 3) { copy(align = ElementAlign.CENTER) } },
        ),
        StylePresets.Clear,
    )

    val dayProgress = BuilderTemplate(
        "Progression du jour", "Jour, semaine et année en un coup d'œil", "📊",
        BuilderLayout(
            sizeClass = WidgetSizeClass.S4x2,
            elements = listOf(
                el(ElementKind.PROGRESS, 0, 0, 5, 6) { copy(progressKind = ProgressKind.DAY, progressStyle = ProgressStyle.RING, text = "Aujourd'hui") },
                el(ElementKind.PROGRESS, 5, 0, 7, 2) { copy(progressKind = ProgressKind.WEEK, progressStyle = ProgressStyle.BAR, text = "Semaine") },
                el(ElementKind.PROGRESS, 5, 2, 7, 2) { copy(progressKind = ProgressKind.MONTH, progressStyle = ProgressStyle.BAR, text = "Mois") },
                el(ElementKind.PROGRESS, 5, 4, 7, 2) { copy(progressKind = ProgressKind.YEAR, progressStyle = ProgressStyle.BAR, text = "Année") },
            ),
        ),
        StylePresets.Tinted,
    )

    val batteryAgenda = BuilderTemplate(
        "Batterie & agenda", "Niveau de batterie et prochain rendez-vous", "📅",
        BuilderLayout(
            sizeClass = WidgetSizeClass.S4x2,
            elements = listOf(
                el(ElementKind.BATTERY, 0, 0, 4, 6) { copy(textSizeSp = 20f, bold = true) },
                el(ElementKind.EVENT, 4, 0, 8, 6) { copy(textSizeSp = 14f) },
            ),
        ),
        StylePresets.Dark,
    )

    val all: List<BuilderTemplate> = listOf(clockWeather, countdown, shortcutBar, dayProgress, batteryAgenda)
}
