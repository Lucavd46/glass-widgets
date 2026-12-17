package com.glass.widgets.feature.battery

import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.style.ProgressShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryLogicTest {
    private fun parse(level: Int = 50, status: Int = 3, plugged: Int = 0, temp: Int = 312, current: Int = -1, voltage: Int = -1) =
        BatteryLogic.parse(level, 100, status, plugged, temp, current, voltage)

    @Test fun percentHandlesScaleAndInvalidValues() {
        assertEquals(50, BatteryLogic.percent(25, 50))
        assertEquals(0, BatteryLogic.percent(-1, 100))
        assertEquals(0, BatteryLogic.percent(10, 0))
        assertEquals(100, BatteryLogic.percent(120, 100))
    }

    @Test fun lowThresholdIsInclusiveAndIgnoredWhileCharging() {
        assertTrue(BatteryLogic.isLow(20, 20, charging = false))
        assertFalse(BatteryLogic.isLow(21, 20, charging = false))
        assertFalse(BatteryLogic.isLow(5, 20, charging = true))
        assertTrue(BatteryLogic.isLow(15, 15, charging = false))
    }

    @Test fun thresholdIsClampedPerInstance() {
        assertEquals(BatteryOptions.MIN_THRESHOLD, BatteryOptions.from(mapOf(BatteryOptions.KEY_THRESHOLD to "1")).lowThreshold)
        assertEquals(BatteryOptions.MAX_THRESHOLD, BatteryOptions.from(mapOf(BatteryOptions.KEY_THRESHOLD to "99")).lowThreshold)
        assertEquals(20, BatteryOptions.from(mapOf(BatteryOptions.KEY_THRESHOLD to "abc")).lowThreshold)
        val o = BatteryOptions(lowThreshold = 35, shapeOverride = ProgressShape.HORIZONTAL, showAccessories = false)
        assertEquals(o, BatteryOptions.from(o.toSettings()))
        assertNull(BatteryOptions.from(BatteryOptions().toSettings()).shapeOverride)
    }

    @Test fun shapeFollowsStudioUnlessOverridden() {
        assertEquals(ProgressShape.CIRCULAR, BatteryOptions().shape(ProgressShape.CIRCULAR))
        assertEquals(ProgressShape.HORIZONTAL, BatteryOptions().shape(ProgressShape.HORIZONTAL))
        assertEquals(ProgressShape.HORIZONTAL, BatteryOptions(shapeOverride = ProgressShape.HORIZONTAL).shape(ProgressShape.CIRCULAR))
    }

    @Test fun parseStates() {
        val onBattery = parse()
        assertFalse(onBattery.charging); assertEquals(ChargeSource.NONE, onBattery.source); assertEquals("Sur batterie", BatteryLogic.statusLabel(onBattery))
        assertEquals(31.2f, onBattery.temperatureC!!, 0.001f)
        assertNull(onBattery.wattage)

        val fast = parse(status = BatteryLogic.STATUS_CHARGING, plugged = BatteryLogic.PLUGGED_AC, current = 3_000_000, voltage = 9_000_000)
        assertTrue(fast.charging); assertTrue(fast.fast)
        assertEquals(27f, fast.wattage!!, 0.01f)
        assertEquals("Charge rapide", BatteryLogic.statusLabel(fast))

        val slow = parse(status = BatteryLogic.STATUS_CHARGING, plugged = BatteryLogic.PLUGGED_USB, current = 500_000)
        assertFalse(slow.fast); assertEquals("En charge", BatteryLogic.statusLabel(slow))

        val wireless = parse(status = BatteryLogic.STATUS_CHARGING, plugged = BatteryLogic.PLUGGED_WIRELESS, current = 3_000_000, voltage = 9_000_000)
        assertFalse(wireless.fast); assertEquals("Charge sans fil", BatteryLogic.statusLabel(wireless))

        val full = parse(level = 100, status = BatteryLogic.STATUS_FULL, plugged = BatteryLogic.PLUGGED_AC)
        assertTrue(full.full); assertEquals("Chargée", BatteryLogic.statusLabel(full))

        assertNull(parse(temp = Int.MIN_VALUE).temperatureC)
    }

    @Test fun bluetoothLevels() {
        assertEquals(80, BatteryLogic.normalizeBluetoothLevel(80))
        assertNull(BatteryLogic.normalizeBluetoothLevel(-1))
        assertNull(BatteryLogic.normalizeBluetoothLevel(-100))
        assertNull(BatteryLogic.normalizeBluetoothLevel(null))
        assertEquals("niveau non exposé", BatteryLogic.accessoryLevelLabel(Accessory("Galaxy Buds2", "AA", null)))
        assertEquals("42 %", BatteryLogic.accessoryLevelLabel(Accessory("Watch", "BB", 42)))
    }

    @Test fun accessoryIcons() {
        assertEquals("🎧", BatteryLogic.accessoryIcon("Galaxy Buds2 Pro"))
        assertEquals("⌚", BatteryLogic.accessoryIcon("Galaxy Watch6"))
        assertEquals("🔊", BatteryLogic.accessoryIcon("JBL Flip 6"))
        assertEquals("🔵", BatteryLogic.accessoryIcon("Voiture"))
    }

    @Test fun layoutsPerSize() {
        assertEquals(BatteryLayout.TINY, BatteryLayout.of(WidgetSizeClass.S1x1))
        assertEquals(BatteryLayout.SMALL, BatteryLayout.of(WidgetSizeClass.S2x1))
        assertEquals(2, BatteryLayout.of(WidgetSizeClass.S2x2).maxAccessories)
        assertEquals(BatteryLayout.ROW, BatteryLayout.of(WidgetSizeClass.S4x1))
        assertEquals(BatteryLayout.WIDE, BatteryLayout.of(WidgetSizeClass.S4x2))
    }
}
