package com.glass.widgets.feature.concert

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.util.CalendarEvent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ConcertTest {
    private lateinit var ctx: Context
    private lateinit var db: ConcertDatabase
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val scheduled = mutableListOf<ConcertEntity>()
    private val cancelled = mutableListOf<Long>()
    private var permission = false
    private var calendar = listOf<CalendarEvent>()

    private fun repo() = ConcertRepository(ctx, db, { now }, { permission }, { _, _ -> calendar }, { scheduled += it }, { cancelled += it })

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(ctx, ConcertDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    private fun cal(id: Long, title: String, start: Long, location: String? = null, desc: String? = null) =
        CalendarEvent(id, 1, title, start, start + 2 * hour, location, desc, false)

    @Test fun calendarPermissionRefusedIsExplicit() = runTest {
        permission = false
        assertEquals(CalendarCandidates.PermissionDenied, repo().calendarCandidates())
    }

    @Test fun calendarImportChoosesAndDeduplicates() = runTest {
        permission = true
        calendar = listOf(cal(10, "Concert : Ninho @ Zénith", now + 48 * hour, "Zénith de Nancy", "Billets https://billet.example/ninho"), cal(11, "Dentiste", now + 24 * hour))
        val r = repo()
        val cand = r.calendarCandidates() as CalendarCandidates.Events
        assertEquals(2, cand.events.size)
        assertTrue(cand.alreadyImported.isEmpty())
        // L'utilisateur ne choisit que le concert.
        assertEquals(1 to 0, r.importFromCalendar(cand.events.filter { it.eventId == 10L }))
        val c = r.upcoming().single()
        assertEquals("Ninho", c.artist)
        assertEquals(ConcertType.CONCERT, c.concertType)
        assertEquals("Zénith de Nancy", c.venue)
        assertEquals("https://billet.example/ninho", c.ticketUrl)
        assertEquals("CALENDRIER", c.source)
        // Ré-import : mise à jour, pas de doublon.
        assertEquals(0 to 1, r.importFromCalendar(cand.events.filter { it.eventId == 10L }))
        assertEquals(1, r.upcoming().size)
        assertEquals(setOf(ConcertMapping.calendarKey(calendar[0])), (r.calendarCandidates() as CalendarCandidates.Events).alreadyImported)
    }

    @Test fun saveValidatesAndSchedulesReminders() = runTest {
        val r = repo()
        val id = r.save(ConcertEntity(artist = " SDM ", startAt = now + 72 * hour, reminders = "1440,60,60,abc,-5"))
        val saved = r.get(id)!!
        assertEquals("SDM", saved.artist)
        assertEquals(listOf(60, 1440), saved.reminderMinutes)
        assertEquals(id, scheduled.last().id)
        val failure = runCatching { r.save(ConcertEntity(artist = "", title = " ", startAt = now)) }
        assertTrue(failure.isFailure)
        r.delete(id)
        assertTrue(id in cancelled)
        assertNull(r.get(id))
    }

    @Test fun upcomingKeepsOngoingAndDropsPast() = runTest {
        val r = repo()
        r.save(ConcertEntity(artist = "Passé", startAt = now - 10 * hour))
        r.save(ConcertEntity(artist = "En cours", startAt = now - hour, endAt = now + hour))
        r.save(ConcertEntity(artist = "Futur", startAt = now + hour))
        assertEquals(listOf("En cours", "Futur"), r.upcoming().map { it.artist })
    }

    @Test fun reminderTriggersSkipPast() {
        val c = ConcertEntity(id = 3, artist = "x", startAt = now + 90 * 60_000L, reminders = "30,120,1440")
        val t = ConcertMapping.triggerTimes(c, now)
        assertEquals(listOf(0 to now + 60 * 60_000L), t)
    }

    @Test fun mappingHeuristics() {
        assertEquals("Ninho", ConcertMapping.guessArtist("Concert - Ninho - Zénith"))
        assertEquals("Damso", ConcertMapping.guessArtist("Damso @ Accor Arena"))
        assertEquals(ConcertType.FESTIVAL, ConcertMapping.guessType("Festival Les Eurockéennes"))
        assertEquals(ConcertType.CLUB, ConcertMapping.guessType("Techno all night at Rex Club"))
        assertEquals(ConcertType.SOIREE, ConcertMapping.guessType("Soirée shatta"))
        assertEquals(ConcertType.AUTRE, ConcertMapping.guessType("Dentiste"))
        assertEquals("1 h", ConcertMapping.reminderLabel(60))
        assertEquals("3 h", ConcertMapping.reminderLabel(180))
    }

    @Test fun ticketFileOpensThroughFileProvider() {
        val dir = File(ctx.filesDir, ConcertRepository.TICKET_DIR).apply { mkdirs() }
        val f = File(dir, "billet.pdf").apply { writeText("%PDF-1.4") }
        val i = ConcertRepository.ticketIntent(ctx, ConcertEntity(artist = "x", startAt = now, ticketPath = f.absolutePath, ticketMime = "application/pdf"))
        assertNotNull(i)
        assertEquals("content", i!!.data!!.scheme)
        assertEquals(ctx.packageName + ".fileprovider", i.data!!.authority)
        assertEquals("application/pdf", i.type)
        assertTrue(i.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        // Fichier manquant → repli sur l'URL, sinon rien.
        val url = ConcertRepository.ticketIntent(ctx, ConcertEntity(artist = "x", startAt = now, ticketPath = "/nope.pdf", ticketUrl = "https://t.example"))
        assertEquals("https://t.example", url!!.data.toString())
        assertNull(ConcertRepository.ticketIntent(ctx, ConcertEntity(artist = "x", startAt = now)))
    }
}
