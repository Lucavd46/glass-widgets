package com.glass.widgets.feature.drops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class IcsParserTest {
    private val paris = ZoneId.of("Europe/Paris")

    private val sample = """
        BEGIN:VCALENDAR
        VERSION:2.0
        PRODID:-//Test//FR
        BEGIN:VEVENT
        UID:drop-1@test
        DTSTART:20270115T080000Z
        DTEND:20270115T090000Z
        SUMMARY:Nike Dunk Low \, Panda 119€
        DESCRIPTION:Sortie SNKRS\nMarque: Nike\nhttps://example.com/dunk
        CATEGORIES:Sneakers,Nike
        BEGIN:VALARM
        ACTION:DISPLAY
        DESCRIPTION:Ne doit pas écraser la description
        END:VALARM
        END:VEVENT
        BEGIN:VEVENT
        UID:drop-2@test
        DTSTART;TZID=Europe/Paris:20270201T100000
        SUMMARY:Collection capsule hoodie
         très longue ligne pliée
        END:VEVENT
        BEGIN:VEVENT
        DTSTART;VALUE=DATE:20270310
        SUMMARY:Journée entière
        END:VEVENT
        BEGIN:VEVENT
        UID:no-date
        SUMMARY:Sans date
        END:VEVENT
        END:VCALENDAR
    """.trimIndent().replace("\n", "\r\n")

    @Test fun parsesEventsWithUtcTzidAndAllDay() {
        val events = IcsParser.parse(sample, paris)
        assertEquals(3, events.size)
        val e1 = events[0]
        assertEquals("drop-1@test", e1.uid)
        assertEquals("Nike Dunk Low , Panda 119€", e1.summary)
        assertEquals(LocalDateTime.of(2027, 1, 15, 8, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), e1.start)
        assertTrue(e1.description!!.contains("Marque: Nike"))
        assertTrue(e1.description!!.contains("\n"))
        assertEquals(listOf("Sneakers", "Nike"), e1.categories)

        val e2 = events[1]
        assertEquals("Collection capsule hoodietrès longue ligne pliée", e2.summary)
        assertEquals(LocalDateTime.of(2027, 2, 1, 10, 0).atZone(paris).toInstant().toEpochMilli(), e2.start)
        assertNull(e2.end)

        assertTrue(events[2].allDay)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonCalendar() { IcsParser.parse("<html>pas un calendrier</html>") }

    @Test fun emptyCalendarGivesNoEvents() {
        assertTrue(IcsParser.parse("BEGIN:VCALENDAR\nEND:VCALENDAR").isEmpty())
    }

    @Test fun invalidDateIsSkipped() {
        val txt = "BEGIN:VCALENDAR\nBEGIN:VEVENT\nDTSTART:pasunedate\nSUMMARY:x\nEND:VEVENT\nEND:VCALENDAR"
        assertTrue(IcsParser.parse(txt).isEmpty())
    }

    @Test fun mappingDetectsBrandPriceAndType() {
        val e = IcsParser.parse(sample, paris)[0]
        val d = DropMapping.fromIcs(e, listOf("Nike", "Adidas"), null)
        assertEquals("Nike", d.brand)
        assertEquals(11900L, d.priceCents)
        assertEquals(DropType.SNEAKERS, d.dropType)
        assertEquals("https://example.com/dunk", d.url)
        assertEquals("ics:drop-1@test", d.externalUid)
        assertEquals(DropType.VETEMENTS, DropMapping.type(IcsParser.parse(sample, paris)[1]))
    }

    @Test fun urlNormalization() {
        assertEquals("https://example.com/cal.ics", DropRepository.normalizeUrl("webcal://example.com/cal.ics"))
        assertNull(DropRepository.normalizeUrl("ftp://example.com"))
        assertNull(DropRepository.normalizeUrl("pas une url"))
    }
}
