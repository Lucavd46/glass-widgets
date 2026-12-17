package com.glass.widgets.feature.transport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** Encodeur protobuf minimal pour fabriquer des FeedMessage GTFS-RT de test. */
private class Pb {
    val out = ByteArrayOutputStream()
    fun varint(v: Long) { var x = v; while (true) { if (x and 0x7FL.inv() == 0L) { out.write(x.toInt()); return }; out.write(((x and 0x7F) or 0x80).toInt()); x = x ushr 7 } }
    fun tag(f: Int, w: Int) = varint(((f shl 3) or w).toLong())
    fun int(f: Int, v: Long) { tag(f, 0); varint(v) }
    fun str(f: Int, s: String) = bytes(f, s.toByteArray())
    fun bytes(f: Int, b: ByteArray) { tag(f, 2); varint(b.size.toLong()); out.write(b) }
    fun msg(f: Int, block: Pb.() -> Unit) = bytes(f, Pb().apply(block).out.toByteArray())
    fun fixed32(f: Int) { tag(f, 5); out.write(byteArrayOf(1, 2, 3, 4)) }
    fun bytes() = out.toByteArray()
}

class GtfsRtDecoderTest {
    private fun feed() = Pb().apply {
        msg(1) { str(1, "2.0"); int(3, 1_773_129_600) }
        msg(2) {
            str(1, "e1")
            msg(3) {
                msg(1) { str(1, "T1_0800"); str(3, "20260310"); str(5, "T1") }
                msg(2) { int(1, 1); msg(3) { int(1, 120) } }
                msg(2) { int(1, 2); str(4, "STAN"); msg(2) { int(1, -30L) }; msg(3) { int(2, 1_773_130_000) } }
                msg(2) { int(1, 3); int(5, 1) } // SKIPPED
                int(4, 1_773_129_500)
                fixed32(99) // champ inconnu ignoré
            }
        }
        msg(2) { str(1, "e2"); msg(3) { msg(1) { str(1, "ANNULE"); int(4, 3) } } }
        msg(2) { str(1, "e3"); int(2, 1); msg(3) { msg(1) { str(1, "SUPPRIME") } } } // is_deleted
        msg(2) { str(1, "alerte") } // entité sans TripUpdate (alerte, position…)
    }.bytes()

    @Test fun decodesTripUpdates() {
        val f = GtfsRtDecoder.decode(feed())
        assertEquals(1_773_129_600L, f.timestamp)
        assertEquals(2, f.tripUpdates.size)
        val u = f.tripUpdates[0]
        assertEquals("e1", u.entityId); assertEquals("T1_0800", u.tripId); assertEquals("20260310", u.startDate); assertEquals("T1", u.routeId)
        assertFalse(u.canceled)
        assertEquals(1_773_129_500L, u.timestamp)
        assertEquals(3, u.stopTimeUpdates.size)
        assertEquals(120, u.stopTimeUpdates[0].departureDelay)
        assertEquals(-30, u.stopTimeUpdates[1].arrivalDelay) // int32 négatif encodé sur 10 octets
        assertEquals(1_773_130_000L, u.stopTimeUpdates[1].departureTime)
        assertEquals("STAN", u.stopTimeUpdates[1].stopId)
        assertTrue(u.stopTimeUpdates[2].skipped)
        assertNull(u.stopTimeUpdates[2].departureDelay)
        assertTrue(f.tripUpdates[1].canceled)
    }

    @Test fun emptyFeed() {
        val f = GtfsRtDecoder.decode(ByteArray(0))
        assertNull(f.timestamp); assertTrue(f.tripUpdates.isEmpty())
    }

    @Test(expected = ProtobufException::class) fun truncatedFeedThrows() {
        val b = feed(); GtfsRtDecoder.decode(b.copyOf(b.size - 7))
    }

    @Test(expected = ProtobufException::class) fun garbageThrows() {
        GtfsRtDecoder.decode(byteArrayOf(0x0A, 0x7F, 0x01))
    }
}
