package com.glass.widgets.feature.campus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class IcsParserTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val parser = IcsParser(paris)

    private fun ics(vararg events: String) =
        "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//ADE//FR\r\n" + events.joinToString("") + "END:VCALENDAR\r\n"

    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, paris).toInstant().toEpochMilli()
    private fun local(millis: Long): LocalDateTime = java.time.Instant.ofEpochMilli(millis).atZone(paris).toLocalDateTime()

    @Test fun utcTimeIsConvertedToLocal() {
        val e = parser.parse(ics("BEGIN:VEVENT\r\nUID:a\r\nDTSTART:20260310T080000Z\r\nDTEND:20260310T100000Z\r\nSUMMARY:Maths\r\nEND:VEVENT\r\n")).single()
        assertEquals(LocalDateTime.of(2026, 3, 10, 9, 0), local(e.start.millis)) // CET = UTC+1
        assertEquals(2 * 3_600_000L, e.durationMs)
        assertFalse(e.allDay)
    }

    @Test fun tzidAndOutlookTzid() {
        val list = parser.parse(ics(
            "BEGIN:VEVENT\r\nUID:a\r\nDTSTART;TZID=Europe/Paris:20260310T083000\r\nDTEND;TZID=Europe/Paris:20260310T100000\r\nSUMMARY:A\r\nEND:VEVENT\r\n",
            "BEGIN:VEVENT\r\nUID:b\r\nDTSTART;TZID=\"Romance Standard Time\":20260310T140000\r\nDURATION:PT1H30M\r\nSUMMARY:B\r\nEND:VEVENT\r\n",
            "BEGIN:VEVENT\r\nUID:c\r\nDTSTART;TZID=America/New_York:20260310T090000\r\nDURATION:PT1H\r\nSUMMARY:C\r\nEND:VEVENT\r\n",
        ))
        assertEquals(ms(2026, 3, 10, 8, 30), list[0].start.millis)
        assertEquals(ms(2026, 3, 10, 14, 0), list[1].start.millis)
        assertEquals(ms(2026, 3, 10, 15, 30), list[1].end.millis)
        assertEquals(ms(2026, 3, 10, 14, 0), list[2].start.millis) // 9 h New York (EDT, UTC-4) = 14 h Paris (CET)
    }

    @Test fun dateOnlyEventIsAllDay() {
        val e = parser.parse(ics("BEGIN:VEVENT\r\nUID:x\r\nDTSTART;VALUE=DATE:20260310\r\nSUMMARY:Vacances\r\nEND:VEVENT\r\n")).single()
        assertTrue(e.allDay)
        val occ = parser.expand(listOf(e), ms(2026, 3, 9, 0, 0), ms(2026, 3, 20, 0, 0)).single()
        assertEquals(ms(2026, 3, 10, 0, 0), occ.startMillis)
        assertEquals(ms(2026, 3, 11, 0, 0), occ.endMillis)
    }

    @Test fun foldedLinesAndEscapes() {
        val e = parser.parse(ics(
            "BEGIN:VEVENT\r\nUID:f\r\nDTSTART:20260310T080000Z\r\nDTEND:20260310T090000Z\r\n" +
                "SUMMARY:Algorithmique et \r\n structures de données\r\n" +
                "LOCATION:Bât. A\\, salle 101\\; RDC\r\n" +
                "DESCRIPTION:Groupe 2\\nProf : M. Martin\\\\TD\r\n" +
                "BEGIN:VALARM\r\nACTION:DISPLAY\r\nDESCRIPTION:ne doit pas écraser\r\nEND:VALARM\r\n" +
                "END:VEVENT\r\n"
        )).single()
        assertEquals("Algorithmique et structures de données", e.summary)
        assertEquals("Bât. A, salle 101; RDC", e.location)
        assertEquals("Groupe 2\nProf : M. Martin\\TD", e.description)
    }

    @Test fun weeklyByDayWithCount() {
        val e = parser.parse(ics("BEGIN:VEVENT\r\nUID:w\r\nDTSTART;TZID=Europe/Paris:20260309T100000\r\nDTEND;TZID=Europe/Paris:20260309T120000\r\n" +
            "RRULE:FREQ=WEEKLY;BYDAY=MO,WE;COUNT=4\r\nSUMMARY:TD\r\nEND:VEVENT\r\n"))
        val occ = parser.expand(e, ms(2026, 3, 1, 0, 0), ms(2026, 6, 1, 0, 0))
        assertEquals(listOf(9, 11, 16, 18), occ.map { local(it.startMillis).dayOfMonth })
        assertTrue(occ.all { local(it.startMillis).hour == 10 })
    }

    @Test fun weeklyIntervalUntilAcrossDst() {
        val e = parser.parse(ics("BEGIN:VEVENT\r\nUID:w2\r\nDTSTART;TZID=Europe/Paris:20260316T090000\r\nDTEND;TZID=Europe/Paris:20260316T100000\r\n" +
            "RRULE:FREQ=WEEKLY;INTERVAL=2;UNTIL=20260427T220000Z\r\nSUMMARY:CM\r\nEND:VEVENT\r\n"))
        val occ = parser.expand(e, ms(2026, 3, 1, 0, 0), ms(2026, 6, 1, 0, 0))
        assertEquals(listOf(LocalDate.of(2026, 3, 16), LocalDate.of(2026, 3, 30), LocalDate.of(2026, 4, 13), LocalDate.of(2026, 4, 27)),
            occ.map { local(it.startMillis).toLocalDate() })
        // l'heure locale reste 9 h après le passage à l'heure d'été (29 mars)
        assertTrue(occ.all { local(it.startMillis).hour == 9 })
    }

    @Test fun dailyIntervalUntilAndExdate() {
        val e = parser.parse(ics("BEGIN:VEVENT\r\nUID:d\r\nDTSTART:20260310T070000Z\r\nDTEND:20260310T080000Z\r\n" +
            "RRULE:FREQ=DAILY;INTERVAL=2;UNTIL=20260318T235959Z\r\nEXDATE:20260314T070000Z\r\nSUMMARY:Labo\r\nEND:VEVENT\r\n"))
        val occ = parser.expand(e, ms(2026, 3, 1, 0, 0), ms(2026, 4, 1, 0, 0))
        assertEquals(listOf(10, 12, 16, 18), occ.map { local(it.startMillis).dayOfMonth })
    }

    @Test fun exdateWithTzidAndList() {
        val e = parser.parse(ics("BEGIN:VEVENT\r\nUID:d2\r\nDTSTART;TZID=Europe/Paris:20260310T080000\r\nDTEND;TZID=Europe/Paris:20260310T090000\r\n" +
            "RRULE:FREQ=DAILY;COUNT=5\r\nEXDATE;TZID=Europe/Paris:20260311T080000,20260313T080000\r\nSUMMARY:X\r\nEND:VEVENT\r\n"))
        assertEquals(listOf(10, 12, 14), parser.expand(e, 0, ms(2027, 1, 1, 0, 0)).map { local(it.startMillis).dayOfMonth })
    }

    @Test fun recurrenceIdOverridesAndCancelledEvents() {
        val list = parser.parse(ics(
            "BEGIN:VEVENT\r\nUID:r\r\nDTSTART;TZID=Europe/Paris:20260310T080000\r\nDTEND;TZID=Europe/Paris:20260310T090000\r\nRRULE:FREQ=DAILY;COUNT=3\r\nSUMMARY:Cours\r\nEND:VEVENT\r\n",
            "BEGIN:VEVENT\r\nUID:r\r\nRECURRENCE-ID;TZID=Europe/Paris:20260311T080000\r\nDTSTART;TZID=Europe/Paris:20260311T140000\r\nDTEND;TZID=Europe/Paris:20260311T150000\r\nSUMMARY:Cours déplacé\r\nLOCATION:B12\r\nEND:VEVENT\r\n",
            "BEGIN:VEVENT\r\nUID:z\r\nDTSTART;TZID=Europe/Paris:20260310T100000\r\nDTEND;TZID=Europe/Paris:20260310T110000\r\nSTATUS:CANCELLED\r\nSUMMARY:Annulé\r\nEND:VEVENT\r\n",
        ))
        val occ = parser.expand(list, 0, ms(2027, 1, 1, 0, 0))
        assertEquals(3, occ.size)
        val moved = occ.single { it.summary == "Cours déplacé" }
        assertEquals(LocalDateTime.of(2026, 3, 11, 14, 0), local(moved.startMillis))
        assertEquals("B12", moved.location)
        assertTrue(occ.none { it.summary == "Annulé" })
    }

    @Test fun expandWindowFiltersOccurrences() {
        val e = parser.parse(ics("BEGIN:VEVENT\r\nUID:w\r\nDTSTART;TZID=Europe/Paris:20260302T100000\r\nDURATION:PT2H\r\nRRULE:FREQ=WEEKLY\r\nSUMMARY:TD\r\nEND:VEVENT\r\n"))
        val occ = parser.expand(e, ms(2026, 3, 16, 11, 0), ms(2026, 3, 31, 0, 0))
        // l'occurrence du 16 (10 h–12 h) est encore en cours à 11 h → incluse
        assertEquals(listOf(16, 23, 30), occ.map { local(it.startMillis).dayOfMonth })
    }

    @Test(expected = IcsParseException::class) fun notAnIcsFile() { parser.parse("<html>Erreur 404</html>") }

    @Test fun eventWithoutDtstartIsIgnoredAndNoSummaryHasPlaceholder() {
        val list = parser.parse(ics("BEGIN:VEVENT\r\nUID:a\r\nSUMMARY:Sans date\r\nEND:VEVENT\r\n", "BEGIN:VEVENT\r\nDTSTART:20260310T080000Z\r\nEND:VEVENT\r\n"))
        assertEquals(1, list.size)
        assertEquals("(sans titre)", list[0].summary)
        assertNull(list[0].location)
    }

    @Test fun durationParsing() {
        assertEquals(java.time.Duration.ofMinutes(90), parser.parseDuration("PT1H30M"))
        assertEquals(java.time.Duration.ofDays(8), parser.parseDuration("P1W1D"))
        assertNull(parser.parseDuration("n'importe quoi"))
    }

    @Test fun urlNormalization() {
        assertEquals("https://ade.univ-lorraine.fr/x.ics", CampusRepository.normalizeUrl(" webcal://ade.univ-lorraine.fr/x.ics "))
        assertNull(CampusRepository.normalizeUrl("ftp://exemple.org/a.ics"))
        assertNull(CampusRepository.normalizeUrl("pas une url"))
    }
}
