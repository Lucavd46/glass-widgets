package com.glass.widgets.feature.drops

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Compte à rebours lisible (Kotlin pur), partagé par Drop Radar, Concert Radar et Night Mode. */
data class Countdown(
    val millisLeft: Long,
    /** « J-3 », « Demain », « Aujourd'hui », « dans 42 min », « En cours », « Passé ». */
    val label: String,
    /** Forme compacte pour petits widgets : « 3j 04h », « 04:12 ». */
    val compact: String,
    val isPast: Boolean,
    val isToday: Boolean,
) {
    companion object {
        fun of(target: Long, now: Long, end: Long? = null, zone: ZoneId = ZoneId.systemDefault(), pastLabel: String = "Passé"): Countdown {
            val diff = target - now
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val day = Instant.ofEpochMilli(target).atZone(zone).toLocalDate()
            val days = ChronoUnit.DAYS.between(today, day)
            if (diff <= 0) {
                val ongoing = end != null && now < end
                return Countdown(diff, if (ongoing) "En cours" else pastLabel, if (ongoing) "en cours" else "—", isPast = !ongoing, isToday = days == 0L)
            }
            val min = diff / 60_000
            val label = when {
                min < 1 -> "Maintenant"
                min < 60 -> "dans $min min"
                days == 0L -> "dans ${min / 60} h ${"%02d".format(min % 60)}"
                days == 1L -> "Demain"
                else -> "J-$days"
            }
            val d = min / (60 * 24); val h = (min / 60) % 24; val m = min % 60
            val compact = if (d > 0) "${d}j ${"%02d".format(h)}h" else "${"%02d".format(h)}:${"%02d".format(m)}"
            return Countdown(diff, label, compact, isPast = false, isToday = days == 0L)
        }
    }
}
