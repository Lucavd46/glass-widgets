package com.glass.widgets.feature.dayprogress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ProgressCalcTest {
    private val paris = ZoneId.of("Europe/Paris")
    private fun at(s: String, zone: ZoneId = paris): ZonedDateTime = LocalDateTime.parse(s).atZone(zone)
    private val hour = 3_600_000L

    @Test fun midnightStartsANewDay() {
        val p = ProgressCalc.progress(PeriodKind.DAY, at("2026-12-17T00:00:00"))
        assertEquals(0f, p.fraction, 0f)
        assertEquals(24 * hour, p.remainingMs)
        assertEquals(at("2026-12-17T00:00:00"), p.start)
        assertEquals(at("2026-12-18T00:00:00"), p.end)
    }

    @Test fun justBeforeMidnightIsAlmostComplete() {
        val p = ProgressCalc.progress(PeriodKind.DAY, at("2026-12-17T23:59:59"))
        assertEquals(1000L, p.remainingMs)
        assertEquals(99, p.percent)
        assertTrue(p.fraction > 0.9998f && p.fraction < 1f)
    }

    @Test fun noonIsHalfDay() {
        assertEquals(0.5f, ProgressCalc.progress(PeriodKind.DAY, at("2026-12-17T12:00:00")).fraction, 1e-6f)
    }

    @Test fun weekRunsMondayToMondayAndRollsOverOnMonday() {
        val sunday = ProgressCalc.progress(PeriodKind.WEEK, at("2026-12-20T23:00:00")) // dimanche
        assertEquals(at("2026-12-14T00:00:00"), sunday.start)
        assertEquals(at("2026-12-21T00:00:00"), sunday.end)
        assertEquals(hour, sunday.remainingMs)
        val monday = ProgressCalc.progress(PeriodKind.WEEK, at("2026-12-21T00:00:00"))
        assertEquals(at("2026-12-21T00:00:00"), monday.start)
        assertEquals(0f, monday.fraction, 0f)
        assertEquals(7 * 24 * hour, monday.remainingMs)
    }

    @Test fun leapYearHas366DaysAndFebruary29() {
        val (s, e) = ProgressCalc.bounds(PeriodKind.YEAR, at("2028-03-01T10:00:00"))
        assertEquals(366L, Duration.between(s, e).toDays())
        // 2 juillet 2028 00:00 = 183 jours de calendrier sur 366, mais en durée réelle l'heure d'été (fin mars)
        // a retiré 1 h ; le changement d'octobre la rend → total exact 366 × 24 h.
        assertEquals((183 * 24 - 1).toFloat() / (366 * 24), ProgressCalc.progress(PeriodKind.YEAR, at("2028-07-02T00:00:00")).fraction, 1e-6f)
        // Sans changement d'heure (UTC) : exactement 50 %.
        assertEquals(0.5f, ProgressCalc.progress(PeriodKind.YEAR, at("2028-07-02T00:00:00", ZoneId.of("UTC"))).fraction, 1e-6f)
        val feb = ProgressCalc.bounds(PeriodKind.MONTH, at("2028-02-29T08:00:00"))
        assertEquals(29L, Duration.between(feb.first, feb.second).toDays())
        val (s27, e27) = ProgressCalc.bounds(PeriodKind.YEAR, at("2027-06-01T00:00:00"))
        assertEquals(365L, Duration.between(s27, e27).toDays())
    }

    @Test fun springForwardDayLasts23Hours() {
        // 29 mars 2026 : 02:00 → 03:00 à Paris.
        val p = ProgressCalc.progress(PeriodKind.DAY, at("2026-03-29T12:00:00"))
        assertEquals(23 * hour, Duration.between(p.start, p.end).toMillis())
        // 00:00 → 12:00 heure locale = 11 h réelles écoulées.
        assertEquals(11f / 23f, p.fraction, 1e-6f)
        assertEquals(12 * hour, p.remainingMs)
    }

    @Test fun fallBackDayLasts25Hours() {
        // 25 octobre 2026 : 03:00 → 02:00 à Paris.
        val p = ProgressCalc.progress(PeriodKind.DAY, at("2026-10-25T12:00:00"))
        assertEquals(25 * hour, Duration.between(p.start, p.end).toMillis())
        assertEquals(13f / 25f, p.fraction, 1e-6f)
        assertEquals(12 * hour, p.remainingMs)
    }

    @Test fun zoneWhereMidnightDoesNotExist() {
        // Santiago (Chili) : passage à l'heure d'été à minuit, le 6 septembre 2026 → la journée commence à 01:00.
        val zone = ZoneId.of("America/Santiago")
        val p = ProgressCalc.progress(PeriodKind.DAY, ZonedDateTime.of(LocalDateTime.parse("2026-09-06T12:00:00"), zone))
        assertEquals(23 * hour, Duration.between(p.start, p.end).toMillis())
        assertTrue(p.fraction in 0f..1f)
    }

    @Test fun monthBoundsAndDecemberRollover() {
        val (s, e) = ProgressCalc.bounds(PeriodKind.MONTH, at("2026-12-31T23:00:00"))
        assertEquals(at("2026-12-01T00:00:00"), s)
        assertEquals(at("2027-01-01T00:00:00"), e)
    }

    @Test fun remainingTextFormats() {
        assertEquals("45 min", ProgressCalc.remainingText(45 * 60_000L))
        assertEquals("5 h 07", ProgressCalc.remainingText(5 * hour + 7 * 60_000L))
        assertEquals("2 h", ProgressCalc.remainingText(2 * hour))
        assertEquals("3 j 4 h", ProgressCalc.remainingText(76 * hour))
        assertEquals("1 j", ProgressCalc.remainingText(24 * hour))
        assertEquals("0 min", ProgressCalc.remainingText(0))
    }

    @Test fun settingsRoundTripAndInvalidValues() {
        val s = DayProgressSettings(listOf(PeriodKind.YEAR, PeriodKind.DAY), CountdownSource.CUSTOM, 1234L, "Vacances", false)
        val back = DayProgressSettings.from(s.toMap())
        assertEquals(listOf(PeriodKind.DAY, PeriodKind.YEAR), back.periods)
        assertEquals(CountdownSource.CUSTOM, back.countdown)
        assertEquals(1234L, back.targetMillis)
        assertEquals("Vacances", back.targetLabel)
        assertEquals(false, back.showGoals)

        val bad = DayProgressSettings.from(mapOf(
            DayProgressSettings.KEY_PERIODS to "FOO,,BAR",
            DayProgressSettings.KEY_COUNTDOWN to "???",
            DayProgressSettings.KEY_TARGET to "abc",
            DayProgressSettings.KEY_GOALS to "peut-être",
        ))
        assertEquals(DayProgressSettings().periods, bad.periods)
        assertEquals(CountdownSource.NONE, bad.countdown)
        assertEquals(null, bad.targetMillis)
        assertEquals(true, bad.showGoals)
    }
}
