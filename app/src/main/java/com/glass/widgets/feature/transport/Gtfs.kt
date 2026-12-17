package com.glass.widgets.feature.transport

import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.util.zip.ZipFile

/** Lecteur CSV en flux (RFC 4180) : guillemets, "" échappés, champs multi-lignes, BOM UTF-8, CRLF. */
class CsvReader(reader: Reader) {
    private val r = if (reader is BufferedReader) reader else BufferedReader(reader, 64 * 1024)
    val header: List<String>
    private val index: Map<String, Int>

    init {
        val h = readRecord() ?: emptyList()
        header = h.mapIndexed { i, s -> (if (i == 0) s.removePrefix("\uFEFF") else s).trim() }
        index = header.withIndex().associate { it.value to it.index }
    }

    fun col(name: String): Int = index[name] ?: -1

    fun readRecord(): List<String>? {
        val out = ArrayList<String>(12)
        val sb = StringBuilder()
        var inQuotes = false
        var any = false
        while (true) {
            val c = r.read()
            if (c == -1) {
                if (!any && sb.isEmpty() && out.isEmpty()) return null
                out += sb.toString(); return out
            }
            any = true
            val ch = c.toChar()
            if (inQuotes) {
                if (ch == '"') {
                    r.mark(1)
                    if (r.read() == '"'.code) sb.append('"') else { r.reset(); inQuotes = false }
                } else sb.append(ch)
            } else when (ch) {
                '"' -> inQuotes = true
                ',' -> { out += sb.toString(); sb.clear() }
                '\r' -> {}
                '\n' -> {
                    if (out.isEmpty() && sb.isEmpty()) { any = false; continue } // ligne vide
                    out += sb.toString(); return out
                }
                else -> sb.append(ch)
            }
        }
    }

    /** Itère sur les lignes : [Row.get] par nom de colonne. */
    inline fun forEachRow(block: (Row) -> Unit) {
        val row = Row(this)
        while (true) {
            val rec = readRecord() ?: break
            row.values = rec
            block(row)
        }
    }

    class Row(private val csv: CsvReader) {
        var values: List<String> = emptyList()
        operator fun get(name: String): String? {
            val i = csv.col(name)
            return if (i < 0 || i >= values.size) null else values[i].trim().ifEmpty { null }
        }
    }
}

/** Accès aux fichiers d'un flux GTFS (ZIP ou dossier). */
fun interface GtfsFiles {
    fun open(name: String): InputStream?

    companion object {
        fun zip(file: File): GtfsFiles {
            return GtfsFiles { name ->
                val zip = ZipFile(file)
                // certains flux placent les fichiers dans un sous-dossier
                val entry = zip.getEntry(name) ?: zip.entries().asSequence().firstOrNull { !it.isDirectory && it.name.substringAfterLast('/') == name }
                if (entry == null) { zip.close(); null } else object : java.io.FilterInputStream(zip.getInputStream(entry)) {
                    override fun close() { super.close(); zip.close() }
                }
            }
        }

        fun directory(dir: File) = GtfsFiles { name -> File(dir, name).takeIf { it.exists() }?.inputStream() }
    }
}

data class GtfsStop(val stopId: String, val name: String, val lat: Double?, val lon: Double?, val parentStation: String?, val locationType: Int)
data class GtfsRoute(val routeId: String, val shortName: String?, val longName: String?, val type: Int, val color: String?, val textColor: String?)
data class GtfsTrip(val tripId: String, val routeId: String, val serviceId: String, val headsign: String?, val directionId: Int?)
data class GtfsStopTime(val tripId: String, val stopId: String, val departureSecs: Int, val stopSequence: Int)
data class GtfsCalendar(val serviceId: String, val days: Int, val startDate: Int, val endDate: Int) {
    /** [dayIndex] 0 = lundi … 6 = dimanche. */
    fun runsOn(dayIndex: Int) = days and (1 shl dayIndex) != 0
}
data class GtfsCalendarDate(val serviceId: String, val date: Int, val exceptionType: Int)

/** Parsing GTFS en flux : on ne garde en mémoire que ce qui est nécessaire. */
object GtfsParser {
    private fun <T> read(files: GtfsFiles, name: String, block: (CsvReader) -> T): T? =
        files.open(name)?.use { block(CsvReader(InputStreamReader(it, Charsets.UTF_8))) }

