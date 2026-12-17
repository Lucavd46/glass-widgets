package com.glass.widgets.feature.jarvis

import com.glass.widgets.core.contracts.CourseItem
import com.glass.widgets.core.contracts.TaskItem
import com.glass.widgets.core.contracts.UpcomingEvent
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.core.weather.WeatherCodes
import com.glass.widgets.core.weather.WeatherKind
import com.glass.widgets.core.weather.WeatherSnapshot
import java.time.Instant
import java.time.ZoneId

data class Suggestion(val emoji: String, val text: String, val priority: Int, val id: String)

/** Contexte des règles de suggestions (toutes les données sont réelles ou absentes). */
data class SuggestionContext(
    val now: Long,
    val zone: ZoneId,
    val weather: WeatherSnapshot?,
    val nextCourse: CourseItem?,
    val batteryPercent: Int?,
    val charging: Boolean,
    val upcomingEvents: List<UpcomingEvent>,
    val tasks: List<TaskItem>,
)

/** Suggestions contextuelles par règles locales, sans IA. */
object SuggestionEngine {
    fun suggest(c: SuggestionContext): List<Suggestion> {
        val out = mutableListOf<Suggestion>()
        val w = c.weather
        if (w != null) {
            val rainSoon = w.hourly.filter { it.epochMillis in c.now..(c.now + 12 * 3_600_000L) }
                .any { (it.precipitationProbability ?: 0) >= 50 || WeatherCodes.kind(it.code) in setOf(WeatherKind.RAIN, WeatherKind.DRIZZLE, WeatherKind.STORM) }
            if (w.isRainy || rainSoon) out += Suggestion("☂️", if (w.isRainy) "Il pleut : prends un parapluie." else "Pluie prévue dans la journée : prends un parapluie.", 80, "rain")
            val feels = w.apparent ?: w.temperature
            if (feels < 3) out += Suggestion("🧣", "Il fait ${feels.toInt()}° ressentis : couvre-toi bien.", 60, "cold")
            else if (feels > 28) out += Suggestion("💧", "Forte chaleur (${feels.toInt()}°) : pense à t'hydrater.", 60, "hot")
            if (w.kind == WeatherKind.SNOW) out += Suggestion("❄️", "Neige : prévois plus de temps pour tes trajets.", 70, "snow")
        }
        c.nextCourse?.let { course ->
            val minutes = (course.startMillis - c.now) / 60_000
            if (minutes in 0..60) {
                out += Suggestion("🏃", "« ${course.title} » commence dans $minutes min" + (course.room?.let { " (salle $it)" } ?: "") + " : il est temps de partir.", 90, "course")
            }
        }
        if (c.batteryPercent != null && c.batteryPercent <= 20 && !c.charging) {
            out += Suggestion("🔋", "Batterie faible (${c.batteryPercent} %) : pense à recharger.", 75, "battery")
        }
        val zoneNow = Instant.ofEpochMilli(c.now).atZone(c.zone)
        val tonight = c.upcomingEvents.firstOrNull { e ->
            val start = Instant.ofEpochMilli(e.startMillis).atZone(c.zone)
            start.toLocalDate() == zoneNow.toLocalDate() && start.hour >= 17 && e.startMillis > c.now
        }
        tonight?.let { out += Suggestion("🎤", "Ce soir : ${it.title} à ${TimeFormat.hm(it.startMillis, c.zone)}" + (it.location?.let { l -> " ($l)" } ?: ""), 65, "tonight") }
        val dueToday = c.tasks.count { t ->
            !t.done && t.dueMillis != null && Instant.ofEpochMilli(t.dueMillis).atZone(c.zone).toLocalDate() == zoneNow.toLocalDate()
        }
        if (dueToday > 0) out += Suggestion("✅", if (dueToday == 1) "1 tâche prioritaire à terminer aujourd'hui." else "$dueToday tâches à terminer aujourd'hui.", 55, "tasks")
        return out.sortedByDescending { it.priority }
    }
}
