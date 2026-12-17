package com.glass.widgets.feature.night

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.ContactsContract
import com.glass.widgets.core.contracts.DepartureItem
import com.glass.widgets.core.contracts.FavoriteContact
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.contracts.UpcomingEvent
import com.glass.widgets.core.util.AppJson
import com.glass.widgets.core.util.CalendarReader
import kotlinx.serialization.Serializable

@Serializable
private data class StoredContact(val name: String, val phone: String)

/**
 * Night Mode : agrège des sources existantes (concerts, calendrier, transports, contacts) — aucune donnée propre
 * hormis l'adresse du domicile et les contacts choisis ici (SharedPreferences « w3_night »).
 */
class NightRepository(
    private val prefs: SharedPreferences,
    private val isInstalled: (String) -> Boolean,
    private val concerts: suspend (Int, Int) -> List<UpcomingEvent> = { l, h -> FeatureRegistry.concerts.upcoming(l, h) },
    private val calendarPermission: () -> Boolean = { false },
    private val calendarEvents: (Long, Long) -> List<UpcomingEvent> = { _, _ -> emptyList() },
    private val sharedContacts: suspend () -> List<FavoriteContact> = { FeatureRegistry.contacts.favorites() },
    private val departures: suspend (Int) -> List<DepartureItem> = { FeatureRegistry.transport.nextDepartures(it) },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    var homeAddress: String?
        get() = prefs.getString("home", null)?.ifBlank { null }
        set(v) { prefs.edit().putString("home", v?.trim()?.take(200)).apply() }

    var ownContacts: List<FavoriteContact>
        get() = runCatching { AppJson.decodeFromString<List<StoredContact>>(prefs.getString("contacts", "[]") ?: "[]") }.getOrDefault(emptyList())
            .map { FavoriteContact(it.name, it.phone) }
        set(v) { prefs.edit().putString("contacts", AppJson.encodeToString(v.take(MAX_CONTACTS).map { StoredContact(it.name, it.phone) })).apply() }

    fun addContact(c: FavoriteContact): Boolean {
        val list = ownContacts
        if (c.phone.isBlank() || list.any { NightLogic.normalizePhone(it.phone) == NightLogic.normalizePhone(c.phone) } || list.size >= MAX_CONTACTS) return false
        ownContacts = list + c
        return true
    }

    fun removeContact(c: FavoriteContact) { ownContacts = ownContacts.filterNot { it.phone == c.phone && it.name == c.name } }

    /** Chaque source est isolée : une source en échec devient une section vide, jamais un plantage. */
    suspend fun load(): NightState {
        val now = clock()
        val (from, to) = NightLogic.tonightWindow(now)
        val hoursLeft = ((to - now) / 3_600_000L).toInt().coerceAtLeast(1)
        val fromConcerts = runCatching { concerts(6, hoursLeft) }.getOrDefault(emptyList())
        val perm = runCatching { calendarPermission() }.getOrDefault(false)
        val fromCalendar = if (perm) runCatching { calendarEvents(from, to) }.getOrDefault(emptyList()) else emptyList()
        return NightState(
            musicApps = NightLogic.installedMusicApps(isInstalled),
            events = NightLogic.tonightEvents(fromConcerts + fromCalendar, now).take(4),
            homeAddress = homeAddress,
            routes = NightLogic.routes(homeAddress, isInstalled),
            contacts = NightLogic.mergeContacts(runCatching { sharedContacts() }.getOrDefault(emptyList()), ownContacts).take(MAX_CONTACTS),
            departures = runCatching { departures(3) }.getOrDefault(emptyList()),
            calendarPermission = perm,
            now = now,
        )
    }

    companion object {
        const val MAX_CONTACTS = 6

        fun get(context: Context): NightRepository {
            val app = context.applicationContext
            return NightRepository(
                prefs = app.getSharedPreferences("w3_night", Context.MODE_PRIVATE),
                isInstalled = { pkg -> isPackageInstalled(app, pkg) },
                calendarPermission = { CalendarReader.hasPermission(app) },
                calendarEvents = { from, to ->
                    CalendarReader.events(app, from, to).filter { !it.allDay }.map {
                        UpcomingEvent(it.title, it.startMillis, it.endMillis, it.location, "Calendrier")
                    }
                },
            )
        }

        fun isPackageInstalled(context: Context, pkg: String): Boolean =
            runCatching { context.packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)

        fun launchIntent(context: Context, pkg: String): Intent? =
            context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun routeIntent(r: RouteLink): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse(r.uri)).apply { r.packageName?.let { setPackage(it) } }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun dialIntent(phone: String): Intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Lit le contact renvoyé par ACTION_PICK (Phone.CONTENT_URI) : l'URI porte une autorisation temporaire, pas besoin de READ_CONTACTS. */
        fun readPickedContact(context: Context, uri: Uri): FavoriteContact? = runCatching {
            context.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)
                ?.use { c -> if (c.moveToFirst()) FavoriteContact(c.getString(0) ?: c.getString(1), c.getString(1) ?: return@use null) else null }
        }.getOrNull()
    }
}
