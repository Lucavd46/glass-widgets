package com.glass.widgets.feature.campus

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Instant ICS : soit un instant précis, soit une date seule (journée entière). */
data class IcsTime(val dateTime: ZonedDateTime, val dateOnly: Boolean) {
    val millis: Long get() = dateTime.toInstant().toEpochMilli()
}

enum class IcsFreq { DAILY, WEEKLY, MONTHLY, YEARLY }

data class IcsRRule(
    val freq: IcsFreq,
    val interval: Int = 1,
    val count: Int? = null,
    /** Limite inclusive (instant). */
    val until: Instant? = null,
    val byDay: List<DayOfWeek> = emptyList(),
)

data class IcsEvent(
    val uid: String,
    val summary: String,
    val location: String?,
    val description: String?,
    val start: IcsTime,
    val end: IcsTime,
    val rrule: IcsRRule? = null,
    val exDates: Set<Long> = emptySet(),
    val recurrenceId: Long? = null,
    val cancelled: Boolean = false,
) {
    val allDay: Boolean get() = start.dateOnly
    val durationMs: Long get() = (end.millis - start.millis).coerceAtLeast(0)
}

data class IcsOccurrence(
    val uid: String,
    val summary: String,
    val location: String?,
    val description: String?,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
)

class IcsParseException(message: String) : Exception(message)

/**
 * Parseur iCalendar (RFC 5545) volontairement limité à ce qu'exportent les emplois du temps universitaires
 * (ADE, Celcat, Hyperplanning, Google Agenda) : VEVENT, DTSTART/DTEND (UTC, TZID, flottant, date seule), DURATION,
 * SUMMARY, LOCATION, DESCRIPTION, lignes repliées, échappements, RRULE (DAILY/WEEKLY + MONTHLY/YEARLY simples,
 * UNTIL/COUNT/INTERVAL/BYDAY), EXDATE, RECURRENCE-ID (occurrence modifiée), STATUS:CANCELLED.
 */
class IcsParser(private val defaultZone: ZoneId = ZoneId.of("Europe/Paris")) {

    fun parse(text: String): List<IcsEvent> {
        if (!text.contains("BEGIN:VCALENDAR", ignoreCase = true) && !text.contains("BEGIN:VEVENT", ignoreCase = true)) {
            throw IcsParseException("Ce fichier n'est pas un calendrier ICS.")
        }
        val events = mutableListOf<IcsEvent>()
        var props: MutableList<Property>? = null
        var depth = 0 // imbrication à l'intérieur d'un VEVENT (VALARM…)
        for (line in unfold(text)) {
            if (line.isBlank()) continue
            val p = parseLine(line) ?: continue
            when {
                p.name == "BEGIN" && p.value.equals("VEVENT", true) && props == null -> { props = mutableListOf(); depth = 0 }
                p.name == "BEGIN" && props != null -> depth++
                p.name == "END" && p.value.equals("VEVENT", true) && props != null && depth == 0 -> {
                    buildEvent(props)?.let { events += it }
                    props = null
                }
                p.name == "END" && props != null -> depth--
                props != null && depth == 0 -> props += p
            }
        }
        return events
    }

    /** Développe les récurrences entre [fromMillis] (fin > from) et [toMillis] (début < to). */
    fun expand(events: List<IcsEvent>, fromMillis: Long, toMillis: Long, maxPerEvent: Int = 2000): List<IcsOccurrence> {
        val overrides = events.filter { it.recurrenceId != null }
        val overrideKeys = overrides.map { it.uid to it.recurrenceId!! }.toSet()
        val out = mutableListOf<IcsOccurrence>()
        for (e in events) {
            if (e.recurrenceId != null) {
                if (!e.cancelled && e.end.millis > fromMillis && e.start.millis < toMillis) out += e.occurrence(e.start.dateTime)
                continue
            }
            if (e.cancelled) continue
            for (start in occurrenceStarts(e, toMillis, maxPerEvent)) {
                val ms = start.toInstant().toEpochMilli()
                if (ms in e.exDates || (e.uid to ms) in overrideKeys) continue
                if (ms + e.durationMs > fromMillis && ms < toMillis) out += e.occurrence(start)
            }
        }
        return out.sortedBy { it.startMillis }
    }

    private fun IcsEvent.occurrence(start: ZonedDateTime): IcsOccurrence {
        val endMs = if (allDay) {
            val days = ChronoUnit.DAYS.between(this.start.dateTime.toLocalDate(), end.dateTime.toLocalDate()).coerceAtLeast(1)
            start.plusDays(days).toInstant().toEpochMilli()
        } else start.toInstant().toEpochMilli() + durationMs
        return IcsOccurrence(uid, summary, location, description, start.toInstant().toEpochMilli(), endMs, allDay)
    }

