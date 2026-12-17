package com.glass.widgets.feature.clock

import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.core.weather.WeatherKind
import com.glass.widgets.core.weather.WeatherSnapshot
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

enum class HourFormat(val label: String) { SYSTEM("Système"), H24("24 h"), H12("12 h") }

/** Options propres à une instance de Smart Clock (stockées dans `WidgetInstanceConfig.settings`). */
data class ClockOptions(
    val showForecast: Boolean = true,
    val dynamicAppearance: Boolean = false,
    val hourFormat: HourFormat = HourFormat.SYSTEM,
) {
    fun toSettings(): Map<String, String> = mapOf(
        KEY_FORECAST to showForecast.toString(),
        KEY_DYNAMIC to dynamicAppearance.toString(),
        KEY_FORMAT to hourFormat.name,
    )

    companion object {
        const val KEY_FORECAST = "clock.showForecast"
        const val KEY_DYNAMIC = "clock.dynamic"
        const val KEY_FORMAT = "clock.hourFormat"

        fun from(settings: Map<String, String>) = ClockOptions(
            showForecast = settings[KEY_FORECAST]?.toBooleanStrictOrNull() ?: true,
            dynamicAppearance = settings[KEY_DYNAMIC]?.toBooleanStrictOrNull() ?: false,
            hourFormat = settings[KEY_FORMAT]?.let { v -> HourFormat.entries.firstOrNull { it.name == v } } ?: HourFormat.SYSTEM,
        )
    }
}

/** Mise en page selon le format. */
enum class ClockLayout(val timeSp: Float, val showDate: Boolean, val hourly: Int, val daily: Int) {
    /** 2×1 : heure + température. */
    COMPACT(30f, false, 0, 0),
    /** 2×2 : heure, date, météo actuelle. */
    SQUARE(44f, true, 0, 0),
    /** 4×1 : heure à gauche, date et météo à droite. */
    WIDE(38f, true, 0, 0),
    /** 4×2 : + prévisions horaires. */
    WIDE_FORECAST(50f, true, 5, 0),
    /** 4×4 : + prévisions horaires et journalières. */
    FULL(64f, true, 5, 4);

    fun hourlyCount(options: ClockOptions) = if (options.showForecast) hourly else 0
    fun dailyCount(options: ClockOptions) = if (options.showForecast) daily else 0

    companion object {
        fun of(size: WidgetSizeClass): ClockLayout = when (size) {
            WidgetSizeClass.S1x1, WidgetSizeClass.S2x1 -> COMPACT
            WidgetSizeClass.S2x2 -> SQUARE
            WidgetSizeClass.S4x1 -> WIDE
            WidgetSizeClass.S4x2 -> WIDE_FORECAST
            WidgetSizeClass.S4x4 -> FULL
        }
    }
}

/** Moment de la journée utilisé par l'apparence dynamique. */
enum class DayPhase { DAWN, DAY, DUSK, NIGHT }

object ClockFormat {
    /** « 12° », « -3° » (jamais « -0° »). */
    fun temperature(value: Double): String {
        val r = value.roundToInt()
        return "${if (r == 0) 0 else r}°"
    }

    fun minMax(min: Double, max: Double) = "${temperature(min)} / ${temperature(max)}"

    /** Libellé discret affiché quand la météo vient du cache. */
    fun staleLabel(fetchedAt: Long, zone: ZoneId = ZoneId.systemDefault()) = "Hors ligne · ${TimeFormat.hm(fetchedAt, zone)}"

    /** Texte d'état pour les cas non prêts (le widget ne montre jamais de météo inventée). */
    fun statusText(weather: Loadable<WeatherSnapshot>): String? = when (weather) {
        Loadable.NotConfigured -> "Choisir une ville"
        is Loadable.Error -> "Météo indisponible"
        is Loadable.Ready -> null
    }

