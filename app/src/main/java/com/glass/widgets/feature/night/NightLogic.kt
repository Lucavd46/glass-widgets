package com.glass.widgets.feature.night

import com.glass.widgets.core.contracts.DepartureItem
import com.glass.widgets.core.contracts.FavoriteContact
import com.glass.widgets.core.contracts.UpcomingEvent
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Appli musicale connue (détectée seulement si installée). */
data class MusicApp(val packageName: String, val label: String, val emoji: String)

/** Lien d'itinéraire : [packageName] null = n'importe quelle appli capable (geo:). */
data class RouteLink(val label: String, val uri: String, val packageName: String?, val mode: String)

enum class NightSection { MUSIC, EVENTS, ROUTE, CONTACTS, TRANSPORT }

data class NightState(
    val musicApps: List<MusicApp>,
    val events: List<UpcomingEvent>,
    val homeAddress: String?,
    val routes: List<RouteLink>,
    val contacts: List<FavoriteContact>,
    val departures: List<DepartureItem>,
    val calendarPermission: Boolean,
    val now: Long,
) {
    /** Sections affichées : une section vide est masquée. */
    val visibleSections: List<NightSection> get() = buildList {
        if (musicApps.isNotEmpty()) add(NightSection.MUSIC)
        if (events.isNotEmpty()) add(NightSection.EVENTS)
        if (routes.isNotEmpty()) add(NightSection.ROUTE)
        if (contacts.isNotEmpty()) add(NightSection.CONTACTS)
        if (departures.isNotEmpty()) add(NightSection.TRANSPORT)
    }

    /** Invitations à configurer (sections configurables par l'utilisateur encore vides). */
    val setupHints: List<String> get() = buildList {
        if (homeAddress.isNullOrBlank()) add("Indiquez votre adresse pour l'itinéraire de retour")
        if (contacts.isEmpty()) add("Ajoutez des contacts favoris à appeler en un geste")
    }

    val isEmpty: Boolean get() = visibleSections.isEmpty()
}

/** Logique pure de Night Mode (testable sur JVM). */
object NightLogic {
    val knownMusicApps: List<MusicApp> = listOf(
        MusicApp("com.spotify.music", "Spotify", "🟢"),
        MusicApp("deezer.android.app", "Deezer", "🎶"),
        MusicApp("com.google.android.apps.youtube.music", "YouTube Music", "▶️"),
        MusicApp("com.soundcloud.android", "SoundCloud", "☁️"),
        MusicApp("com.apple.android.music", "Apple Music", "🍎"),
        MusicApp("com.shazam.android", "Shazam", "🔎"),
        MusicApp("com.amazon.mp3", "Amazon Music", "🎧"),
        MusicApp("com.aspiro.tidal", "Tidal", "🌊"),
        MusicApp("com.qobuz.music", "Qobuz", "🎼"),
        MusicApp("com.sec.android.app.music", "Samsung Music", "🎵"),
    )

    const val PKG_GOOGLE_MAPS = "com.google.android.apps.maps"
    const val PKG_CITYMAPPER = "com.citymapper.app.release"

    fun installedMusicApps(isInstalled: (String) -> Boolean): List<MusicApp> = knownMusicApps.filter { runCatching { isInstalled(it.packageName) }.getOrDefault(false) }

    /**
     * Fenêtre « ce soir » : de 16 h aujourd'hui à 6 h le lendemain. Avant 6 h du matin, c'est la nuit en cours (veille 16 h → 6 h).
     */
    fun tonightWindow(now: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
        val zdt = Instant.ofEpochMilli(now).atZone(zone)
        val day = if (zdt.toLocalTime().isBefore(LocalTime.of(6, 0))) zdt.toLocalDate().minusDays(1) else zdt.toLocalDate()
        val start = day.atTime(16, 0).atZone(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atTime(6, 0).atZone(zone).toInstant().toEpochMilli()
        return start to end
    }

    /** Événements de ce soir non terminés, dédoublonnés (même titre et même début), triés par heure. */
    fun tonightEvents(events: List<UpcomingEvent>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<UpcomingEvent> {
        val (from, to) = tonightWindow(now, zone)
        return events
            .filter { e -> e.startMillis < to && (e.endMillis ?: (e.startMillis + 3 * 3_600_000L)) > now && (e.startMillis >= from || (e.endMillis ?: 0) > now) }
            .distinctBy { it.title.trim().lowercase() + "|" + it.startMillis / 60_000 }
            .sortedBy { it.startMillis }
    }

    private fun enc(s: String) = URLEncoder.encode(s.trim(), "UTF-8").replace("+", "%20")

    /** Itinéraires de retour selon les applis installées : Citymapper, Google Maps (transports + à pied), sinon geo:. */
    fun routes(address: String?, isInstalled: (String) -> Boolean): List<RouteLink> {
        if (address.isNullOrBlank()) return emptyList()
        val a = enc(address)
        val out = mutableListOf<RouteLink>()
        if (isInstalled(PKG_CITYMAPPER)) out += RouteLink("Citymapper", "https://citymapper.com/directions?endaddress=$a&endname=Maison", PKG_CITYMAPPER, "transports")
        if (isInstalled(PKG_GOOGLE_MAPS)) {
            out += RouteLink("Maps · transports", "https://www.google.com/maps/dir/?api=1&destination=$a&travelmode=transit", PKG_GOOGLE_MAPS, "transports")
            out += RouteLink("Maps · à pied", "https://www.google.com/maps/dir/?api=1&destination=$a&travelmode=walking", PKG_GOOGLE_MAPS, "à pied")
        }
        if (out.isEmpty()) out += RouteLink("Itinéraire", "geo:0,0?q=$a", null, "carte")
        return out
    }

    /** Contacts favoris : ceux des autres fonctionnalités + ceux choisis ici, sans doublon de numéro. */
    fun mergeContacts(shared: List<FavoriteContact>, own: List<FavoriteContact>): List<FavoriteContact> =
        (own + shared).filter { it.phone.isNotBlank() }.distinctBy { normalizePhone(it.phone) }

    fun normalizePhone(p: String): String = p.filter { it.isDigit() || it == '+' }.let { if (it.startsWith("+33")) "0" + it.drop(3) else it }

    fun departureLabel(d: DepartureItem): String = if (d.realtime) "temps réel" else "théorique"
}
