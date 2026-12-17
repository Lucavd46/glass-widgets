package com.glass.widgets.feature.parcel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarrierTest {
    private fun first(n: String) = Carrier.detect(n).firstOrNull()

    @Test fun laPosteColissimo() {
        assertEquals(Carrier.LA_POSTE, first("6A12345678901"))
        assertEquals(Carrier.LA_POSTE, first(" 6a 1234 5678-901 ")) // espaces, tirets, minuscules
        assertEquals(Carrier.LA_POSTE, first("RR123456789FR"))
    }

    @Test fun otherCarriers() {
        assertEquals(Carrier.CHRONOPOST, first("XY123456789CN"))
        assertEquals(Carrier.UPS, first("1Z999AA10123456784"))
        assertEquals(Carrier.AMAZON, first("TBA123456789012"))
        assertEquals(Carrier.DHL, first("JJD0123456789012"))
        assertEquals(Carrier.DPD, first("12345678901234"))
        assertEquals(Carrier.MONDIAL_RELAY, first("12345678"))
        assertEquals(Carrier.COLIS_PRIVE, first("1234567890123456"))
    }

    @Test fun ambiguousNumbersListSeveralCandidates() {
        val c = Carrier.detect("123456789012") // 12 chiffres : FedEx
        assertTrue(Carrier.FEDEX in c)
    }

    @Test fun unknownOrTooShort() {
        assertTrue(Carrier.detect("123").isEmpty())
        assertTrue(Carrier.detect("").isEmpty())
        assertTrue(Carrier.detect("ABCDEFGHIJKLMNOPQRSTUVWXYZ").isEmpty())
    }

    @Test fun trackingPageIsEncodedAndOtherHasNone() {
        assertEquals("https://www.laposte.fr/outils/suivre-vos-envois?code=6A12345678901", Carrier.LA_POSTE.trackingPage("6a 12345678901"))
        assertEquals(null, Carrier.OTHER.trackingPage("X"))
        assertEquals(Carrier.OTHER, Carrier.fromName("INEXISTANT"))
    }

    @Test fun laPosteEventCodes() {
        assertEquals(ParcelStatus.DELIVERED, ParcelStatus.fromLaPosteCode("DI1"))
        assertEquals(ParcelStatus.READY_FOR_PICKUP, ParcelStatus.fromLaPosteCode("AG1"))
        assertEquals(ParcelStatus.OUT_FOR_DELIVERY, ParcelStatus.fromLaPosteCode("MD2"))
        assertEquals(ParcelStatus.INFO_RECEIVED, ParcelStatus.fromLaPosteCode("DR1"))
        assertEquals(ParcelStatus.IN_TRANSIT, ParcelStatus.fromLaPosteCode("ET1"))
        assertEquals(ParcelStatus.PROBLEM, ParcelStatus.fromLaPosteCode("ND1"))
        assertEquals(ParcelStatus.UNKNOWN, ParcelStatus.fromLaPosteCode(null))
    }
}
