package com.glass.widgets.feature.focus

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DayFocus(val date: LocalDate, val minutes: Int, val sessions: Int)

data class FocusStatsSummary(
    val todayMinutes: Int,
    val todaySessions: Int,
    val totalSessions: Int,
    val totalMinutes: Int,
    /** Jours consécutifs avec au moins une session (aujourd'hui inclus, ou jusqu'à hier si rien aujourd'hui). */
    val streakDays: Int,
    /** 7 derniers jours, du plus ancien à aujourd'hui. */
    val last7Days: List<DayFocus>,
)

/** Statistiques de concentration — calcul pur. Une session compte pour le jour où elle se termine. */
object FocusStats {
    fun compute(sessions: List<FocusSessionEntity>, today: LocalDate, zone: ZoneId): FocusStatsSummary {
        val byDay = sessions.groupBy { Instant.ofEpochMilli(it.endedAt).atZone(zone).toLocalDate() }
        fun minutesOf(d: LocalDate) = ((byDay[d]?.sumOf { it.durationMs } ?: 0L) / 60_000L).toInt()
        val last7 = (6 downTo 0).map { today.minusDays(it.toLong()) }.map { DayFocus(it, minutesOf(it), byDay[it]?.size ?: 0) }
        var cursor = if (byDay.containsKey(today)) today else today.minusDays(1)
        var streak = 0
        while (byDay.containsKey(cursor)) { streak++; cursor = cursor.minusDays(1) }
        return FocusStatsSummary(
            todayMinutes = minutesOf(today),
            todaySessions = byDay[today]?.size ?: 0,
            totalSessions = sessions.size,
            totalMinutes = (sessions.sumOf { it.durationMs } / 60_000L).toInt(),
            streakDays = streak,
            last7Days = last7,
        )
    }
}
