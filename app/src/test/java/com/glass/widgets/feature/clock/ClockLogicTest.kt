package com.glass.widgets.feature.clock

import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.weather.WeatherKind
import com.glass.widgets.core.weather.WeatherSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class ClockLogicTest {
    private val zone = ZoneId.of("Europe/Paris")
    private fun at(h: Int, m: Int = 0): Long = LocalDate.of(2026, 6, 21).atTime(LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()

    @Test fun optionsRoundTripAndDefaults() {
        val o = ClockOptions(showForecast = false, dynamicAppearance = true, hourFormat = HourFormat.H12)
        assertEquals(o, ClockOptions.from(o.toSettings()))
        assertEquals(ClockOptions(), ClockOptions.from(emptyMap()))
    }

    @Test fun invalidSettingsFallBackToDefaults() {
        val o = ClockOptions.from(mapOf(ClockOptions.KEY_FORECAST to "peut-être", ClockOptions.KEY_FORMAT to "H48"))
        assertTrue(o.showForecast)
        assertEquals(HourFormat.SYSTEM, o.hourFormat)
    }

    @Test fun layoutPerSize() {
        assertEquals(ClockLayout.COMPACT, ClockLayout.of(WidgetSizeClass.S2x1))
        assertEquals(ClockLayout.SQUARE, ClockLayout.of(WidgetSizeClass.S2x2))
        assertEquals(ClockLayout.WIDE, ClockLayout.of(WidgetSizeClass.S4x1))
        assertEquals(ClockLayout.WIDE_FORECAST, ClockLayout.of(WidgetSizeClass.S4x2))
        assertEquals(ClockLayout.FULL, ClockLayout.of(WidgetSizeClass.S4x4))
        // Petits formats : jamais de prévisions ; grands formats : selon l'option.
        assertEquals(0, ClockLayout.COMPACT.hourlyCount(ClockOptions()))
        assertEquals(5, ClockLayout.WIDE_FORECAST.hourlyCount(ClockOptions()))
        assertEquals(0, ClockLayout.FULL.dailyCount(ClockOptions(showForecast = false)))
        assertEquals(4, ClockLayout.FULL.dailyCount(ClockOptions()))
    }

    @Test fun temperatureFormat() {
        assertEquals("12°", ClockFormat.temperature(12.4))
        assertEquals("13°", ClockFormat.temperature(12.5))
        assertEquals("0°", ClockFormat.temperature(-0.4))
        assertEquals("-3°", ClockFormat.temperature(-3.2))
        assertEquals("4° / 15°", ClockFormat.minMax(3.6, 15.1))
    }

    @Test fun statusTextNeverInventsWeather() {
        assertEquals("Choisir une ville", ClockFormat.statusText(Loadable.NotConfigured))
        assertEquals("Météo indisponible", ClockFormat.statusText(Loadable.Error("x")))
        assertNull(ClockFormat.statusText(Loadable.Ready(snapshot(0), 0, false)))
    }

    @Test fun staleLabelShowsCacheTime() {
        assertEquals("Hors ligne · 14:05", ClockFormat.staleLabel(at(14, 5), zone))
    }

    @Test fun phaseWithoutSunTimesUsesFixedSlots() {
        assertEquals(DayPhase.DAWN, DynamicAppearance.phase(at(6), null, null, zone))
        assertEquals(DayPhase.DAY, DynamicAppearance.phase(at(12), null, null, zone))
        assertEquals(DayPhase.DUSK, DynamicAppearance.phase(at(19), null, null, zone))
        assertEquals(DayPhase.NIGHT, DynamicAppearance.phase(at(23), null, null, zone))
        assertEquals(DayPhase.NIGHT, DynamicAppearance.phase(at(2), null, null, zone))
    }

    @Test fun phaseUsesSunriseAndSunset() {
        val rise = at(5, 50); val set = at(21, 55)
        assertEquals(DayPhase.DAWN, DynamicAppearance.phase(at(6, 15), rise, set, zone))
        assertEquals(DayPhase.DAY, DynamicAppearance.phase(at(19), rise, set, zone)) // 19 h = jour en été (créneaux fixes diraient « soir »)
        assertEquals(DayPhase.DUSK, DynamicAppearance.phase(at(21, 30), rise, set, zone))
        assertEquals(DayPhase.NIGHT, DynamicAppearance.phase(at(23, 30), rise, set, zone))
        // Lever/coucher de la veille (cache) : seule l'heure du jour compte.
        val day = 24 * 3_600_000L
        assertEquals(DayPhase.DAY, DynamicAppearance.phase(at(13), rise - day, set - day, zone))
    }

    @Test fun weatherTintsTheGradient() {
        val clear = DynamicAppearance.colors(DayPhase.DAY, WeatherKind.CLEAR)
        val rain = DynamicAppearance.colors(DayPhase.DAY, WeatherKind.RAIN)
        assertNotEquals(clear, rain)
        assertEquals(DynamicAppearance.colors(DayPhase.DAY, null), clear)
        // La pluie assombrit le dégradé.
        assertTrue(ArgbColors.luminance(rain.first) < ArgbColors.luminance(clear.first))
    }

    @Test fun applyOnlyReplacesColors() {
        val base = WidgetStyle(transparency = 0.8f, cornerRadiusDp = 12f, useGradient = false)
        val s = DynamicAppearance.apply(base, DayPhase.NIGHT, WeatherKind.SNOW)
        assertTrue(s.useGradient)
        assertEquals(0.8f, s.transparency)
        assertEquals(12f, s.cornerRadiusDp)
        assertNotEquals(base.gradientStart, s.gradientStart)
        assertFalse(s.primaryColor == base.primaryColor)
    }

    @Test fun argbMixBounds() {
        assertEquals(0xFF000000, ArgbColors.mix(0xFF000000, 0xFFFFFFFF, 0f))
        assertEquals(0xFFFFFFFF, ArgbColors.mix(0xFF000000, 0xFFFFFFFF, 1f))
        assertEquals(0xFFFFFFFF, ArgbColors.mix(0xFF000000, 0xFFFFFFFF, 5f))
    }

    private fun snapshot(code: Int) = WeatherSnapshot("Nancy", 48.69, 6.18, 10.0, null, code, true, null, null, emptyList(), emptyList(), null, null, 0)
}
