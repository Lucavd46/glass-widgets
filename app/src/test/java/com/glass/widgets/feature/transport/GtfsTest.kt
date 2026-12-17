package com.glass.widgets.feature.transport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.StringReader
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Fixture : src/test/resources/w4/gtfs_mini (mini réseau fictif de TEST, jamais utilisé par l'app). */
class GtfsTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val dir = File(javaClass.classLoader!!.getResource("w4/gtfs_mini/stops.txt")!!.toURI()).parentFile!!
    private val files = GtfsFiles.directory(dir)

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, paris).toInstant().toEpochMilli()
    private fun local(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(paris).toLocalDateTime()

    private fun departures(now: Long, stopIds: Set<String>): List<Departure> {
        val times = GtfsParser.stopTimesFor(files, stopIds)
        val trips = GtfsParser.tripsFor(files, times.map { it.tripId }.toSet()).associateBy { it.tripId }
        val stops = mutableMapOf<String, String>(); GtfsParser.stops(files) { stops[it.stopId] = it.name }
        return DepartureCalculator.next(now, paris, times, trips, GtfsParser.routes(files).associateBy { it.routeId }, stops,
            GtfsParser.calendars(files), GtfsParser.calendarDates(files))
    }

    @Test fun csvReaderHandlesQuotesBomCrlfAndMultiline() {
        val csv = CsvReader(StringReader("\uFEFFa,b,c\r\n1,\"x, y\",\"il dit \"\"oui\"\"\"\r\n\r\n2,\"ligne\nsuivante\",\r\n"))
        assertEquals(listOf("a", "b", "c"), csv.header)
        val rows = mutableListOf<List<String?>>()
        csv.forEachRow { rows += listOf(it["a"], it["b"], it["c"]) }
        assertEquals(listOf("1", "x, y", "il dit \"oui\""), rows[0])
        assertEquals(listOf("2", "ligne\nsuivante", null), rows[1])
        assertEquals(2, rows.size)
    }

    @Test fun parsesStopsRoutesCalendarsAndTimezone() {
        val stops = mutableListOf<GtfsStop>(); GtfsParser.stops(files) { stops += it }
        assertEquals(6, stops.size)
        assertEquals("Faculté, Lettres", stops.single { it.stopId == "FAC" }.name)
        assertEquals("GARE", stops.single { it.stopId == "GARE_A" }.parentStation)
        assertEquals(1, stops.single { it.stopId == "GARE" }.locationType)
        assertEquals("Essey - Vandœuvre \"CHU\"", GtfsParser.routes(files).single { it.routeId == "T1" }.longName)
        assertEquals("Europe/Paris", GtfsParser.agencyTimezone(files))
        assertEquals(2, GtfsParser.calendars(files).size)
    }

    @Test fun timesAfterMidnight() {
        assertEquals(88_200, GtfsParser.parseTime("24:30:00"))
        assertEquals(8 * 3600 + 5 * 60, GtfsParser.parseTime(" 08:05:00 "))
        assertNull(GtfsParser.parseTime("8h05"))
    }

    @Test fun streamingKeepsOnlyFavoriteStopsAndBoardingAllowed() {
        val t = GtfsParser.stopTimesFor(files, setOf("GARE_A", "FAC"))
        assertEquals(setOf("T1_0800", "T1_NUIT"), t.map { it.tripId }.toSet())
        assertTrue(t.none { it.stopId == "FAC" }) // pickup_type=1 : pas de montée
        assertEquals(setOf("T1_0800"), GtfsParser.tripsFor(files, setOf("T1_0800")).map { it.tripId }.toSet())
        assertTrue(GtfsParser.stopTimesFor(files, emptySet()).isEmpty())
    }

    @Test fun activeServicesWithExceptions() {
        val cals = GtfsParser.calendars(files); val dates = GtfsParser.calendarDates(files)
        assertEquals(setOf("SEM"), DepartureCalculator.activeServices(LocalDate.of(2026, 3, 10), cals, dates))   // mardi
        assertEquals(setOf("WE"), DepartureCalculator.activeServices(LocalDate.of(2026, 3, 11), cals, dates))    // mercredi modifié
        assertEquals(setOf("WE"), DepartureCalculator.activeServices(LocalDate.of(2026, 3, 14), cals, dates))    // samedi
        assertTrue(DepartureCalculator.activeServices(LocalDate.of(2027, 3, 10), cals, dates).isEmpty())         // hors période
    }

    @Test fun nextDepartureOfTheDay() {
        val d = departures(at(2026, 3, 10, 7, 50), setOf("GARE_A", "GARE_B"))
        assertEquals(1, d.size)
        assertEquals("T1", d[0].line)
        assertEquals("Vandœuvre CHU", d[0].headsign)
        assertEquals(LocalDateTime.of(2026, 3, 10, 8, 0), local(d[0].millis))
        assertTrue(!d[0].realtime && d[0].isTram)
    }

    @Test fun departureTimeIsUsedNotArrival() {
        val d = departures(at(2026, 3, 12, 7, 55), setOf("STAN")).first()
        assertEquals(LocalDateTime.of(2026, 3, 12, 8, 6), local(d.millis))
    }

    @Test fun tripAt2430BelongsToPreviousServiceDay() {
        // mardi 23:50 → passage « 24:30:00 » du service de mardi = mercredi 00:30
        val evening = departures(at(2026, 3, 10, 23, 50), setOf("GARE_A")).single()
        assertEquals("T1_NUIT", evening.tripId)
        assertEquals(LocalDateTime.of(2026, 3, 11, 0, 30), local(evening.millis))
        assertEquals(20260310, evening.serviceDate)
        // mercredi 00:10 (service SEM supprimé ce jour-là) : le trajet de la veille passe encore
        val night = departures(at(2026, 3, 11, 0, 10), setOf("GARE_A")).single()
        assertEquals(LocalDateTime.of(2026, 3, 11, 0, 30), local(night.millis))
    }

    @Test fun serviceOfTheDayOnly() {
        assertTrue(departures(at(2026, 3, 10, 9, 0), setOf("STAN")).isEmpty())               // B2 ne roule que le week-end
        val wed = departures(at(2026, 3, 11, 9, 0), setOf("STAN"))                            // ajouté le 11/03
        assertEquals(listOf("2"), wed.map { it.line })
        assertEquals(LocalDateTime.of(2026, 3, 11, 10, 0), local(wed[0].millis))
    }

    @Test fun realtimeMergeDelayCancelAndPropagation() {
        val now = at(2026, 3, 10, 7, 50)
        val base = departures(now, setOf("GARE_A", "STAN"))
        val t1Gare = base.single { it.stopId == "GARE_A" }
        val t1Stan = base.single { it.stopId == "STAN" }
        val delayed = RealtimeMerger.apply(base, listOf(
            RtTripUpdate(null, "T1_0800", null, "20260310", false, null, null,
                listOf(RtStopTimeUpdate(1, null, null, null, 120, null, false))),
        ), now)
        assertEquals(t1Gare.scheduledMillis + 120_000, delayed.single { it.stopId == "GARE_A" }.millis)
        assertTrue(delayed.all { it.realtime })
        assertEquals(t1Stan.scheduledMillis + 120_000, delayed.single { it.stopId == "STAN" }.millis) // propagé
        val cancelled = RealtimeMerger.apply(base, listOf(RtTripUpdate(null, "T1_0800", null, null, true, null, null, emptyList())), now)
        assertTrue(cancelled.isEmpty())
        val otherDay = RealtimeMerger.apply(base, listOf(RtTripUpdate(null, "T1_0800", null, "20260309", false, 300, null, emptyList())), now)
        assertTrue(otherDay.none { it.realtime })
    }
}
