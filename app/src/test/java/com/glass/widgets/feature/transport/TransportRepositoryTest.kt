package com.glass.widgets.feature.transport

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransportRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val paris = ZoneId.of("Europe/Paris")
    private var now = ZonedDateTime.of(2026, 3, 10, 7, 50, 0, 0, paris).toInstant().toEpochMilli()
    private var online = true
    private lateinit var db: TransportDatabase
    private lateinit var repo: TransportRepository
    private lateinit var server: MockWebServer

    private fun fixtureZip(): File {
        val dir = File(javaClass.classLoader!!.getResource("w4/gtfs_mini/stops.txt")!!.toURI()).parentFile!!
        val zip = tmp.newFile("gtfs.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            dir.listFiles()!!.forEach { f -> z.putNextEntry(ZipEntry("gtfs/" + f.name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
        }
        return zip
    }

    @Before fun setUp() {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(ctx, TransportDatabase::class.java).allowMainThreadQueries().build()
        server = MockWebServer().apply { start() }
        repo = TransportRepository(ctx, db.dao(), OkHttpClient(), dir = tmp.newFolder("transport"),
            prefs = ctx.getSharedPreferences("test_transport_" + System.nanoTime(), Context.MODE_PRIVATE),
            clock = { now }, isOnline = { online })
    }

    @After fun tearDown() { db.close(); runCatching { server.shutdown() } }

    @Test fun importFromUrlSearchFavoritesAndTheoreticalDepartures() = runTest {
        server.enqueue(MockResponse().setBody(Buffer().write(fixtureZip().readBytes())))
        val r = repo.importFromUrl(server.url("/gtfs.zip").toString())
        assertTrue(r.exceptionOrNull()?.message, r.isSuccess)
        assertEquals(6, repo.status().stopCount)
        assertTrue(db.dao().stopTimes(listOf("GARE_A")).isEmpty()) // aucun favori → aucun horaire stocké

        val gare = repo.search("gare").first()
        assertEquals("GARE", gare.stopId) // la station parente vient en premier
        assertEquals("FAC", repo.search("FACULTE").single().stopId) // insensible aux accents et à la casse
        assertTrue(repo.search("g").isEmpty())

        repo.addFavorite(gare)
        // seuls les passages des arrêts favoris (et quais enfants) sont gardés
        assertEquals(setOf("GARE_A"), db.dao().stopTimes(listOf("GARE_A", "GARE_B", "STAN", "OTHER")).map { it.stopId }.toSet())

        val res = repo.departures(5)
        assertFalse(res.realtimeUsed); assertNull(res.realtimeNote)
        val d = res.departures.single()
        assertEquals("T1", d.line); assertEquals("Nancy Gare", d.stopName); assertFalse(d.realtime)
        assertEquals(ZonedDateTime.of(2026, 3, 10, 8, 0, 0, 0, paris).toInstant().toEpochMilli(), d.millis)

        val items = repo.nextDepartures(3)
        assertEquals(1, items.size); assertFalse(items[0].realtime)

        repo.removeFavorite("GARE")
        assertTrue(repo.departures(5).departures.isEmpty())
    }

    @Test fun realtimeOptionalAndFallbacks() = runTest {
        assertTrue(repo.importFile(fixtureZip()).isSuccess)
        repo.addFavorite(repo.search("stanislas").single())
        now = ZonedDateTime.of(2026, 3, 12, 7, 55, 0, 0, paris).toInstant().toEpochMilli()

        // flux GTFS-RT : retard de 3 min sur T1_0800 au départ
        repo.setRealtimeUrl(server.url("/rt").toString())
        server.enqueue(MockResponse().setBody(Buffer().write(rtFeed())))
        val rt = repo.departures(5)
        assertTrue(rt.realtimeUsed)
        assertEquals(180, rt.departures.single().delaySeconds)
        assertTrue(rt.departures.single().realtime)

        server.enqueue(MockResponse().setResponseCode(503))
        val failed = repo.departures(5)
        assertFalse(failed.realtimeUsed)
        assertNotNull(failed.realtimeNote)
        assertFalse(failed.departures.single().realtime) // théorique conservé

        online = false
        assertTrue(repo.departures(5).realtimeNote!!.contains("Hors ligne"))
    }

    @Test fun invalidInputs() = runTest {
        assertTrue(repo.importFromUrl("pas une url").isFailure)
        online = false
        assertTrue(repo.importFromUrl("https://exemple.invalid/gtfs.zip").exceptionOrNull()!!.message!!.contains("Hors ligne"))
        val notZip = tmp.newFile("x.zip").apply { writeText("ceci n'est pas un zip") }
        assertTrue(repo.importFile(notZip).isFailure)
        assertNotNull(repo.status().lastError)
        assertTrue(repo.departures(3).departures.isEmpty())
    }

    /** TripUpdate T1_0800 (service 20260312), stop_sequence 2 : départ +180 s. */
    private fun rtFeed(): ByteArray {
        fun varint(v: Long): ByteArray { val o = java.io.ByteArrayOutputStream(); var x = v; while (true) { if (x and 0x7FL.inv() == 0L) { o.write(x.toInt()); break }; o.write(((x and 0x7F) or 0x80).toInt()); x = x ushr 7 }; return o.toByteArray() }
        fun ld(f: Int, b: ByteArray) = varint(((f shl 3) or 2).toLong()) + varint(b.size.toLong()) + b
        fun vi(f: Int, v: Long) = varint((f shl 3).toLong()) + varint(v)
        val trip = ld(1, "T1_0800".toByteArray()) + ld(3, "20260312".toByteArray())
        val stu = vi(1, 2) + ld(3, vi(1, 180))
        val tu = ld(1, trip) + ld(2, stu)
        return ld(1, vi(3, 1)) + ld(2, ld(1, "e".toByteArray()) + ld(3, tu))
    }
}
