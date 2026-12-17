package com.glass.widgets.core.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats de date/heure en français. */
object TimeFormat {
    private val fr = Locale.FRENCH
    private val hm = DateTimeFormatter.ofPattern("HH:mm", fr)
    private val dayDate = DateTimeFormatter.ofPattern("EEEE d MMMM", fr)
    private val shortDay = DateTimeFormatter.ofPattern("EEE d MMM", fr)
    private val shortDayName = DateTimeFormatter.ofPattern("EEE", fr)

    fun hm(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String = hm.format(Instant.ofEpochMilli(millis).atZone(zone))
    fun dayDate(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String = dayDate.format(Instant.ofEpochMilli(millis).atZone(zone)).replaceFirstChar { it.uppercase() }
    fun shortDay(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String = shortDay.format(Instant.ofEpochMilli(millis).atZone(zone))
    fun dayName(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String = shortDayName.format(Instant.ofEpochMilli(millis).atZone(zone)).replaceFirstChar { it.uppercase() }

    /** « dans 2 j 3 h », « dans 45 min », « maintenant », « il y a 2 h ». */
    fun relative(target: Long, now: Long = System.currentTimeMillis()): String {
        val diff = target - now
        val abs = kotlin.math.abs(diff)
        val min = abs / 60_000
        val h = min / 60
        val d = h / 24
        val txt = when {
            min < 1 -> return "maintenant"
            min < 60 -> "$min min"
            h < 24 -> if (min % 60 == 0L) "$h h" else "$h h ${min % 60}"
            else -> if (h % 24 == 0L) "$d j" else "$d j ${h % 24} h"
        }
        return if (diff > 0) "dans $txt" else "il y a $txt"
    }

    /** Compte à rebours compact « 3j 04h », « 04:12 », pour les petits widgets. */
    fun countdown(target: Long, now: Long = System.currentTimeMillis()): String {
        val diff = (target - now).coerceAtLeast(0)
        val totalMin = diff / 60_000
        val d = totalMin / (60 * 24)
        val h = (totalMin / 60) % 24
        val m = totalMin % 60
        return if (d > 0) "${d}j ${"%02d".format(h)}h" else "${"%02d".format(h)}:${"%02d".format(m)}"
    }
}
