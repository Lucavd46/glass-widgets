package com.glass.widgets.feature.dayprogress

import java.time.DayOfWeek
import java.time.Duration
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

enum class PeriodKind(val label: String, val short: String) {
    DAY("Journée", "Jour"), WEEK("Semaine", "Sem."), MONTH("Mois", "Mois"), YEAR("Année", "An")
}

data class PeriodProgress(
    val kind: PeriodKind,
    val start: ZonedDateTime,
    val end: ZonedDateTime,
    /** 0..1 */
    val fraction: Float,
    val remainingMs: Long,
) {
    val percent: Int get() = (fraction * 100).toInt().coerceIn(0, 100)
}

/**
 * Calculs de progression — purs, en durées réelles (Instant) : une journée de changement d'heure dure 23 h ou 25 h,
 * la semaine va du lundi 00:00 au lundi suivant 00:00, les années bissextiles comptent 366 jours.
 */
object ProgressCalc {
    fun bounds(kind: PeriodKind, now: ZonedDateTime): Pair<ZonedDateTime, ZonedDateTime> {
        val date = now.toLocalDate()
        val zone = now.zone
        val (startDate, endDate) = when (kind) {
            PeriodKind.DAY -> date to date.plusDays(1)
            PeriodKind.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it to it.plusWeeks(1) }
            PeriodKind.MONTH -> date.withDayOfMonth(1).let { it to it.plusMonths(1) }
            PeriodKind.YEAR -> date.withDayOfYear(1).let { it to it.plusYears(1) }
        }
        // atStartOfDay(zone) gère les fuseaux où minuit n'existe pas (saut d'heure à 00:00).
        return startDate.atStartOfDay(zone) to endDate.atStartOfDay(zone)
    }

    fun progress(kind: PeriodKind, now: ZonedDateTime): PeriodProgress {
        val (start, end) = bounds(kind, now)
        val total = Duration.between(start, end).toMillis().coerceAtLeast(1)
        val elapsed = Duration.between(start, now).toMillis().coerceIn(0, total)
        return PeriodProgress(kind, start, end, elapsed.toFloat() / total, total - elapsed)
    }

    fun all(kinds: List<PeriodKind>, now: ZonedDateTime): List<PeriodProgress> = kinds.map { progress(it, now) }

    /** Texte compact du temps restant : « 5 h 12 », « 3 j 4 h », « 45 min ». */
    fun remainingText(ms: Long): String {
        val min = ms / 60_000
        val h = min / 60
        val d = h / 24
        return when {
            d >= 1 -> if (h % 24 == 0L) "$d j" else "$d j ${h % 24} h"
            h >= 1 -> if (min % 60 == 0L) "$h h" else "$h h ${"%02d".format(min % 60)}"
            else -> "$min min"
        }
    }
}

enum class CountdownSource(val label: String) { NONE("Aucun"), CALENDAR("Agenda"), CUSTOM("Date choisie") }

/** Réglages d'une instance Day Progress (stockés dans les settings de l'instance). */
data class DayProgressSettings(
    val periods: List<PeriodKind> = listOf(PeriodKind.DAY, PeriodKind.WEEK, PeriodKind.MONTH, PeriodKind.YEAR),
    val countdown: CountdownSource = CountdownSource.NONE,
    val targetMillis: Long? = null,
    val targetLabel: String = "",
    val showGoals: Boolean = true,
) {
    fun toMap(): Map<String, String> = mapOf(
        KEY_PERIODS to periods.joinToString(",") { it.name },
        KEY_COUNTDOWN to countdown.name,
        KEY_TARGET to (targetMillis?.toString() ?: ""),
        KEY_TARGET_LABEL to targetLabel,
        KEY_GOALS to showGoals.toString(),
    )

    companion object {
        const val KEY_PERIODS = "dayprogress.periods"
        const val KEY_COUNTDOWN = "dayprogress.countdown"
        const val KEY_TARGET = "dayprogress.targetMillis"
        const val KEY_TARGET_LABEL = "dayprogress.targetLabel"
        const val KEY_GOALS = "dayprogress.showGoals"

        /** Lecture tolérante : valeurs invalides ignorées, au moins une période. */
        fun from(map: Map<String, String>): DayProgressSettings {
            val d = DayProgressSettings()
            val periods = map[KEY_PERIODS]?.split(',')?.mapNotNull { p -> PeriodKind.entries.firstOrNull { it.name == p.trim() } }?.distinct()
            return DayProgressSettings(
                periods = periods?.takeIf { it.isNotEmpty() }?.sortedBy { it.ordinal } ?: d.periods,
                countdown = map[KEY_COUNTDOWN]?.let { c -> CountdownSource.entries.firstOrNull { it.name == c } } ?: d.countdown,
                targetMillis = map[KEY_TARGET]?.toLongOrNull(),
                targetLabel = map[KEY_TARGET_LABEL] ?: "",
                showGoals = map[KEY_GOALS]?.toBooleanStrictOrNull() ?: d.showGoals,
            )
        }
    }
}
