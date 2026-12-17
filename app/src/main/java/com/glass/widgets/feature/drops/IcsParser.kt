package com.glass.widgets.feature.drops

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class IcsEvent(
    val uid: String?,
    val summary: String,
    val description: String?,
    val location: String?,
    val url: String?,
    val start: Long,
    val end: Long?,
    val allDay: Boolean,
    val categories: List<String>,
)

/**
 * Lecteur iCalendar (RFC 5545) minimal en Kotlin pur : VEVENT, dépliage des lignes, échappements,
 * DTSTART/DTEND en UTC (Z), avec TZID, flottants (fuseau local) ou VALUE=DATE (journée entière).
 */
object IcsParser {
    private val dateTime = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val date = DateTimeFormatter.ofPattern("yyyyMMdd")

    /** @throws IllegalArgumentException si le contenu n'est pas un calendrier iCalendar. */
    fun parse(text: String, defaultZone: ZoneId = ZoneId.systemDefault()): List<IcsEvent> {
        require(text.contains("BEGIN:VCALENDAR", ignoreCase = true)) { "Ce fichier n'est pas un calendrier ICS (BEGIN:VCALENDAR absent)." }
        val lines = unfold(text)
        val out = mutableListOf<IcsEvent>()
        var props: MutableMap<String, Pair<Map<String, String>, String>>? = null
        var categories = mutableListOf<String>()
        var depth = 0 // ignore les VALARM imbriqués
        for (line in lines) {
            val upper = line.uppercase()
            when {
                upper == "BEGIN:VEVENT" -> { props = mutableMapOf(); categories = mutableListOf(); depth = 0 }
                upper.startsWith("BEGIN:") && props != null -> depth++
                upper.startsWith("END:") && props != null && upper != "END:VEVENT" -> depth--
                upper == "END:VEVENT" -> { props?.let { toEvent(it, categories, defaultZone)?.let(out::add) }; props = null }
                props != null && depth == 0 -> {
                    val (name, params, value) = splitProperty(line) ?: continue
                    if (name == "CATEGORIES") categories += value.split(',').map { unescape(it).trim() }.filter { it.isNotEmpty() }
                    else if (name !in props) props[name] = params to value
                }
            }
        }
        return out
    }

    private fun unfold(text: String): List<String> {
        val out = mutableListOf<String>()
        text.replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { raw ->
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && out.isNotEmpty()) out[out.size - 1] = out.last() + raw.substring(1)
            else if (raw.isNotBlank()) out += raw.trimEnd()
        }
        return out
    }

    private fun splitProperty(line: String): Triple<String, Map<String, String>, String>? {
        // Le premier ':' hors guillemets sépare nom+paramètres et valeur.
        var inQuotes = false
        var idx = -1
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') inQuotes = !inQuotes
            if (c == ':' && !inQuotes) { idx = i; break }
        }
        if (idx <= 0) return null
        val head = line.substring(0, idx).split(';')
        val params = head.drop(1).mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1].trim('"') } }.toMap()
        return Triple(head[0].uppercase(), params, line.substring(idx + 1))
    }

    fun unescape(v: String): String = v.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

    /** Convertit une valeur DTSTART/DTEND en epoch millis ; second = journée entière. */
    fun parseDate(value: String, params: Map<String, String>, defaultZone: ZoneId): Pair<Long, Boolean>? = runCatching {
        val v = value.trim()
        if (params["VALUE"]?.uppercase() == "DATE" || v.length == 8) {
            LocalDate.parse(v.take(8), date).atStartOfDay(defaultZone).toInstant().toEpochMilli() to true
        } else if (v.endsWith("Z")) {
            LocalDateTime.parse(v.dropLast(1).take(15), dateTime).toInstant(ZoneOffset.UTC).toEpochMilli() to false
        } else {
            val zone = params["TZID"]?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: defaultZone
            LocalDateTime.parse(v.take(15), dateTime).atZone(zone).toInstant().toEpochMilli() to false
        }
    }.getOrNull()

    private fun toEvent(p: Map<String, Pair<Map<String, String>, String>>, categories: List<String>, zone: ZoneId): IcsEvent? {
        val (sp, sv) = p["DTSTART"] ?: return null
        val (start, allDay) = parseDate(sv, sp, zone) ?: return null
        val end = p["DTEND"]?.let { (ep, ev) -> parseDate(ev, ep, zone)?.first }
        val summary = p["SUMMARY"]?.second?.let(::unescape)?.trim().orEmpty().ifBlank { return null }
        return IcsEvent(
            uid = p["UID"]?.second?.trim(),
            summary = summary,
            description = p["DESCRIPTION"]?.second?.let(::unescape)?.trim()?.ifBlank { null },
            location = p["LOCATION"]?.second?.let(::unescape)?.trim()?.ifBlank { null },
            url = p["URL"]?.second?.trim()?.ifBlank { null },
            start = start, end = end, allDay = allDay, categories = categories,
        )
    }
}
