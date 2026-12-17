package com.glass.widgets.feature.transport

import android.content.Context
import android.content.SharedPreferences
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.contracts.DepartureItem
import com.glass.widgets.core.contracts.TransportSource
import com.glass.widgets.core.util.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.time.ZoneId
import java.util.concurrent.TimeUnit

data class TransportStatus(
    val gtfsUrl: String,
    val realtimeUrl: String,
    val importedAt: Long?,
    val stopCount: Int,
    val lastError: String?,
    val hasFeedFile: Boolean,
)

/** Résultat de la recherche des prochains passages. */
data class DeparturesResult(
    val departures: List<Departure>,
    /** null = temps réel non configuré ; sinon message d'état (« Temps réel indisponible… »). */
    val realtimeNote: String?,
    val realtimeUsed: Boolean,
)

class TransportRepository(
    private val context: Context,
    val dao: TransportDao,
    private val http: OkHttpClient,
    private val dir: File = File(context.filesDir, "transport"),
    private val prefs: SharedPreferences = context.getSharedPreferences("w4_transport", Context.MODE_PRIVATE),
    private val clock: () -> Long = System::currentTimeMillis,
    private val isOnline: () -> Boolean = { Network.isOnline(context) },
) : TransportSource {

    private val feedFile get() = File(dir, "gtfs.zip")

    suspend fun status(): TransportStatus = TransportStatus(
        gtfsUrl = prefs.getString(K_URL, DEFAULT_GTFS_URL) ?: "",
        realtimeUrl = prefs.getString(K_RT, "") ?: "",
        importedAt = prefs.getLong(K_IMPORTED, 0).takeIf { it > 0 },
        stopCount = dao.stopCount(),
        lastError = prefs.getString(K_ERROR, null),
        hasFeedFile = feedFile.exists(),
    )

    fun setRealtimeUrl(url: String) { prefs.edit().putString(K_RT, url.trim()).apply() }
    private fun zone(): ZoneId = runCatching { ZoneId.of(prefs.getString(K_TZ, null) ?: "Europe/Paris") }.getOrDefault(ZoneId.of("Europe/Paris"))

    /** Télécharge le ZIP GTFS puis l'indexe. */
    suspend fun importFromUrl(url: String, progress: (String) -> Unit = {}): Result<Int> = withContext(Dispatchers.IO) {
        val u = url.trim()
        if (!(u.startsWith("https://", true) || u.startsWith("http://", true))) return@withContext Result.failure(IllegalArgumentException("Adresse invalide (https:// attendu)."))
        prefs.edit().putString(K_URL, u).apply()
        if (!isOnline()) return@withContext fail("Hors ligne : impossible de télécharger les horaires.")
        progress("Téléchargement…")
        dir.mkdirs()
        val part = File(dir, "gtfs.zip.part")
        try {
            val client = http.newBuilder().readTimeout(2, TimeUnit.MINUTES).build()
            client.newCall(Request.Builder().url(u).build()).execute().use { r ->
                if (!r.isSuccessful) return@withContext fail("Le serveur a répondu ${r.code}.")
                val body = r.body ?: return@withContext fail("Réponse vide.")
                part.outputStream().use { out -> body.byteStream().copyTo(out) }
            }
        } catch (e: IOException) {
            part.delete(); return@withContext fail("Téléchargement interrompu : ${e.message ?: "erreur réseau"}")
        }
        importFile(part, progress)
    }

    /** Indexe un ZIP GTFS local (copié ensuite comme flux courant). */
    suspend fun importFile(zip: File, progress: (String) -> Unit = {}): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val files = GtfsFiles.zip(zip)
            progress("Lecture des arrêts…")
            val stops = ArrayList<StopEntity>()
            GtfsParser.stops(files) { s ->
                stops += StopEntity(s.stopId, s.name, TransportDatabase.searchKey(s.name), s.lat, s.lon, s.parentStation, s.locationType)
            }
            val routes = GtfsParser.routes(files).map { RouteEntity(it.routeId, it.shortName, it.longName, it.type, it.color, it.textColor) }
            val cals = GtfsParser.calendars(files).map { CalendarEntity(it.serviceId, it.days, it.startDate, it.endDate) }
            val dates = GtfsParser.calendarDates(files).map { CalendarDateEntity(it.serviceId, it.date, it.exceptionType) }
            if (cals.isEmpty() && dates.isEmpty()) throw GtfsException("Ni calendar.txt ni calendar_dates.txt : flux incomplet.")
            val tz = GtfsParser.agencyTimezone(files)
            dao.replaceBase(stops, routes, cals, dates)
            if (zip != feedFile) { feedFile.delete(); if (!zip.renameTo(feedFile)) { zip.copyTo(feedFile, overwrite = true); zip.delete() } }
            prefs.edit().putLong(K_IMPORTED, clock()).putString(K_TZ, tz).remove(K_ERROR).apply()
            progress("Horaires des arrêts favoris…")
            rebuildFavoriteTimes()
            Result.success(stops.size)
        } catch (e: Exception) {
            fail(when (e) { is GtfsException -> e.message!!; is java.util.zip.ZipException -> "Le fichier téléchargé n'est pas un ZIP GTFS valide."; else -> e.message ?: "Erreur d'import" })
        }
    }

    private fun <T> fail(msg: String): Result<T> { prefs.edit().putString(K_ERROR, msg).apply(); return Result.failure(IOException(msg)) }

    /** Ne garde en base que les passages des arrêts favoris (mémoire et stockage limités). */
    suspend fun rebuildFavoriteTimes() = withContext(Dispatchers.IO) {
        val favIds = dao.favorites().map { it.stopId }
        if (favIds.isEmpty() || !feedFile.exists()) { dao.replaceTimes(emptyList(), emptyList()); return@withContext }
        val ids = (favIds + dao.childIds(favIds)).toSet()
        val files = GtfsFiles.zip(feedFile)
        val times = GtfsParser.stopTimesFor(files, ids)
        val trips = GtfsParser.tripsFor(files, times.map { it.tripId }.toSet())
        dao.replaceTimes(
            times.map { StopTimeEntity(tripId = it.tripId, stopId = it.stopId, departureSecs = it.departureSecs, stopSequence = it.stopSequence) },
            trips.map { TripEntity(it.tripId, it.routeId, it.serviceId, it.headsign, it.directionId) },
        )
    }

    suspend fun search(q: String): List<StopEntity> = if (q.trim().length < 2) emptyList() else dao.search(TransportDatabase.searchKey(q))

    suspend fun addFavorite(stop: StopEntity) { dao.addFavorite(FavoriteStopEntity(stop.stopId, stop.name, clock())); rebuildFavoriteTimes() }
    suspend fun removeFavorite(stopId: String) { dao.removeFavorite(stopId); rebuildFavoriteTimes() }

    /** Passages théoriques + temps réel facultatif. */
    suspend fun departures(limit: Int, withRealtime: Boolean = true): DeparturesResult = withContext(Dispatchers.IO) {
        val favs = dao.favorites()
        if (favs.isEmpty()) return@withContext DeparturesResult(emptyList(), null, false)
        val favIds = favs.map { it.stopId }
        val ids = favIds + dao.childIds(favIds)
        val names = dao.stops(ids).associate { s -> s.stopId to (favs.firstOrNull { it.stopId == s.stopId }?.name ?: s.name) }
        val parentName = dao.stops(ids).associate { it.stopId to (it.parentStation?.let { p -> favs.firstOrNull { f -> f.stopId == p }?.name } ?: names[it.stopId] ?: it.name) }
        val now = clock()
        val theoretical = DepartureCalculator.next(
            now, zone(),
            dao.stopTimes(ids).map { GtfsStopTime(it.tripId, it.stopId, it.departureSecs, it.stopSequence) },
            dao.trips().associate { it.tripId to GtfsTrip(it.tripId, it.routeId, it.serviceId, it.headsign, it.directionId) },
            dao.routes().associate { it.routeId to GtfsRoute(it.routeId, it.shortName, it.longName, it.type, it.color, it.textColor) },
            parentName,
            dao.calendars().map { GtfsCalendar(it.serviceId, it.days, it.startDate, it.endDate) },
            dao.calendarDates().map { GtfsCalendarDate(it.serviceId, it.date, it.exceptionType) },
            limit = limit * 3,
        )
        val rtUrl = prefs.getString(K_RT, "").orEmpty()
        if (!withRealtime || rtUrl.isBlank()) return@withContext DeparturesResult(theoretical.take(limit), null, false)
        if (!isOnline()) return@withContext DeparturesResult(theoretical.take(limit), "Hors ligne : horaires théoriques uniquement.", false)
        val feed = runCatching { fetchRealtime(rtUrl) }
        feed.fold(
            onSuccess = { f -> DeparturesResult(RealtimeMerger.apply(theoretical, f.tripUpdates, now).take(limit), null, true) },
            onFailure = { DeparturesResult(theoretical.take(limit), "Temps réel indisponible (${it.message}) : horaires théoriques.", false) },
        )
    }

    private fun fetchRealtime(url: String): RtFeed {
        val client = http.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()
        client.newCall(Request.Builder().url(url).header("Cache-Control", "no-cache").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return GtfsRtDecoder.decode(r.body?.bytes() ?: throw IOException("réponse vide"))
        }
    }

    override suspend fun nextDepartures(limit: Int): List<DepartureItem> = runCatching {
        departures(limit).departures.map { DepartureItem(it.line, it.stopName, it.headsign, it.millis, it.realtime) }
    }.getOrDefault(emptyList())

    companion object {
        private const val K_URL = "gtfs_url"
        private const val K_RT = "rt_url"
        private const val K_IMPORTED = "imported_at"
        private const val K_TZ = "timezone"
        private const val K_ERROR = "last_error"

        /**
         * URL officielle du jeu GTFS Stan : NON pré-remplie. Elle n'a pas pu être vérifiée depuis l'environnement de
         * développement (transport.data.gouv.fr inaccessible) ; l'écran explique où la trouver.
         */
        const val DEFAULT_GTFS_URL = ""
        const val DATASET_PAGE = "https://transport.data.gouv.fr/datasets?q=stan%20nancy"

        @Volatile private var instance: TransportRepository? = null
        fun get(context: Context): TransportRepository = instance ?: synchronized(this) {
            instance ?: TransportRepository(context.applicationContext, TransportDatabase.get(context).dao(), AppContainer.get(context).httpClient)
                .also { instance = it }
        }
    }
}
