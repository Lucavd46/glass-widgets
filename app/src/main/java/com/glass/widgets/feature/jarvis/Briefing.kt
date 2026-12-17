package com.glass.widgets.feature.jarvis

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.contracts.CourseItem
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.contracts.OutfitSummary
import com.glass.widgets.core.contracts.TaskItem
import com.glass.widgets.core.contracts.UpcomingEvent
import com.glass.widgets.core.util.CalendarReader
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.core.weather.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId

data class BriefingInput(
    val now: Long,
    val zone: ZoneId,
    val weather: WeatherSnapshot?,
    /** Message si la météo est absente ou ancienne (« non configurée », « hors ligne »). */
    val weatherNote: String?,
    val calendarAllowed: Boolean,
    val agenda: List<UpcomingEvent>,
    val courses: List<CourseItem>,
    val tasks: List<TaskItem>,
    val reminders: List<ReminderEntity>,
    val upcoming: List<UpcomingEvent>,
    val outfit: OutfitSummary?,
    val batteryPercent: Int?,
    val charging: Boolean,
) {
    val suggestions: List<Suggestion> get() = SuggestionEngine.suggest(
        SuggestionContext(now, zone, weather, courses.firstOrNull(), batteryPercent, charging, upcoming, tasks)
    )
}

data class BriefingSection(val emoji: String, val title: String, val lines: List<String>)
data class BriefingText(val greeting: String, val sections: List<BriefingSection>, val suggestions: List<Suggestion>) {
    val isEmpty: Boolean get() = sections.isEmpty()
    /** Texte court pour la notification / la synthèse vocale. */
    fun speech(): String = buildString {
        append(greeting).append(". ")
        sections.forEach { s -> append(s.title).append(" : ").append(s.lines.take(2).joinToString(" ; ")).append(". ") }
        suggestions.take(2).forEach { append(it.text).append(' ') }
    }.trim()
}

object BriefingFormatter {
    fun greeting(now: Long, zone: ZoneId): String = when (Instant.ofEpochMilli(now).atZone(zone).hour) {
        in 5..11 -> "Bonjour"
        in 12..17 -> "Bon après-midi"
        else -> "Bonsoir"
    }

    fun format(i: BriefingInput): BriefingText {
        val sections = mutableListOf<BriefingSection>()
        val w = i.weather
        if (w != null) {
            val today = w.daily.firstOrNull()
            sections += BriefingSection("🌤️", "Météo", listOfNotNull(
                "${w.city} : ${w.temperature.toInt()}°, ${w.description.lowercase()}" + (today?.let { " (min ${it.min.toInt()}° / max ${it.max.toInt()}°)" } ?: ""),
                i.weatherNote,
            ))
        } else if (i.weatherNote != null) sections += BriefingSection("🌤️", "Météo", listOf(i.weatherNote))

        if (i.agenda.isNotEmpty()) sections += BriefingSection("📅", "Rendez-vous", i.agenda.take(4).map { "${TimeFormat.hm(it.startMillis, i.zone)} ${it.title}" + (it.location?.let { l -> " · $l" } ?: "") })
        if (i.courses.isNotEmpty()) sections += BriefingSection("🎓", "Cours", i.courses.take(3).map {
            "${TimeFormat.dayName(it.startMillis, i.zone)} ${TimeFormat.hm(it.startMillis, i.zone)} ${it.title}" + (it.room?.let { r -> " · $r" } ?: "")
        })
        if (i.tasks.isNotEmpty()) sections += BriefingSection("✅", "Tâches prioritaires", i.tasks.take(3).map { it.title })
        val rem = i.reminders.filter { !it.done }
        if (rem.isNotEmpty()) sections += BriefingSection("🔔", "Rappels", rem.take(3).map { r -> (r.dueMillis?.let { "${TimeFormat.hm(it, i.zone)} " } ?: "") + r.text })
        if (i.upcoming.isNotEmpty()) sections += BriefingSection("🎟️", "À venir", i.upcoming.take(3).map { "${TimeFormat.shortDay(it.startMillis, i.zone)} ${it.title}" })
        i.outfit?.let { sections += BriefingSection("👟", "Tenue suggérée", listOf(it.title + if (it.pieces.isNotEmpty()) " : " + it.pieces.joinToString(", ") else "")) }
        if (!i.calendarAllowed) sections += BriefingSection("ℹ️", "Agenda", listOf("Accès à l'agenda non autorisé : rendez-vous non inclus."))
        return BriefingText(greeting(i.now, i.zone), sections, i.suggestions)
    }
}

/** Collecte les données réelles de toutes les sources (chaque source en échec est simplement omise). */
object BriefingCollector {
    suspend fun collect(context: Context, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): BriefingInput = coroutineScope {
        val app = context.applicationContext
        val weather = async {
            withTimeoutOrNull(12_000) { runCatching { AppContainer.get(app).weather.get() }.getOrNull() }
        }
        val dayEnd = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val agenda = async(Dispatchers.IO) {
            CalendarReader.events(app, now - 30 * 60_000L, dayEnd).filter { !it.allDay && it.endMillis > now }
                .map { UpcomingEvent(it.title, it.startMillis, it.endMillis, it.location, "Agenda") }
        }
        val courses = async { runCatching { FeatureRegistry.courses.nextCourses(3) }.getOrDefault(emptyList()) }
        val tasks = async { runCatching { FeatureRegistry.tasks.priorityTasks(3) }.getOrDefault(emptyList()) }
        val concerts = async { runCatching { FeatureRegistry.concerts.upcoming(3, 72) }.getOrDefault(emptyList()) }
        val drops = async { runCatching { FeatureRegistry.drops.upcoming(3, 72) }.getOrDefault(emptyList()) }
        val outfit = async { runCatching { FeatureRegistry.outfits.bestOutfit() }.getOrNull() }
        val reminders = async(Dispatchers.IO) { JarvisDatabase.get(app).dao().openReminders() }
        val (pct, charging) = battery(app)
        val wl = weather.await()
        val (snap, note) = when (wl) {
            is Loadable.Ready -> wl.value to (if (wl.stale) "Données du ${TimeFormat.shortDay(wl.fetchedAt)} ${TimeFormat.hm(wl.fetchedAt)} (hors ligne)" else null)
            Loadable.NotConfigured -> null to "Météo non configurée (choisissez une ville dans les réglages)."
            is Loadable.Error -> null to "Météo indisponible : ${wl.message}."
            null -> null to "Météo indisponible."
        }
        BriefingInput(
            now, zone, snap, note, CalendarReader.hasPermission(app), agenda.await(), courses.await(), tasks.await(),
            reminders.await(), (concerts.await() + drops.await()).sortedBy { it.startMillis }, outfit.await(), pct, charging,
        )
    }

    fun battery(context: Context): Pair<Int?, Boolean> {
        val i: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null to false
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else null
        return pct to (status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
    }
}
