package com.glass.widgets.feature.memories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoriesLogicTest {
    private val hour = RotationInterval.HOUR1.millis

    @Test fun rotationVisitsPhotosInOrderAndWraps() {
        var s = MemoriesSettings(interval = RotationInterval.HOUR1)
        var now = 1_000_000L
        s = MemoriesRotation.tick(s, 3, now) // première exécution : initialise sans avancer
        assertEquals(0, s.index)
        assertEquals(now, s.lastRotate)
        val seen = mutableListOf<Int>()
        repeat(4) { now += hour; s = MemoriesRotation.tick(s, 3, now); seen += s.index }
        assertEquals(listOf(1, 2, 0, 1), seen)
    }

    @Test fun notDueBeforeIntervalButToleratesEarlyWorker() {
        val s = MemoriesSettings(interval = RotationInterval.HOUR1, index = 0, lastRotate = 10_000L)
        assertEquals(s, MemoriesRotation.tick(s, 5, 10_000L + hour / 2))
        assertEquals(1, MemoriesRotation.tick(s, 5, 10_000L + (hour * 0.95).toLong()).index)
        assertTrue(MemoriesRotation.isDue(10_000L, 5_000L, hour)) // horloge reculée
        assertFalse(MemoriesRotation.isDue(0L, 99_999_999L, hour))
    }

    @Test fun emptyAlbumIsHandled() {
        val s = MemoriesSettings(index = 4, lastRotate = 1L)
        assertNull(MemoriesRotation.normalize(4, 0))
        assertEquals(s, MemoriesRotation.tick(s, 0, 10 * hour))
        assertEquals(0, MemoriesRotation.step(3, 0, 1))
        assertTrue(MemoriesRotation.mosaicIndices(0, 0, 16).isEmpty())
    }

    @Test fun previousAndNextButtonsWrapBothWays() {
        assertEquals(4, MemoriesRotation.step(0, 5, -1))
        assertEquals(0, MemoriesRotation.step(4, 5, 1))
        assertEquals(2, MemoriesRotation.normalize(7, 5)) // indice périmé après suppression de photos
        assertEquals(3, MemoriesRotation.normalize(-2, 5))
    }

    @Test fun mosaicHasNoDuplicatesAndStartsAtCurrent() {
        assertEquals(listOf(2, 3, 4, 0, 1), MemoriesRotation.mosaicIndices(2, 5, 16))
        assertEquals((0 until 16).map { (it + 3) % 20 }, MemoriesRotation.mosaicIndices(3, 20, 16))
    }

    @Test fun settingsRoundTripAndInvalidValues() {
        val s = MemoriesSettings(albumId = 7, interval = RotationInterval.DAILY, format = PhotoFormat.MOSAIC, index = 3, lastRotate = 99)
        assertEquals(s, MemoriesSettings.from(s.toMap()))
        val bad = MemoriesSettings.from(mapOf(MemoriesSettings.KEY_ALBUM to "", MemoriesSettings.KEY_INTERVAL to "x",
            MemoriesSettings.KEY_FORMAT to "?", MemoriesSettings.KEY_INDEX to "-4"))
        assertNull(bad.albumId)
        assertEquals(RotationInterval.HOUR1, bad.interval)
        assertEquals(PhotoFormat.FULL, bad.format)
        assertEquals(0, bad.index)
    }

    @Test fun workerPeriodIsSmallestIntervalAtLeast15Min() {
        assertEquals(RotationInterval.MIN15.millis, MemoriesScheduler.periodFor(listOf(RotationInterval.DAILY, RotationInterval.MIN15)))
        assertEquals(RotationInterval.HOUR6.millis, MemoriesScheduler.periodFor(listOf(RotationInterval.DAILY, RotationInterval.HOUR6)))
        assertEquals(RotationInterval.HOUR1.millis, MemoriesScheduler.periodFor(emptyList()))
    }
}