    fun hourLabel(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "${Instant.ofEpochMilli(millis).atZone(zone).hour} h"
}

/**
 * Apparence dynamique : dégradé selon le moment de la journée × la météo, appliqué en remplaçant
 * les couleurs du style (la transparence, le verre, les bordures… restent ceux du Studio).
 */
object DynamicAppearance {
    /**
     * Détermine le moment de la journée. Utilise lever/coucher du soleil si connus (comparés en heure du jour,
     * donc robustes à un cache de la veille), sinon des tranches horaires fixes.
     */
    fun phase(now: Long, sunrise: Long?, sunset: Long?, zone: ZoneId = ZoneId.systemDefault()): DayPhase {
        fun minuteOfDay(t: Long) = Instant.ofEpochMilli(t).atZone(zone).let { it.hour * 60 + it.minute }
        val m = minuteOfDay(now)
        if (sunrise != null && sunset != null) {
            val rise = minuteOfDay(sunrise)
            val set = minuteOfDay(sunset)
            if (rise < set) {
                return when {
                    m in (rise - 45)..(rise + 60) -> DayPhase.DAWN
                    m in (set - 60)..(set + 45) -> DayPhase.DUSK
                    m in (rise + 60)..(set - 60) -> DayPhase.DAY
                    else -> DayPhase.NIGHT
                }
            }
        }
        return when (m / 60) {
            in 5..7 -> DayPhase.DAWN
            in 8..17 -> DayPhase.DAY
            in 18..20 -> DayPhase.DUSK
            else -> DayPhase.NIGHT
        }
    }

    /** Couleurs (début, fin) du dégradé pour un moment de la journée. */
    fun phaseColors(phase: DayPhase): Pair<Long, Long> = when (phase) {
        DayPhase.DAWN -> 0xFFFF8A65 to 0xFF7E57C2
        DayPhase.DAY -> 0xFF2F80ED to 0xFF56CCF2
        DayPhase.DUSK -> 0xFFFF5F6D to 0xFF6A3093
        DayPhase.NIGHT -> 0xFF0F2027 to 0xFF2C5364
    }

    /** Teinte météo et force du mélange (0 = aucune influence). */
    fun weatherTint(kind: WeatherKind?): Pair<Long, Float> = when (kind) {
        null, WeatherKind.CLEAR -> 0xFFFFFFFF to 0f
        WeatherKind.PARTLY_CLOUDY -> 0xFF9AA5B1 to 0.2f
        WeatherKind.CLOUDY -> 0xFF7B8794 to 0.45f
        WeatherKind.FOG -> 0xFFB0B8C0 to 0.5f
        WeatherKind.DRIZZLE -> 0xFF4A6FA5 to 0.4f
        WeatherKind.RAIN -> 0xFF34495E to 0.55f
        WeatherKind.SNOW -> 0xFFDDE8F3 to 0.5f
        WeatherKind.STORM -> 0xFF2C1E4A to 0.6f
    }

    fun colors(phase: DayPhase, kind: WeatherKind?): Triple<Long, Long, Long> {
        val (s, e) = phaseColors(phase)
        val (tint, k) = weatherTint(kind)
        val start = ArgbColors.mix(s, tint, k)
        val end = ArgbColors.mix(e, tint, k)
        val accent = ArgbColors.lighten(ArgbColors.mix(start, end, 0.5f), 0.45f)
        return Triple(start, end, accent)
    }

    fun apply(base: WidgetStyle, phase: DayPhase, kind: WeatherKind?): WidgetStyle {
        val (start, end, accent) = colors(phase, kind)
        return base.copy(gradientStart = start, gradientEnd = end, useGradient = true, primaryColor = accent)
    }

    fun applyFor(base: WidgetStyle, now: Long, weather: WeatherSnapshot?, zone: ZoneId = ZoneId.systemDefault()): WidgetStyle =
        apply(base, phase(now, weather?.sunrise, weather?.sunset, zone), weather?.kind)

}
