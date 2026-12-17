package com.glass.widgets.feature.campus

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CampusRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val paris = ZoneId.of("Europe/Paris")
    private val now = ZonedDateTime.of(2026, 3, 10, 7, 0, 0, 0, paris).toInstant().toEpochMilli()
    private lateinit var db: CampusDatabase
    private lateinit var server: MockWebServer
    private lateinit var repo: CampusRepository
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val ics = """
        BEGIN:VCALENDAR
        BEGIN:VEVENT
        UID:c1
        DTSTART;TZID=Europe/Paris:20260310T080000
        DTEND;TZID=Europe/Paris:20260310T100000
        RRULE:FREQ=WEEKLY;COUNT=10
        SUMMARY:Réseaux
        LOCATION:Amphi 8
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, CampusDatabase::class.java).allowMainThreadQueries().build()
        server = MockWebServer().apply { start() }
        repo = CampusRepository(context, db.dao(), OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build(),
            cacheDir = tmp.newFolder("campus"), clock = { now }, zone = paris)
    }

    @After fun tearDown() { db.close(); runCatching { server.shutdown() } }

    @Test fun subscribeThen404ThenOfflineKeepsCache() = runTest {
        server.enqueue(MockResponse().setBody(ics).setHeader("Content-Type", "text/calendar"))
        val (id, first) = repo.addUrlSource("L3", server.url("/edt.ics").toString())
        assertTrue(first is SyncResult.Success)
        assertEquals(10, (first as SyncResult.Success).events)
        val next = repo.nextCourses(2)
        assertEquals("Réseaux", next[0].title)
        assertEquals("Amphi 8", next[0].room)

        server.enqueue(MockResponse().setResponseCode(404))
        val r404 = repo.sync(id)
        assertTrue(r404 is SyncResult.Failure && r404.message.contains("404"))
        assertEquals(2, repo.nextCourses(2).size) // cache conservé
        assertNotNull(db.dao().source(id)!!.lastError)

        server.shutdown()
        val offline = repo.sync(id)
        assertTrue(offline is SyncResult.Failure && offline.message.contains("Hors ligne"))
        assertEquals("Réseaux", repo.nextCourses(1).single().title)
    }

    @Test fun invalidUrlAndInvalidFile() = runTest {
        val (id, r) = repo.addUrlSource("x", "ftp://serveur/edt.ics")
        assertEquals(-1L, id)
        assertTrue(r is SyncResult.Failure)
        assertTrue(repo.importText("pas un calendrier", "f") is SyncResult.Failure)
        assertTrue(db.dao().sources().isEmpty())
    }

    @Test fun calendarPermissionDeniedStillReturnsIcsCourses() = runTest {
        shadowOf(context as Application).denyPermissions(android.Manifest.permission.READ_CALENDAR)
        val r = CampusRepository(context, db.dao(), OkHttpClient(), cacheDir = tmp.newFolder("c2"), clock = { now }, zone = paris)
        r.setSelectedCalendars(setOf(1L, 2L))
        r.importText(ics, "Fichier")
        val list = r.nextCourses(3)
        assertEquals(3, list.size)
        assertTrue(list.all { it.title == "Réseaux" })
    }

    @Test fun homeworkReminderIsScheduledAndCancelled() = runTest {
        val due = now + 3 * 86_400_000L
        val id = repo.saveTask(CampusTaskEntity(title = "Rapport", dueMillis = due, remindMinutesBefore = 24 * 60))
        assertEquals(due - 86_400_000L, CampusReminders.triggerAt(db.dao().task(id)!!))
        val am = shadowOf(context.getSystemService(AlarmManager::class.java))
        assertEquals(due - 86_400_000L, am.nextScheduledAlarm!!.triggerAtTime)
        repo.deleteTask(id)
        assertNull(am.nextScheduledAlarm)
    }
}