    /** Débuts d'occurrences (heure locale du fuseau de l'événement → gère les changements d'heure). */
    fun occurrenceStarts(e: IcsEvent, toMillis: Long, max: Int = 2000): List<ZonedDateTime> {
        val rule = e.rrule ?: return listOf(e.start.dateTime)
        val first = e.start.dateTime
        val out = mutableListOf<ZonedDateTime>()
        var generated = 0
        fun accept(c: ZonedDateTime): Boolean { // false → arrêt
            if (c.isBefore(first)) return true
            if (rule.until != null && c.toInstant().isAfter(rule.until)) return false
            if (rule.count != null && generated >= rule.count) return false
            if (c.toInstant().toEpochMilli() >= toMillis) return false
            generated++
            out += c
            return out.size < max
        }
        val interval = rule.interval.coerceAtLeast(1)
        var guard = 0
        when (rule.freq) {
            IcsFreq.WEEKLY -> {
                val days = rule.byDay.ifEmpty { listOf(first.dayOfWeek) }.sortedBy { it.value }
                var weekStart = first.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                loop@ while (guard++ < 5000) {
                    for (d in days) {
                        val date = weekStart.plusDays((d.value - 1).toLong())
                        if (!accept(at(date, first))) break@loop
                    }
                    weekStart = weekStart.plusWeeks(interval.toLong())
                }
            }
            IcsFreq.DAILY -> {
                var date = first.toLocalDate()
                while (guard++ < 20000) {
                    if (rule.byDay.isEmpty() || date.dayOfWeek in rule.byDay) {
                        if (!accept(at(date, first))) break
                    }
                    date = date.plusDays(interval.toLong())
                }
            }
            IcsFreq.MONTHLY -> {
                var i = 0L
                while (guard++ < 2000) {
                    val date = first.toLocalDate().plusMonths(i * interval)
                    if (date.dayOfMonth == first.dayOfMonth && !accept(at(date, first))) break
                    i++
                }
            }
            IcsFreq.YEARLY -> {
                var i = 0L
                while (guard++ < 200) {
                    if (!accept(at(first.toLocalDate().plusYears(i * interval), first))) break
                    i++
                }
            }
        }
        return out
    }

    private fun at(date: LocalDate, ref: ZonedDateTime): ZonedDateTime = ZonedDateTime.of(date, ref.toLocalTime(), ref.zone)

    // ---------------------------------------------------------------- lecture des lignes

    data class Property(val name: String, val params: Map<String, String>, val value: String)

