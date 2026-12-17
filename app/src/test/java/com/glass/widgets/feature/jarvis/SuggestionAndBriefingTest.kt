package com.glass.widgets.feature.jarvis

import com.glass.widgets.core.contracts.CourseItem
import com.glass.widgets.core.contracts.TaskItem
import com.glass.widgets.core.contracts.UpcomingEvent
import com.glass.widgets.core.weather.DayForecast
import com.glass.widgets.core.weather.HourForecast
import com.glass.widgets.core.weather.WeatherSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class SuggestionAndBriefingTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val now = ZonedDateTime.of(2026, 3, 10, 7, 30, 0, 0, paris).toInstant().toEpochMilli()
    private val h = 3_600_000L

    private fun weather(code: Int = 0, temp: Double = 12.0, apparent: Double? = null, hourly: List<HourForecast> = emptyList()) = WeatherSnapshot(
        "Nancy", 48.69, 6.18, temp, apparent, code, true, 10.0, 70.0, hourly,
        listOf(DayForecast(now, code, 4.0, 14.0, 10)), null, null, now,
    )

    private fun ctx(
        weather: WeatherSnapshot? = null, course: CourseItem? = null, battery: Int? = 80, charging: Boolean = false,
        events: List<UpcomingEvent> = emptyList(), tasks: List<TaskItem> = emptyList(),
    ) = SuggestionContext(now, paris, weather, course, battery, charging, events, tasks)

    private fun ids(c: SuggestionContext) = SuggestionEngine.suggest(c).map { it.id }

    @Test fun nothingWhenNoData() { assertTrue(SuggestionEngine.suggest(ctx(battery = null)).isEmpty()) }

    @Test fun rainNowOrForecast() {
        assertEquals(listOf("rain"), ids(ctx(weather(code = 63))))
        val later = weather(hourly = listOf(HourForecast(now + 5 * h, 11.0, 3, 70)))
        assertEquals(listOf("rain"), ids(ctx(later)))
        val tomorrow = weather(hourly = listOf(HourForecast(now + 20 * h, 11.0, 61, 90)))
        assertTrue(ids(ctx(tomorrow)).isEmpty()) // hors des 12 prochaines heures
    }

    @Test fun coldHotSnow() {
        assertTrue("cold" in ids(ctx(weather(temp = 4.0, apparent = 1.0))))
        assertTrue("hot" in ids(ctx(weather(temp = 31.0))))
        val snow = ids(ctx(weather(code = 73, temp = -2.0)))
        assertTrue("snow" in snow && "cold" in snow)
    }

    @Test fun courseSoonHasTopPriority() {
        val c = CourseItem("Réseaux", "Amphi 8", now + 25 * 60_000L, now + 2 * h)
        val s = SuggestionEngine.suggest(ctx(weather(code = 61), course = c))
        assertEquals("course", s.first().id)
        assertTrue(s.first().text.contains("25 min") && s.first().text.contains("Amphi 8"))
        assertFalse("course" in ids(ctx(course = c.copy(startMillis = now + 3 * h))))
    }

    @Test fun batteryLowOnlyWhenNotCharging() {
        assertTrue("battery" in ids(ctx(battery = 15)))
        assertFalse("battery" in ids(ctx(battery = 15, charging = true)))
        assertFalse("battery" in ids(ctx(battery = 21)))
    }

    @Test fun tonightEventAndTasksDueToday() {
        val concert = UpcomingEvent("Concert", now + 13 * h, null, "L'Autre Canal", "Concert Radar")
        val tomorrowConcert = concert.copy(startMillis = now + 37 * h)
        assertTrue("tonight" in ids(ctx(events = listOf(concert))))
        assertFalse("tonight" in ids(ctx(events = listOf(tomorrowConcert))))
        val tasks = listOf(TaskItem(1, "TP", now + 5 * h, 1, false), TaskItem(2, "Fait", now + 5 * h, 1, true), TaskItem(3, "Plus tard", now + 50 * h, 1, false))
        val s = SuggestionEngine.suggest(ctx(tasks = tasks)).single { it.id == "tasks" }
        assertTrue(s.text.startsWith("1 tâche"))
    }

    private fun input(
        weather: WeatherSnapshot? = null, note: String? = null, calendar: Boolean = true,
        courses: List<CourseItem> = emptyList(), reminders: List<ReminderEntity> = emptyList(),
        agenda: List<UpcomingEvent> = emptyList(), upcoming: List<UpcomingEvent> = emptyList(),
    ) = BriefingInput(now, paris, weather, note, calendar, agenda, courses, emptyList(), reminders, upcoming, null, 80, false)

    @Test fun briefingWithoutAnyDataIsHonest() {
        val b = BriefingFormatter.format(input(note = "Météo non configurée (choisissez une ville dans les réglages)."))
        assertEquals("Bonjour", b.greeting)
        assertEquals(listOf("Météo"), b.sections.map { it.title })
        val denied = BriefingFormatter.format(input(calendar = false))
        assertTrue(denied.sections.any { it.title == "Agenda" && it.lines.single().contains("non autorisé") })
    }

    @Test fun briefingSectionsAndNextItems() {
        val i = input(
            weather = weather(code = 61, temp = 9.0),
            courses = listOf(CourseItem("Réseaux", "Amphi 8", now + h, now + 3 * h)),
            reminders = listOf(ReminderEntity(1, "Appeler maman", now + 10 * h, now), ReminderEntity(2, "Sans heure", null, now)),
            agenda = listOf(UpcomingEvent("Dentiste", now + 6 * h, now + 7 * h, null, "Agenda")),
        )
        val b = BriefingFormatter.format(i)
        assertEquals(listOf("Météo", "Rendez-vous", "Cours", "Rappels"), b.sections.map { it.title })
        assertTrue(b.sections[0].lines[0].startsWith("Nancy : 9°"))
        assertTrue(b.speech().contains("Réseaux"))
        assertTrue(b.suggestions.any { it.id == "rain" })

        val items = JarvisAgenda.nextItems(i, 5)
        assertEquals(listOf("🎓", "📅", "🔔"), items.map { it.emoji })
        assertEquals("08:30 Réseaux · Amphi 8", items[0].text)
        assertEquals("9° pluie faible · 4°/14°", JarvisAgenda.weatherLine(i))
    }

    @Test fun greetingByHour() {
        fun at(hh: Int) = ZonedDateTime.of(2026, 3, 10, hh, 0, 0, 0, paris).toInstant().toEpochMilli()
        assertEquals("Bonjour", BriefingFormatter.greeting(at(8), paris))
        assertEquals("Bon après-midi", BriefingFormatter.greeting(at(14), paris))
        assertEquals("Bonsoir", BriefingFormatter.greeting(at(21), paris))
    }
}