    /** « 25:10:00 » → 90600 s (heures > 24 autorisées). */
    fun parseTime(s: String?): Int? {
        if (s.isNullOrBlank()) return null
        val p = s.trim().split(':')
        if (p.size != 3) return null
        val h = p[0].toIntOrNull() ?: return null; val m = p[1].toIntOrNull() ?: return null; val sec = p[2].toIntOrNull() ?: return null
        return h * 3600 + m * 60 + sec
    }

    fun agencyTimezone(files: GtfsFiles): String? = read(files, "agency.txt") { csv ->
        var tz: String? = null
        csv.forEachRow { if (tz == null) tz = it["agency_timezone"] }
        tz
    }

    fun stops(files: GtfsFiles, consumer: (GtfsStop) -> Unit) {
        read(files, "stops.txt") { csv ->
            csv.forEachRow { r ->
                val id = r["stop_id"] ?: return@forEachRow
                consumer(GtfsStop(id, r["stop_name"] ?: id, r["stop_lat"]?.toDoubleOrNull(), r["stop_lon"]?.toDoubleOrNull(),
                    r["parent_station"], r["location_type"]?.toIntOrNull() ?: 0))
            }
        } ?: throw GtfsException("stops.txt absent du flux GTFS")
    }

    fun routes(files: GtfsFiles): List<GtfsRoute> = read(files, "routes.txt") { csv ->
        val out = mutableListOf<GtfsRoute>()
        csv.forEachRow { r ->
            val id = r["route_id"] ?: return@forEachRow
            out += GtfsRoute(id, r["route_short_name"], r["route_long_name"], r["route_type"]?.toIntOrNull() ?: 3, r["route_color"], r["route_text_color"])
        }
        out
    } ?: throw GtfsException("routes.txt absent du flux GTFS")

    fun calendars(files: GtfsFiles): List<GtfsCalendar> = read(files, "calendar.txt") { csv ->
        val out = mutableListOf<GtfsCalendar>()
        val names = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
        csv.forEachRow { r ->
            val id = r["service_id"] ?: return@forEachRow
            var mask = 0
            names.forEachIndexed { i, n -> if (r[n] == "1") mask = mask or (1 shl i) }
            out += GtfsCalendar(id, mask, r["start_date"]?.toIntOrNull() ?: 0, r["end_date"]?.toIntOrNull() ?: 99991231)
        }
        out
    } ?: emptyList()

    fun calendarDates(files: GtfsFiles): List<GtfsCalendarDate> = read(files, "calendar_dates.txt") { csv ->
        val out = mutableListOf<GtfsCalendarDate>()
        csv.forEachRow { r ->
            val id = r["service_id"] ?: return@forEachRow
            val d = r["date"]?.toIntOrNull() ?: return@forEachRow
            out += GtfsCalendarDate(id, d, r["exception_type"]?.toIntOrNull() ?: return@forEachRow)
        }
        out
    } ?: emptyList()

    /** Lit stop_times.txt en flux et ne garde que les passages aux arrêts [stopIds] (montée autorisée). */
    fun stopTimesFor(files: GtfsFiles, stopIds: Set<String>): List<GtfsStopTime> {
        if (stopIds.isEmpty()) return emptyList()
        return read(files, "stop_times.txt") { csv ->
            val out = mutableListOf<GtfsStopTime>()
            val iStop = csv.col("stop_id")
            csv.forEachRow { r ->
                val sid = r.values.getOrNull(iStop)?.trim() ?: return@forEachRow
                if (sid !in stopIds) return@forEachRow
                if (r["pickup_type"] == "1") return@forEachRow
                val secs = parseTime(r["departure_time"]) ?: parseTime(r["arrival_time"]) ?: return@forEachRow
                out += GtfsStopTime(r["trip_id"] ?: return@forEachRow, sid, secs, r["stop_sequence"]?.toIntOrNull() ?: 0)
            }
            out
        } ?: throw GtfsException("stop_times.txt absent du flux GTFS")
    }

    fun tripsFor(files: GtfsFiles, tripIds: Set<String>): List<GtfsTrip> = read(files, "trips.txt") { csv ->
        val out = mutableListOf<GtfsTrip>()
        csv.forEachRow { r ->
            val id = r["trip_id"] ?: return@forEachRow
            if (id !in tripIds) return@forEachRow
            out += GtfsTrip(id, r["route_id"] ?: return@forEachRow, r["service_id"] ?: return@forEachRow, r["trip_headsign"], r["direction_id"]?.toIntOrNull())
        }
        out
    } ?: throw GtfsException("trips.txt absent du flux GTFS")
}

class GtfsException(message: String) : Exception(message)