    /** Déplie les lignes repliées (CRLF suivi d'un espace ou d'une tabulation). */
    fun unfold(text: String): List<String> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = ArrayList<String>(lines.size)
        for (l in lines) {
            if ((l.startsWith(" ") || l.startsWith("\t")) && out.isNotEmpty()) out[out.size - 1] = out.last() + l.substring(1)
            else out += l
        }
        return out
    }

    fun parseLine(line: String): Property? {
        var inQuotes = false
        var colon = -1
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') inQuotes = !inQuotes
            else if (c == ':' && !inQuotes) { colon = i; break }
        }
        if (colon <= 0) return null
        val head = line.substring(0, colon)
        val value = line.substring(colon + 1)
        val parts = splitOutsideQuotes(head, ';')
        val name = parts.first().trim().uppercase()
        val params = parts.drop(1).mapNotNull { p ->
            val eq = p.indexOf('=')
            if (eq <= 0) null else p.substring(0, eq).trim().uppercase() to p.substring(eq + 1).trim().removeSurrounding("\"")
        }.toMap()
        return Property(name, params, value)
    }

    private fun splitOutsideQuotes(s: String, sep: Char): List<String> {
        val out = mutableListOf<String>(); val sb = StringBuilder(); var q = false
        for (c in s) {
            when {
                c == '"' -> { q = !q; sb.append(c) }
                c == sep && !q -> { out += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
        }
        out += sb.toString()
        return out
    }

    fun unescape(v: String): String {
        val sb = StringBuilder(v.length)
        var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '\\' && i + 1 < v.length) {
                when (val n = v[i + 1]) {
                    'n', 'N' -> sb.append('\n')
                    ',', ';', '\\', ':' -> sb.append(n)
                    else -> { sb.append(c); sb.append(n) }
                }
                i += 2
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------- dates

    fun zoneFor(tzid: String?): ZoneId {
        if (tzid.isNullOrBlank()) return defaultZone
        return runCatching { ZoneId.of(tzid.trim()) }.getOrElse {
            // TZID non standard (Outlook : « Romance Standard Time », « (UTC+01:00) Bruxelles… »)
            val t = tzid.lowercase()
            if ("romance" in t || "paris" in t || "brussels" in t || "bruxelles" in t || "w. europe" in t || "+01:00" in t) ZoneId.of("Europe/Paris")
            else defaultZone
        }
    }

    fun parseTime(value: String, params: Map<String, String>): IcsTime? {
        val v = value.trim()
        val isDate = params["VALUE"].equals("DATE", true) || (v.length == 8 && v.all { it.isDigit() })
        return runCatching {
            if (isDate) {
                val d = LocalDate.parse(v.take(8), DATE)
                IcsTime(d.atStartOfDay(defaultZone), dateOnly = true)
            } else if (v.endsWith("Z", true)) {
                val ldt = LocalDateTime.parse(v.dropLast(1).take(15), DATE_TIME)
                // UTC → converti dans le fuseau local pour que les récurrences suivent l'heure locale
                IcsTime(ldt.atZone(ZoneOffset.UTC).withZoneSameInstant(defaultZone), dateOnly = false)
            } else {
                val ldt = LocalDateTime.parse(v.take(15), DATE_TIME)
                IcsTime(ldt.atZone(zoneFor(params["TZID"])), dateOnly = false)
            }
        }.getOrNull()
    }

    private fun parseUntil(v: String, startZone: ZoneId): Instant? = runCatching {
        when {
            v.length == 8 -> LocalDate.parse(v, DATE).atTime(LocalTime.MAX).atZone(startZone).toInstant()
            v.endsWith("Z", true) -> LocalDateTime.parse(v.dropLast(1).take(15), DATE_TIME).toInstant(ZoneOffset.UTC)
            else -> LocalDateTime.parse(v.take(15), DATE_TIME).atZone(startZone).toInstant()
        }
    }.getOrNull()

    fun parseRRule(value: String, startZone: ZoneId): IcsRRule? {
        val parts = value.split(';').mapNotNull { kv ->
            val eq = kv.indexOf('='); if (eq <= 0) null else kv.substring(0, eq).uppercase() to kv.substring(eq + 1)
        }.toMap()
        val freq = when (parts["FREQ"]?.uppercase()) {
            "DAILY" -> IcsFreq.DAILY; "WEEKLY" -> IcsFreq.WEEKLY; "MONTHLY" -> IcsFreq.MONTHLY; "YEARLY" -> IcsFreq.YEARLY
            else -> return null
        }
        val byDay = parts["BYDAY"]?.split(',')?.mapNotNull { d ->
            when (d.trim().takeLast(2).uppercase()) {
                "MO" -> DayOfWeek.MONDAY; "TU" -> DayOfWeek.TUESDAY; "WE" -> DayOfWeek.WEDNESDAY; "TH" -> DayOfWeek.THURSDAY
                "FR" -> DayOfWeek.FRIDAY; "SA" -> DayOfWeek.SATURDAY; "SU" -> DayOfWeek.SUNDAY; else -> null
            }
        } ?: emptyList()
        return IcsRRule(
            freq = freq,
            interval = parts["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
            count = parts["COUNT"]?.toIntOrNull(),
            until = parts["UNTIL"]?.let { parseUntil(it, startZone) },
            byDay = byDay,
        )
    }

    /** Durée ISO 8601 iCalendar : « PT1H30M », « P1D », « P1W », « -PT15M ». */
    fun parseDuration(v: String): Duration? {
        val m = Regex("^([+-])?P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?$").matchEntire(v.trim()) ?: return null
        val (sign, w, d, h, mi, s) = m.destructured
        val total = Duration.ofDays((w.toLongOrNull() ?: 0) * 7 + (d.toLongOrNull() ?: 0))
            .plusHours(h.toLongOrNull() ?: 0).plusMinutes(mi.toLongOrNull() ?: 0).plusSeconds(s.toLongOrNull() ?: 0)
        return if (sign == "-") total.negated() else total
    }

    private fun buildEvent(props: List<Property>): IcsEvent? {
        val p = props.groupBy { it.name }
        val startProp = p["DTSTART"]?.firstOrNull() ?: return null
        val start = parseTime(startProp.value, startProp.params) ?: return null
        val end = p["DTEND"]?.firstOrNull()?.let { parseTime(it.value, it.params) }
            ?: p["DURATION"]?.firstOrNull()?.let { parseDuration(it.value) }?.let { IcsTime(start.dateTime.plus(it), start.dateOnly) }
            ?: if (start.dateOnly) IcsTime(start.dateTime.plusDays(1), true) else start
        val exDates = p["EXDATE"].orEmpty().flatMap { ex ->
            ex.value.split(',').mapNotNull { parseTime(it, ex.params)?.millis }
        }.toSet()
        val recurrence = p["RECURRENCE-ID"]?.firstOrNull()?.let { parseTime(it.value, it.params)?.millis }
        val summary = p["SUMMARY"]?.firstOrNull()?.value?.let(::unescape)?.trim().orEmpty().ifEmpty { "(sans titre)" }
        val uid = p["UID"]?.firstOrNull()?.value?.trim().orEmpty().ifEmpty { "${summary}-${start.millis}" }
        return IcsEvent(
            uid = uid,
            summary = summary,
            location = p["LOCATION"]?.firstOrNull()?.value?.let(::unescape)?.trim()?.ifEmpty { null },
            description = p["DESCRIPTION"]?.firstOrNull()?.value?.let(::unescape)?.trim()?.ifEmpty { null },
            start = start,
            end = end,
            rrule = p["RRULE"]?.firstOrNull()?.value?.let { parseRRule(it, start.dateTime.zone) },
            exDates = exDates,
            recurrenceId = recurrence,
            cancelled = p["STATUS"]?.firstOrNull()?.value.equals("CANCELLED", true),
        )
    }

    companion object {
        private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")
        private val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    }
}
