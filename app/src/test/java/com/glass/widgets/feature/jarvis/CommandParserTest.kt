package com.glass.widgets.feature.jarvis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class CommandParserTest {
    private val paris = ZoneId.of("Europe/Paris")
    // mardi 10 mars 2026, 10:00
    private val now = ZonedDateTime.of(2026, 3, 10, 10, 0, 0, 0, paris).toInstant().toEpochMilli()
    private val parser = CommandParser(paris) { now }
    private fun local(ms: Long?) = Instant.ofEpochMilli(ms!!).atZone(paris).toLocalDateTime()
    private fun reminder(s: String) = parser.parse(s) as JarvisCommand.AddReminder

    @Test fun reminderTomorrowWithTime() {
        val r = reminder("Rappelle-moi d'appeler maman demain à 18h30")
        assertEquals("appeler maman", r.text)
        assertEquals(LocalDateTime.of(2026, 3, 11, 18, 30), local(r.dueMillis))
    }

    @Test fun reminderRelativeMinutesAndHours() {
        val r = reminder("rappelle moi dans 20 minutes de sortir le linge")
        assertEquals("sortir le linge", r.text)
        assertEquals(now + 20 * 60_000L, r.dueMillis)
        assertEquals(now + 2 * 3_600_000L, reminder("Rappelle-moi dans deux heures de réviser").dueMillis)
    }

    @Test fun reminderPastHourMovesToTomorrow() {
        val r = reminder("rappelle-moi à 7h de prendre mes médicaments")
        assertEquals("prendre mes médicaments", r.text)
        assertEquals(LocalDateTime.of(2026, 3, 11, 7, 0), local(r.dueMillis))
        assertEquals(LocalDateTime.of(2026, 3, 10, 18, 0), local(reminder("rappelle-moi à 18 heures de partir").dueMillis))
    }

    @Test fun reminderWeekdayMorningAndNoTime() {
        val lundi = reminder("Fais-moi penser à acheter du pain lundi")
        assertEquals("acheter du pain", lundi.text)
        assertEquals(DayOfWeek.MONDAY, local(lundi.dueMillis).dayOfWeek)
        assertEquals(LocalDateTime.of(2026, 3, 16, 9, 0), local(lundi.dueMillis))
        val matin = reminder("rappelle-moi demain matin d'aller à la banque")
        assertEquals("aller à la banque", matin.text)
        assertEquals(LocalDateTime.of(2026, 3, 11, 9, 0), local(matin.dueMillis))
        val note = reminder("nouveau rappel : acheter des piles")
        assertEquals("acheter des piles", note.text)
        assertNull(note.dueMillis)
        assertEquals(LocalDateTime.of(2026, 3, 10, 12, 0), local(reminder("rappelle-moi à midi de manger").dueMillis))
    }

    @Test fun intents() {
        assertEquals(JarvisCommand.Weather, parser.parse("Quel temps fait-il ?"))
        assertEquals(JarvisCommand.Weather, parser.parse("est-ce qu'il va pleuvoir aujourd'hui"))
        assertEquals(JarvisCommand.NextCourse, parser.parse("C'est quoi mon prochain cours ?"))
        assertEquals(JarvisCommand.NextCourse, parser.parse("dans quelle salle j'ai cours"))
        assertEquals(JarvisCommand.NextDeparture, parser.parse("Quand passe le prochain tram ?"))
        assertEquals(JarvisCommand.NextDeparture, parser.parse("prochains bus"))
        assertEquals(JarvisCommand.MyDay, parser.parse("Jarvis, résume ma journée"))
        assertEquals(JarvisCommand.Reminders, parser.parse("quels sont mes rappels ?"))
        assertEquals(JarvisCommand.OpenApp("spotify"), parser.parse("Ouvre Spotify"))
        assertEquals(JarvisCommand.OpenApp("google maps"), parser.parse("lance l'application Google Maps"))
        assertEquals(JarvisCommand.Empty, parser.parse("   "))
    }

    @Test fun unknownQuestionIsFree() {
        val c = parser.parse("Qui a écrit Les Misérables ?")
        assertTrue(c is JarvisCommand.Free)
        assertEquals("Qui a écrit Les Misérables ?", (c as JarvisCommand.Free).question)
    }

    @Test fun nextBriefingTime() {
        assertEquals(LocalDateTime.of(2026, 3, 11, 7, 30), local(JarvisAlarms.nextBriefing(now, 7, 30, paris)))
        assertEquals(LocalDateTime.of(2026, 3, 10, 10, 15), local(JarvisAlarms.nextBriefing(now, 10, 15, paris)))
        assertEquals(LocalDateTime.of(2026, 3, 11, 10, 0), local(JarvisAlarms.nextBriefing(now, 10, 0, paris)))
    }
}
