package com.glass.widgets.feature.parcel

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.util.Network
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LaPosteRepositoryTest {
    private lateinit var db: ParcelDatabase
    private lateinit var server: MockWebServer
    private var key: String? = "cle-de-test"
    private var online = true
    private lateinit var repo: ParcelRepository

    private val success = """
        {"lang":"fr_FR","scope":"open","returnCode":200,"idShip":"6A12345678901",
         "shipment":{"idShip":"6A12345678901","product":"colissimo","isFinal":false,"estimDate":"2026-03-12T00:00:00+01:00",
          "event":[
            {"code":"DR1","label":"Votre colis est annoncé","date":"2026-03-09T10:00:00+01:00"},
            {"code":"PC1","label":"Votre colis a été déposé","date":"2026-03-09T18:30:00+01:00"},
            {"code":"ET1","label":"Votre colis est en cours d'acheminement","date":"2026-03-10T06:12:00+01:00"}
          ]}}
    """.trimIndent()

    @Before fun setUp() {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(ctx, ParcelDatabase::class.java).allowMainThreadQueries().build()
        server = MockWebServer().apply { start() }
        val api = Network.retrofit(OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build(), server.url("/").toString()).create(LaPosteApi::class.java)
        repo = ParcelRepository(db.dao(), api, apiKey = { key }, isOnline = { online }, clock = { 1_773_100_000_000L })
    }

    @After fun tearDown() { db.close(); runCatching { server.shutdown() } }

    @Test fun successStoresHistoryAndSendsKey() = runTest {
        val id = repo.add("6A 1234 5678 901", Carrier.LA_POSTE, "Livre")
        server.enqueue(MockResponse().setBody(success).setHeader("Content-Type", "application/json"))
        val report = repo.refresh(id)
        assertTrue(report.outcome is TrackingOutcome.Success)
        assertTrue(report.changed)
        val req = server.takeRequest()
        assertEquals("/suivi/v2/idships/6A12345678901?lang=fr_FR", req.path)
        assertEquals("cle-de-test", req.getHeader("X-Okapi-Key"))
        val p = db.dao().get(id)!!
        assertEquals(ParcelStatus.IN_TRANSIT, p.parcelStatus)
        assertEquals("Votre colis est en cours d'acheminement", p.statusLabel)
        assertNotNull(p.estimatedDelivery)
        assertEquals(3, db.dao().events(id).size)

        // même réponse : pas de doublon dans l'historique, pas de changement
        server.enqueue(MockResponse().setBody(success))
        val again = repo.refresh(id)
        assertFalse(again.changed)
        assertEquals(3, db.dao().events(id).size)
    }

    @Test fun invalidKey401() = runTest {
        val id = repo.add("6A12345678901", Carrier.LA_POSTE, "")
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"code":"UNAUTHORIZED","message":"Invalid API key"}"""))
        val r = repo.refresh(id)
        assertEquals(TrackingOutcome.InvalidKey, r.outcome)
        assertTrue(db.dao().get(id)!!.lastError!!.contains("refusée"))
    }

    @Test fun notFound404() = runTest {
        val id = repo.add("6A12345678901", Carrier.LA_POSTE, "")
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"returnCode":104,"returnMessage":"Numéro de suivi introuvable"}"""))
        val r = repo.refresh(id).outcome
        assertTrue(r is TrackingOutcome.NotFound)
        assertEquals("Numéro de suivi introuvable", (r as TrackingOutcome.NotFound).message)
    }

    @Test fun offlineServerDown() = runTest {
        val id = repo.add("6A12345678901", Carrier.LA_POSTE, "")
        server.shutdown()
        assertEquals(TrackingOutcome.Offline, repo.refresh(id).outcome)
        assertEquals(ParcelStatus.UNKNOWN, db.dao().get(id)!!.parcelStatus)
    }

    @Test fun offlineNoNetworkSkipsCall() = runTest {
        online = false
        val id = repo.add("6A12345678901", Carrier.LA_POSTE, "")
        assertEquals(TrackingOutcome.Offline, repo.refresh(id).outcome)
        assertEquals(0, server.requestCount)
    }

    @Test fun noKeyAndUnsupportedCarrierAndManualMode() = runTest {
        key = null
        val id = repo.add("6A12345678901", Carrier.LA_POSTE, "")
        assertEquals(TrackingOutcome.NoKey, repo.refresh(id).outcome)
        val ups = repo.add("1Z999AA10123456784", Carrier.UPS, "Chaussures")
        assertEquals(TrackingOutcome.Unsupported, repo.refresh(ups).outcome)
        assertTrue(repo.addManualStatus(ups, ParcelStatus.DELIVERED, ""))
        val p = db.dao().get(ups)!!
        assertEquals(ParcelStatus.DELIVERED, p.parcelStatus)
        assertFalse(p.active)
        assertEquals(0, server.requestCount)
    }

    @Test fun mapperHandlesServerErrorsAndGarbage() {
        assertTrue(LaPosteMapper.map(500, null) is TrackingOutcome.Error)
        assertTrue(LaPosteMapper.map(429, "") is TrackingOutcome.Error)
        assertTrue(LaPosteMapper.map(200, "pas du json") is TrackingOutcome.Error)
        assertEquals(TrackingOutcome.InvalidKey, LaPosteMapper.map(403, null))
    }

    @Test(expected = IllegalArgumentException::class) fun tooShortNumberRejected() = runTest { repo.add("12", Carrier.OTHER, "") }
}
