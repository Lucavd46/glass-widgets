package com.glass.widgets.feature.focus

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class FocusStatsTest {
    private val zone = ZoneId.of("Europe/Paris")
    private fun ms(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun session(end: String, minutes: Int) = FocusSessionEntity(mode = "POMODORO", startedAt = ms(end) - minutes * 60_000L, endedAt = ms(end), durationMs = minutes * 60_000L)
    private val today = LocalDate.parse("2026-12-17")

    @Test fun lastSevenDaysTotalsAndStreak() {
        val s = listOf(
            session("2026-12-17T09:30:00", 25),
            session("2026-12-17T00:10:00", 25), // commencée la veille, comptée le jour de fin
            session("2026-12-16T14:00:00", 50),
            session("2026-12-16T18:00:00", 10),
            session("2026-12-14T10:00:00", 25),
            session("2026-12-10T10:00:00", 25), // hors fenêtre des 7 jours
        )
        val r = FocusStats.compute(s, today, zone)
        assertEquals(50, r.todayMinutes)
        assertEquals(2, r.todaySessions)
        assertEquals(7, r.last7Days.size)
        assertEquals(LocalDate.parse("2026-12-11"), r.last7Days.first().date)
        assertEquals(today, r.last7Days.last().date)
        assertEquals(60, r.last7Days[5].minutes)
        assertEquals(2, r.last7Days[5].sessions)
        assertEquals(0, r.last7Days[4].minutes) // 15 décembre
        assertEquals(25, r.last7Days[3].minutes) // 14 décembre
        assertEquals(2, r.streakDays) // 16 et 17 (le 15 est vide)
        assertEquals(6, r.totalSessions)
        assertEquals(160, r.totalMinutes)
    }

    @Test fun streakCountsUpToYesterdayWhenNothingToday() {
        val s = listOf(session("2026-12-16T10:00:00", 25), session("2026-12-15T10:00:00", 25), session("2026-12-14T10:00:00", 25))
        val r = FocusStats.compute(s, today, zone)
        assertEquals(3, r.streakDays)
        assertEquals(0, r.todayMinutes)
    }

    @Test fun emptyHistory() {
        val r = FocusStats.compute(emptyList(), today, zone)
        assertEquals(0, r.streakDays)
        assertEquals(0, r.totalMinutes)
        assertEquals(7, r.last7Days.size)
        assertEquals(0, r.last7Days.sumOf { it.minutes })
    }
}
