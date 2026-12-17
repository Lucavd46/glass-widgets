package com.glass.widgets.feature.campus

import android.content.Context
import android.net.Uri
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.contracts.CourseItem
import com.glass.widgets.core.contracts.CourseSource
import com.glass.widgets.core.util.CalendarEvent
import com.glass.widgets.core.util.CalendarReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.time.ZoneId

sealed interface SyncResult {
    data class Success(val events: Int) : SyncResult
    /** Échec ; les cours déjà importés (cache hors ligne) sont conservés. */
    data class Failure(val message: String) : SyncResult
}

/**
 * Emploi du temps : sources ICS (URL d'abonnement ou fichier), agendas Android choisis, devoirs/examens.
 * Les occurrences ICS sont développées sur une fenêtre glissante (−1 j / +[WINDOW_DAYS] j) et stockées en base :
 * le widget reste disponible hors ligne. Le texte ICS brut est aussi gardé en cache pour ré-expansion sans réseau.
 */
class CampusRepository(
    private val context: Context,
    val dao: CampusDao,
    private val http: OkHttpClient,
    private val cacheDir: File = File(context.filesDir, "campus"),
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val calendarEvents: (from: Long, to: Long, ids: Set<Long>) -> List<CalendarEvent> =
        { from, to, ids -> CalendarReader.events(context, from, to, ids) },
) : CourseSource {

    private val prefs = context.getSharedPreferences("w4_campus", Context.MODE_PRIVATE)

    // ----------------------------------------------------------------- agendas Android

    fun selectedCalendarIds(): Set<Long> = prefs.getStringSet(KEY_CALENDARS, emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()
    fun setSelectedCalendars(ids: Set<Long>) { prefs.edit().putStringSet(KEY_CALENDARS, ids.map { it.toString() }.toSet()).apply() }

    // ----------------------------------------------------------------- sources ICS

    suspend fun addUrlSource(label: String, rawUrl: String): Pair<Long, SyncResult> {
        val url = normalizeUrl(rawUrl) ?: return -1L to SyncResult.Failure("Adresse invalide : elle doit commencer par https://, http:// ou webcal://")
        val id = dao.upsertSource(CampusSourceEntity(kind = KIND_URL, label = label.ifBlank { "Emploi du temps" }, url = url))
        return id to sync(id)
    }

    /** Importe un fichier ICS choisi via le sélecteur de fichiers (SAF). */
    suspend fun importFile(uri: Uri, label: String): SyncResult = withContext(Dispatchers.IO) {
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            ?: return@withContext SyncResult.Failure("Impossible de lire le fichier choisi.")
        importText(text, label)
    }

    suspend fun importText(text: String, label: String): SyncResult = withContext(Dispatchers.IO) {
        val parsed = runCatching { IcsParser(zone).parse(text) }
        val events = parsed.getOrElse { return@withContext SyncResult.Failure(it.message ?: "Fichier ICS invalide") }
        val id = dao.upsertSource(CampusSourceEntity(kind = KIND_FILE, label = label.ifBlank { "Fichier ICS" }))
        writeCache(id, text)
        storeEvents(id, events)
    }

    suspend fun deleteSource(id: Long) {
        dao.replaceCourses(id, emptyList())
        dao.deleteSource(id)
        File(cacheDir, "source_$id.ics").delete()
    }

    /** Synchronise toutes les sources URL ; ré-expanse les fichiers depuis le cache (fenêtre glissante). */
    suspend fun syncAll(): List<SyncResult> = dao.sources().map { sync(it.id) }

    suspend fun sync(id: Long): SyncResult = withContext(Dispatchers.IO) {
        val src = dao.source(id) ?: return@withContext SyncResult.Failure("Source introuvable")
        if (src.kind == KIND_FILE || src.url == null) {
            val cached = readCache(id) ?: return@withContext SyncResult.Failure("Fichier non disponible : importez-le à nouveau.")
            return@withContext storeEvents(id, IcsParser(zone).parse(cached))
        }
        val text = try {
            download(src.url)
        } catch (e: Exception) {
            val msg = when (e) {
                is HttpStatusException -> if (e.code == 404) "Adresse introuvable (404) : vérifiez le lien d'export." else "Le serveur a répondu ${e.code}."
                is IOException -> "Hors ligne ou serveur injoignable — emploi du temps en cache conservé."
                else -> e.message ?: "Erreur inconnue"
            }
            // Hors ligne : on ré-expanse le cache pour garder la fenêtre à jour.
            readCache(id)?.let { cached -> runCatching { storeEvents(id, IcsParser(zone).parse(cached), keepSyncTime = true) } }
            dao.upsertSource(dao.source(id)!!.copy(lastError = msg))
            return@withContext SyncResult.Failure(msg)
        }
        val events = try { IcsParser(zone).parse(text) } catch (e: IcsParseException) {
            dao.upsertSource(src.copy(lastError = e.message))
            return@withContext SyncResult.Failure(e.message ?: "ICS invalide")
        }
        writeCache(id, text)
        storeEvents(id, events)
    }

    private suspend fun storeEvents(id: Long, events: List<IcsEvent>, keepSyncTime: Boolean = false): SyncResult {
        val now = clock()
        val occ = IcsParser(zone).expand(events, now - DAY_MS, now + WINDOW_DAYS * DAY_MS)
        dao.replaceCourses(id, occ.map {
            CampusCourseEntity(sourceId = id, uid = it.uid, title = it.summary, location = it.location, description = it.description,
                startMillis = it.startMillis, endMillis = it.endMillis, allDay = it.allDay)
        })
        val src = dao.source(id)
        if (src != null) dao.upsertSource(src.copy(
            lastSyncMillis = if (keepSyncTime) src.lastSyncMillis else now,
            lastError = if (keepSyncTime) src.lastError else null,
            eventCount = occ.size,
        ))
        return SyncResult.Success(occ.size)
    }

    private fun download(url: String): String {
        val req = Request.Builder().url(url).header("Accept", "text/calendar, */*").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw HttpStatusException(r.code)
            return r.body?.string() ?: throw IOException("Réponse vide")
        }
    }

    private fun writeCache(id: Long, text: String) = runCatching { cacheDir.mkdirs(); File(cacheDir, "source_$id.ics").writeText(text) }
    private fun readCache(id: Long): String? = File(cacheDir, "source_$id.ics").takeIf { it.exists() }?.readText()

    // ----------------------------------------------------------------- cours (contrat CourseSource)

    override suspend fun nextCourses(limit: Int): List<CourseItem> = withContext(Dispatchers.IO) {
        val now = clock()
        val ics = dao.upcoming(now, limit * 2).filter { !it.allDay }.map { CourseItem(it.title, it.location, it.startMillis, it.endMillis) }
        val ids = selectedCalendarIds()
        val cal = if (ids.isEmpty()) emptyList() else runCatching {
            calendarEvents(now - 12 * 3_600_000L, now + 14 * DAY_MS, ids)
        }.getOrDefault(emptyList()).filter { !it.allDay && it.endMillis > now }
            .map { CourseItem(it.title, it.location, it.startMillis, it.endMillis) }
        (ics + cal).distinctBy { it.title to it.startMillis }.sortedBy { it.startMillis }.take(limit)
    }

    suspend fun hasAnySource(): Boolean = dao.sources().isNotEmpty() || selectedCalendarIds().isNotEmpty()

    // ----------------------------------------------------------------- devoirs / examens

    suspend fun saveTask(task: CampusTaskEntity): Long {
        val id = dao.upsertTask(task)
        val saved = dao.task(if (task.id == 0L) id else task.id) ?: return id
        CampusReminders.schedule(context, saved, clock())
        return saved.id
    }

    suspend fun setDone(task: CampusTaskEntity, done: Boolean) {
        dao.upsertTask(task.copy(done = done))
        if (done) CampusReminders.cancel(context, task.id) else CampusReminders.schedule(context, task.copy(done = false), clock())
    }

    suspend fun deleteTask(id: Long) { CampusReminders.cancel(context, id); dao.deleteTask(id) }

    class HttpStatusException(val code: Int) : IOException("HTTP $code")

    companion object {
        const val KIND_URL = "URL"
        const val KIND_FILE = "FILE"
        const val WINDOW_DAYS = 180L
        private const val DAY_MS = 86_400_000L
        private const val KEY_CALENDARS = "calendar_ids"

        /** webcal:// → https:// ; refuse tout ce qui n'est pas http(s). */
        fun normalizeUrl(raw: String): String? {
            val u = raw.trim()
            val fixed = when {
                u.startsWith("webcals://", true) -> "https://" + u.substring(10)
                u.startsWith("webcal://", true) -> "https://" + u.substring(9)
                else -> u
            }
            return fixed.takeIf { (it.startsWith("https://", true) || it.startsWith("http://", true)) && it.length > 10 && ' ' !in it }
        }

        @Volatile private var instance: CampusRepository? = null
        fun get(context: Context): CampusRepository = instance ?: synchronized(this) {
            instance ?: CampusRepository(context.applicationContext, CampusDatabase.get(context).dao(), AppContainer.get(context).httpClient)
                .also { instance = it }
        }
    }
}
