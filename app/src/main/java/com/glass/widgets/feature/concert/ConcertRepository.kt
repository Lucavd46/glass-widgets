package com.glass.widgets.feature.concert

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.CalendarEvent
import com.glass.widgets.core.util.CalendarReader
import com.glass.widgets.core.util.ImageLoading
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.drops.W3Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Résultat de la lecture du calendrier pour l'import. */
sealed interface CalendarCandidates {
    /** READ_CALENDAR refusée : l'écran propose de l'accorder ou d'ouvrir les réglages. */
    data object PermissionDenied : CalendarCandidates
    data class Events(val events: List<CalendarEvent>, val alreadyImported: Set<String>) : CalendarCandidates
}

class ConcertRepository(
    private val context: Context,
    private val db: ConcertDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    private val hasCalendarPermission: () -> Boolean = { CalendarReader.hasPermission(context) },
    private val readCalendar: (Long, Long) -> List<CalendarEvent> = { from, to -> CalendarReader.events(context, from, to) },
    private val scheduler: (ConcertEntity) -> Unit = { c -> scheduleReminders(context, c, clock()) },
    private val canceller: (Long) -> Unit = { id -> cancelReminders(context, id) },
) {
    private val dao get() = db.dao()

    fun observeAll(): Flow<List<ConcertEntity>> = dao.observeAll()
    suspend fun get(id: Long) = dao.get(id)

    /** Concerts à venir ou en cours (fin inconnue = 3 h après le début). */
    suspend fun upcoming(limit: Int = Int.MAX_VALUE): List<ConcertEntity> = dao.upcoming(clock()).take(limit)

    suspend fun save(c: ConcertEntity): Long {
        val clean = c.copy(
            artist = c.artist.trim().take(80), title = c.title.trim().take(120), venue = c.venue.trim().take(120),
            ticketUrl = c.ticketUrl?.trim()?.ifBlank { null }, reminders = ConcertMapping.formatReminders(c.reminderMinutes),
            endAt = c.endAt?.takeIf { it > c.startAt },
        )
        require(clean.headline.isNotEmpty()) { "Indiquez un artiste ou un titre" }
        val old = if (c.id != 0L) dao.get(c.id) else null
        if (old != null) {
            if (old.imagePath != clean.imagePath) ImageLoading.deletePrivate(old.imagePath)
            if (old.ticketPath != clean.ticketPath) deleteTicketFile(old.ticketPath)
            canceller(old.id)
        }
        val id = dao.upsert(clean).let { if (c.id != 0L) c.id else it }
        scheduler(clean.copy(id = id))
        return id
    }

    suspend fun delete(id: Long) {
        dao.get(id)?.let { ImageLoading.deletePrivate(it.imagePath); deleteTicketFile(it.ticketPath) }
        canceller(id)
        dao.delete(id)
    }

    suspend fun rescheduleAll() { upcoming().forEach { scheduler(it) } }

    // ------------------------------------------------------------ Calendrier

    /** Événements du calendrier Android sur [days] jours, pour que l'utilisateur choisisse ceux à importer. */
    suspend fun calendarCandidates(days: Int = 120): CalendarCandidates = withContext(Dispatchers.IO) {
        if (!hasCalendarPermission()) return@withContext CalendarCandidates.PermissionDenied
        val now = clock()
        val events = runCatching { readCalendar(now - 3_600_000L, now + days * 86_400_000L) }.getOrDefault(emptyList())
            .filter { !it.allDay || it.startMillis >= now - 86_400_000L }
        CalendarCandidates.Events(events, dao.calendarKeys().toSet())
    }

    /** Importe les événements choisis ; ceux déjà importés sont mis à jour (date, lieu), pas dupliqués. */
    suspend fun importFromCalendar(events: List<CalendarEvent>): Pair<Int, Int> {
        var added = 0; var updated = 0
        for (e in events) {
            val mapped = ConcertMapping.fromCalendar(e)
            val existing = dao.byCalendarKey(mapped.calendarKey!!)
            if (existing != null) {
                save(existing.copy(startAt = mapped.startAt, endAt = mapped.endAt, venue = existing.venue.ifBlank { mapped.venue }))
                updated++
            } else { save(mapped); added++ }
        }
        return added to updated
    }

    // ------------------------------------------------------------ Image & billets

    suspend fun importImage(uri: Uri): String? = withContext(Dispatchers.IO) { ImageLoading.importToPrivateStorage(context, uri, IMAGE_DIR, 720) }

    /** Copie un billet (PDF ou image) choisi par l'utilisateur dans files/w3_tickets. Retourne (chemin, type MIME). */
    suspend fun importTicket(uri: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: guessMime(uri.lastPathSegment)
        require(mime == "application/pdf" || mime.startsWith("image/")) { "Format non pris en charge : choisissez un PDF ou une image" }
        val size = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
        }.getOrNull()
        require(size == null || size <= MAX_TICKET_BYTES) { "Fichier trop volumineux (15 Mo max)" }
        val dir = File(context.filesDir, TICKET_DIR).apply { mkdirs() }
        val file = File(dir, UUID.randomUUID().toString() + if (mime == "application/pdf") ".pdf" else ".jpg")
        resolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var total = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    total += n
                    if (total > MAX_TICKET_BYTES) { out.close(); file.delete(); throw IllegalArgumentException("Fichier trop volumineux (15 Mo max)") }
                    out.write(buf, 0, n)
                }
            }
        } ?: throw IllegalArgumentException("Impossible de lire le fichier")
        file.absolutePath to mime
    }

    companion object {
        const val IMAGE_DIR = "w3_concert_images"
        const val TICKET_DIR = "w3_tickets"
        const val MAX_TICKET_BYTES = 15L * 1024 * 1024

        fun guessMime(name: String?): String = when {
            name == null -> "application/octet-stream"
            name.endsWith(".pdf", true) -> "application/pdf"
            name.endsWith(".png", true) -> "image/png"
            name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) -> "image/jpeg"
            name.endsWith(".webp", true) -> "image/webp"
            else -> "application/octet-stream"
        }

        fun deleteTicketFile(path: String?) { if (path != null && path.contains("/$TICKET_DIR/")) runCatching { File(path).delete() } }

        /** Intent d'ouverture du billet : fichier privé via FileProvider (${applicationId}.fileprovider), sinon lien. */
        fun ticketIntent(context: Context, c: ConcertEntity): Intent? {
            c.ticketPath?.let { p ->
                val f = File(p)
                if (f.exists()) {
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
                    return Intent(Intent.ACTION_VIEW).setDataAndType(uri, c.ticketMime ?: guessMime(f.name))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            return c.ticketUrl?.takeIf { it.isNotBlank() }?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }

        fun cancelReminders(context: Context, id: Long) {
            for (slot in 0 until ConcertMapping.MAX_REMINDERS) W3Reminders.cancel(context, W3Reminders.concertCode(id, slot))
        }

        fun scheduleReminders(context: Context, c: ConcertEntity, now: Long) {
            cancelReminders(context, c.id)
            val triggers = ConcertMapping.triggerTimes(c, now)
            for ((slot, at) in triggers) {
                val before = ConcertMapping.reminderLabel(c.reminderMinutes[slot])
                W3Reminders.schedule(
                    context, W3Reminders.concertCode(c.id, slot), at, WidgetType.CONCERT_RADAR, W3Reminders.CHANNEL_CONCERTS,
                    "${c.concertType.emoji} ${c.headline} dans $before",
                    listOfNotNull(c.title.takeIf { it.isNotBlank() && it != c.headline }, c.venue.ifBlank { null },
                        "${TimeFormat.dayDate(c.startAt)} à ${TimeFormat.hm(c.startAt)}").joinToString(" · ") +
                        if (c.hasTicket) " · billet dans l'app" else "",
                    now,
                )
            }
        }

        @Volatile private var instance: ConcertRepository? = null
        fun get(context: Context): ConcertRepository = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { app -> ConcertRepository(app, ConcertDatabase.get(app)) }.also { instance = it }
        }
    }
}
