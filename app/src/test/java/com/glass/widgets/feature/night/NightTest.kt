package com.glass.widgets.feature.night

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.contracts.DepartureItem
import com.glass.widgets.core.contracts.FavoriteContact
import com.glass.widgets.core.contracts.UpcomingEvent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NightTest {
    private val zone = ZoneId.systemDefault()
    private fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2027, 3, d, h, m).atZone(zone).toInstant().toEpochMilli()
    private val now = at(10, 21)

    private fun prefs() = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("night_${System.nanoTime()}", Context.MODE_PRIVATE)

    @Test fun allSourcesEmptyHidesEverySection() = runTest {
        val repo = NightRepository(prefs(), isInstalled = { false }, concerts = { _, _ -> emptyList() }, sharedContacts = { emptyList() },
            departures = { emptyList() }, clock = { now })
        val s = repo.load()
        assertTrue(s.isEmpty)
        assertTrue(s.visibleSections.isEmpty())
        assertEquals(2, s.setupHints.size)
        assertFalse(s.calendarPermission)
    }

    @Test fun failingSourcesNeverCrash() = runTest {
        val repo = NightRepository(prefs(), isInstalled = { error("pm") }, concerts = { _, _ -> error("db") }, calendarPermission = { true },
            calendarEvents = { _, _ -> error("cal") }, sharedContacts = { error("x") }, departures = { error("net") }, clock = { now })
        assertTrue(repo.load().isEmpty)
    }

    @Test fun calendarPermissionRefusedOnlyUsesConcerts() = runTest {
        var calendarRead = false
        val repo = NightRepository(prefs(), isInstalled = { false },
            concerts = { _, _ -> listOf(UpcomingEvent("Ninho", at(10, 22), null, "Zénith", "Concert Radar")) },
            calendarPermission = { false }, calendarEvents = { _, _ -> calendarRead = true; emptyList() },
            sharedContacts = { emptyList() }, departures = { emptyList() }, clock = { now })
        val s = repo.load()
        assertFalse(calendarRead)
        assertEquals(listOf("Ninho"), s.events.map { it.title })
        assertEquals(listOf(NightSection.EVENTS), s.visibleSections)
    }

    @Test fun fullStateShowsSectionsAndRoutes() = runTest {
        val installed = setOf("com.spotify.music", "com.shazam.android", NightLogic.PKG_GOOGLE_MAPS)
        val repo = NightRepository(prefs(), isInstalled = { it in installed },
            concerts = { _, _ -> emptyList() }, calendarPermission = { true },
            calendarEvents = { _, _ -> listOf(UpcomingEvent("Soirée shatta", at(10, 23), at(11, 4), null, "Calendrier")) },
            sharedContacts = { listOf(FavoriteContact("Léa", "+33 6 12 34 56 78")) },
            departures = { listOf(DepartureItem("T1", "Gare", "Vandœuvre", at(10, 21, 12), realtime = false)) }, clock = { now })
        repo.homeAddress = "12 rue des Lilas, Nancy"
        // Ajouté à la liste propre (vide), puis fusionné avec le contact partagé de même numéro.
        assertTrue(repo.addContact(FavoriteContact("Léa bis", "0612345678")))
        val s = repo.load()
        assertEquals(listOf("Spotify", "Shazam"), s.musicApps.map { it.label })
        assertEquals(NightSection.entries.toList(), s.visibleSections)
        assertEquals(1, s.contacts.size) // doublon de numéro fusionné
        assertEquals(2, s.routes.size)
        assertTrue(s.routes.first().uri.contains("travelmode=transit"))
        assertTrue(s.routes.first().uri.contains("12%20rue%20des%20Lilas"))
        assertEquals("théorique", NightLogic.departureLabel(s.departures.first()))
    }

    @Test fun routesFallbackToGeo() {
        assertTrue(NightLogic.routes(null) { true }.isEmpty())
        val r = NightLogic.routes("Place Stanislas") { false }
        assertEquals(1, r.size)
        assertTrue(r.first().uri.startsWith("geo:0,0?q=Place%20Stanislas"))
        val c = NightLogic.routes("A") { it == NightLogic.PKG_CITYMAPPER }
        assertEquals(NightLogic.PKG_CITYMAPPER, c.single().packageName)
    }

    @Test fun tonightWindowAndFiltering() {
        val (from, to) = NightLogic.tonightWindow(now, zone)
        assertEquals(at(10, 16), from); assertEquals(at(11, 6), to)
        val (from2, _) = NightLogic.tonightWindow(at(11, 2), zone)
        assertEquals(at(10, 16), from2)
        val events = listOf(
            UpcomingEvent("Demain soir", at(11, 21), null, null, "x"),
            UpcomingEvent("Terminé", at(10, 17), at(10, 19), null, "x"),
            UpcomingEvent("Ce soir", at(10, 23), null, null, "Concert Radar"),
            UpcomingEvent("ce soir", at(10, 23), null, null, "Calendrier"),
            UpcomingEvent("En cours", at(10, 20), at(10, 23), null, "x"),
        )
        assertEquals(listOf("En cours", "Ce soir"), NightLogic.tonightEvents(events, now, zone).map { it.title })
    }

    @Test fun ownContactsPersistAndLimit() {
        val p = prefs()
        val repo = NightRepository(p, isInstalled = { false })
        assertTrue(repo.addContact(FavoriteContact("A", "0600000001")))
        assertFalse(repo.addContact(FavoriteContact("A2", "+33600000001")))
        assertFalse(repo.addContact(FavoriteContact("Vide", " ")))
        for (i in 2..6) repo.addContact(FavoriteContact("C$i", "060000000$i"))
        assertEquals(NightRepository.MAX_CONTACTS, NightRepository(p, isInstalled = { false }).ownContacts.size)
        assertFalse(repo.addContact(FavoriteContact("C7", "0600000007")))
        repo.removeContact(FavoriteContact("A", "0600000001"))
        assertEquals(5, repo.ownContacts.size)
    }
}
