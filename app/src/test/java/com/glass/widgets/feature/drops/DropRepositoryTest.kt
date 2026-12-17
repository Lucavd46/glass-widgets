package com.glass.widgets.feature.drops

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.model.WidgetType
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DropRepositoryTest {
    private lateinit var db: DropDatabase
    private lateinit var repo: DropRepository
    private val scheduled = mutableListOf<Long>()
    private val cancelled = mutableListOf<Long>()
    private val now = 1_800_000_000_000L // 2027-01-15
    private val server = MockWebServer()

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, DropDatabase::class.java).allowMainThreadQueries().build()
        repo = DropRepository(ctx, db, ctx.getSharedPreferences("drops_${System.nanoTime()}", Context.MODE_PRIVATE), { OkHttpClient() }, { now },
            scheduler = { scheduled += it.id }, canceller = { cancelled += it })
    }

    @After fun tearDown() { db.close(); runCatching { server.shutdown() } }

    private fun ics(vararg events: String) = "BEGIN:VCALENDAR\r\n" + events.joinToString("") + "END:VCALENDAR\r\n"
    private fun ev(uid: String, start: String, summary: String) = "BEGIN:VEVENT\r\nUID:$uid\r\nDTSTART:$start\r\nSUMMARY:$summary\r\nEND:VEVENT\r\n"

    @Test fun manualSaveSchedulesAndDeleteCancels() = runTest {
        val id = repo.save(DropEntity(name = "  Samba OG ", brand = "Adidas", releaseAt = now + 86_400_000L))
        assertEquals(listOf(id), scheduled)
        assertEquals("Samba OG", repo.upcoming(5).single().name)
        repo.delete(id)
        assertEquals(listOf(id), cancelled)
        assertTrue(repo.upcoming(5).isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankNameRejected() = runTest { repo.save(DropEntity(name = " ", brand = "", releaseAt = now)) }

    @Test fun icsImportSkipsPastAndDeduplicates() = runTest {
        val text = ics(ev("a", "20300101T100000Z", "Jordan 4"), ev("b", "20200101T100000Z", "Vieille sortie"))
        val r1 = repo.importIcs(text)
        assertEquals(IcsImportReport(1, 0, 1), r1)
        val r2 = repo.importIcs(text)
        assertEquals(IcsImportReport(0, 1, 1), r2)
        assertEquals(1, repo.upcoming(10).size)
    }

    @Test fun favoriteBrandFilter() = runTest {
        repo.addBrand("Nike")
        repo.save(DropEntity(name = "Dunk", brand = "Nike", releaseAt = now + 1000_000))
        repo.save(DropEntity(name = "Samba", brand = "Adidas", releaseAt = now + 2000_000))
        assertEquals(2, repo.upcoming(10, favoritesOnly = false).size)
        assertEquals(listOf("Dunk"), repo.upcoming(10, favoritesOnly = true).map { it.name })
    }

    @Test fun icsImportFromUrlOfflineOrErrorIsReported() = runTest {
        server.enqueue(MockResponse().setBody(ics(ev("u1", "20300101T100000Z", "New Balance 990"))))
        server.enqueue(MockResponse().setResponseCode(500))
        server.start()
        val ok = repo.importIcsUrl(server.url("/cal.ics").toString())
        assertEquals(1, ok.added)
        val err = runCatching { repo.importIcsUrl(server.url("/cal.ics").toString()) }
        assertTrue(err.exceptionOrNull()!!.message!!.contains("500"))
        val bad = runCatching { repo.importIcsUrl("pas une url") }
        assertTrue(bad.isFailure)
        server.shutdown()
        val offline = runCatching { repo.importIcsUrl(server.url("/cal.ics").toString()) }
        assertTrue("hors ligne : erreur propre, pas de crash", offline.isFailure)
    }

    @Test fun notificationRefusedDegradesWithoutCrash() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(W3Reminders.canNotify(app))
        val i = Intent().putExtra(W3Reminders.EXTRA_TITLE, "t").putExtra(W3Reminders.EXTRA_TYPE, WidgetType.DROP_RADAR.id)
        assertFalse(W3Reminders.notify(app, i))
    }

    @Test fun reminderInPastIsNotScheduled() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertFalse(W3Reminders.schedule(app, 42, 1000L, WidgetType.DROP_RADAR, W3Reminders.CHANNEL_DROPS, "t", "x", now = 2000L))
        assertTrue(W3Reminders.schedule(app, 43, 5000L, WidgetType.DROP_RADAR, W3Reminders.CHANNEL_DROPS, "t", "x", now = 2000L))
        assertTrue(W3Reminders.isScheduled(app, 43))
        W3Reminders.cancel(app, 43)
        assertFalse(W3Reminders.isScheduled(app, 43))
    }
}
