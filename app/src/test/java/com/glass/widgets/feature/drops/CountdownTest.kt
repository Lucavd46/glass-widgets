package com.glass.widgets.feature.drops

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class CountdownTest {
    private val zone = ZoneId.of("Europe/Paris")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) = LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()
    private val now = at(2027, 3, 10, 14, 0)

    @Test fun minutes() {
        val c = Countdown.of(at(2027, 3, 10, 14, 42), now, zone = zone)
        assertEquals("dans 42 min", c.label); assertEquals("00:42", c.compact); assertTrue(c.isToday)
    }

    @Test fun sameDayHours() {
        assertEquals("dans 6 h 30", Countdown.of(at(2027, 3, 10, 20, 30), now, zone = zone).label)
    }

    @Test fun tomorrowAndDays() {
        assertEquals("Demain", Countdown.of(at(2027, 3, 11, 9, 0), now, zone = zone).label)
        val c = Countdown.of(at(2027, 3, 13, 18, 0), now, zone = zone)
        assertEquals("J-3", c.label); assertEquals("3j 04h", c.compact); assertFalse(c.isToday)
    }

    @Test fun ongoingAndPast() {
        val ongoing = Countdown.of(at(2027, 3, 10, 13, 0), now, end = at(2027, 3, 10, 16, 0), zone = zone)
        assertEquals("En cours", ongoing.label); assertFalse(ongoing.isPast)
        val past = Countdown.of(at(2027, 3, 9, 13, 0), now, zone = zone, pastLabel = "Sorti")
        assertEquals("Sorti", past.label); assertTrue(past.isPast)
    }

    @Test fun nowLabel() {
        assertEquals("Maintenant", Countdown.of(now + 20_000, now, zone = zone).label)
    }
}
