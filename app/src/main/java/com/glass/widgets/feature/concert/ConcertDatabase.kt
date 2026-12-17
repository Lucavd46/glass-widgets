package com.glass.widgets.feature.concert

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import com.glass.widgets.core.util.CalendarEvent
import kotlinx.coroutines.flow.Flow

enum class ConcertType(val label: String, val emoji: String) {
    CONCERT("Concert", "🎤"), SOIREE("Soirée", "🪩"), FESTIVAL("Festival", "🎪"), CLUB("Club", "🎧"), AUTRE("Autre", "🎟️")
}

@Entity(tableName = "concerts", indices = [Index("startAt"), Index(value = ["calendarKey"], unique = true)])
data class ConcertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val artist: String,
    val title: String = "",
    val venue: String = "",
    val startAt: Long,
    val endAt: Long? = null,
    val type: String = ConcertType.CONCERT.name,
    /** Image d'artiste copiée dans le stockage privé. */
    val imagePath: String? = null,
    /** Billet : lien (billetterie, appli) … */
    val ticketUrl: String? = null,
    /** … ou fichier PDF / image copié dans files/w3_tickets (ouvert via FileProvider). */
    val ticketPath: String? = null,
    val ticketMime: String? = null,
    /** Délais de rappel en minutes, séparés par des virgules (max 8). Vide = aucun rappel. */
    val reminders: String = "1440,120",
    /** MANUEL ou CALENDRIER. */
    val source: String = "MANUEL",
    /** Clé de déduplication d'un import calendrier (eventId + début). */
    val calendarKey: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val concertType: ConcertType get() = runCatching { ConcertType.valueOf(type) }.getOrDefault(ConcertType.AUTRE)
    val reminderMinutes: List<Int> get() = ConcertMapping.parseReminders(reminders)
    /** Libellé principal : artiste, sinon titre. */
    val headline: String get() = artist.ifBlank { title }
    val hasTicket: Boolean get() = !ticketUrl.isNullOrBlank() || !ticketPath.isNullOrBlank()
}

@Dao
interface ConcertDao {
    @Query("SELECT * FROM concerts ORDER BY startAt") fun observeAll(): Flow<List<ConcertEntity>>
    @Query("SELECT * FROM concerts WHERE COALESCE(endAt, startAt + 10800000) >= :from ORDER BY startAt") suspend fun upcoming(from: Long): List<ConcertEntity>
    @Query("SELECT * FROM concerts WHERE id = :id") suspend fun get(id: Long): ConcertEntity?
    @Query("SELECT * FROM concerts WHERE calendarKey = :key") suspend fun byCalendarKey(key: String): ConcertEntity?
    @Query("SELECT calendarKey FROM concerts WHERE calendarKey IS NOT NULL") suspend fun calendarKeys(): List<String>
    @Upsert suspend fun upsert(c: ConcertEntity): Long
    @Query("DELETE FROM concerts WHERE id = :id") suspend fun delete(id: Long)
}

@Database(entities = [ConcertEntity::class], version = 1, exportSchema = false)
abstract class ConcertDatabase : RoomDatabase() {
    abstract fun dao(): ConcertDao

    companion object {
        const val NAME = "w3_concerts.db"
        @Volatile private var instance: ConcertDatabase? = null
        fun get(context: Context): ConcertDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, ConcertDatabase::class.java, NAME).build().also { instance = it }
        }
    }
}

/** Logique pure (testable sur JVM) : rappels, conversion d'un événement de calendrier. */
object ConcertMapping {
    const val MAX_REMINDERS = 8
    /** Choix proposés à l'utilisateur (minutes avant le début). */
    val reminderChoices: List<Pair<Int, String>> = listOf(
        30 to "30 min", 60 to "1 h", 120 to "2 h", 360 to "6 h", 1440 to "1 jour", 2880 to "2 jours", 10080 to "1 semaine",
    )

    fun parseReminders(csv: String): List<Int> =
        csv.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..60 * 24 * 60 }.distinct().sorted().take(MAX_REMINDERS)

    fun formatReminders(list: Collection<Int>): String = list.filter { it > 0 }.distinct().sorted().take(MAX_REMINDERS).joinToString(",")

    fun reminderLabel(min: Int): String = reminderChoices.firstOrNull { it.first == min }?.second ?: when {
        min % 1440 == 0 -> "${min / 1440} j"
        min % 60 == 0 -> "${min / 60} h"
        else -> "$min min"
    }

    /** Instants de déclenchement à venir (rappels déjà passés ignorés). */
    fun triggerTimes(c: ConcertEntity, now: Long): List<Pair<Int, Long>> =
        c.reminderMinutes.mapIndexed { slot, m -> slot to (c.startAt - m * 60_000L) }.filter { it.second > now }

    private val clubWords = listOf("club", "dj set", "dj-set", "techno", "rave", "after", "b2b")
    private val festivalWords = listOf("festival", "fest ", "open air")
    private val partyWords = listOf("soirée", "soiree", "party", "shatta", "afro", "dancehall", "bal ", "night")
    private val concertWords = listOf("concert", "live", "tournée", "tour", "showcase", "zénith", "zenith", "arena")

    fun guessType(text: String): ConcertType {
        val t = " ${text.lowercase()} "
        return when {
            festivalWords.any { t.contains(it) } -> ConcertType.FESTIVAL
            clubWords.any { t.contains(it) } -> ConcertType.CLUB
            concertWords.any { t.contains(it) } -> ConcertType.CONCERT
            partyWords.any { t.contains(it) } -> ConcertType.SOIREE
            else -> ConcertType.AUTRE
        }
    }

    private val prefix = Regex("""^(?:concert|live|showcase)\s*[:\-–—]?\s*""", RegexOption.IGNORE_CASE)
    private val separators = listOf(" @ ", " – ", " — ", " - ", " : ", " au ", " à ")

    /** « Concert : Ninho @ Zénith » → artiste « Ninho ». */
    fun guessArtist(title: String): String {
        val t = title.replace(prefix, "").trim()
        val cut = separators.mapNotNull { s -> t.indexOf(s, ignoreCase = true).takeIf { it > 0 } }.minOrNull()
        return (if (cut != null) t.substring(0, cut) else t).trim().take(80)
    }

    fun calendarKey(e: CalendarEvent): String = "cal:${e.eventId}:${e.startMillis}"

    fun fromCalendar(e: CalendarEvent): ConcertEntity {
        val text = "${e.title} ${e.description.orEmpty()} ${e.location.orEmpty()}"
        return ConcertEntity(
            artist = guessArtist(e.title),
            title = e.title.take(120),
            venue = e.location.orEmpty().take(120),
            startAt = e.startMillis,
            endAt = e.endMillis.takeIf { it > e.startMillis },
            type = guessType(text).name,
            ticketUrl = e.description?.let { Regex("""https?://\S+""").find(it)?.value },
            source = "CALENDRIER",
            calendarKey = calendarKey(e),
        )
    }
}
