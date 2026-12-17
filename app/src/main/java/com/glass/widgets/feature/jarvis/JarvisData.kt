package com.glass.widgets.feature.jarvis

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "jarvis_reminder")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    /** null = rappel sans heure (simple note). */
    val dueMillis: Long?,
    val createdAt: Long,
    val done: Boolean = false,
    val notified: Boolean = false,
)

@Entity(tableName = "jarvis_shortcut")
data class ShortcutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    /** APP (nom de paquet), URL, ACTION (voir [JarvisActions]). */
    val kind: String,
    val target: String,
    val position: Int = 0,
)

@Dao
interface JarvisDao {
    @Query("SELECT * FROM jarvis_reminder ORDER BY done, CASE WHEN dueMillis IS NULL THEN 1 ELSE 0 END, dueMillis, createdAt")
    fun observeReminders(): Flow<List<ReminderEntity>>
    @Query("SELECT * FROM jarvis_reminder WHERE done = 0 ORDER BY CASE WHEN dueMillis IS NULL THEN 1 ELSE 0 END, dueMillis")
    suspend fun openReminders(): List<ReminderEntity>
    @Query("SELECT * FROM jarvis_reminder WHERE id = :id") suspend fun reminder(id: Long): ReminderEntity?
    @Upsert suspend fun upsertReminder(r: ReminderEntity): Long
    @Query("DELETE FROM jarvis_reminder WHERE id = :id") suspend fun deleteReminder(id: Long)

    @Query("SELECT * FROM jarvis_shortcut ORDER BY position, id") fun observeShortcuts(): Flow<List<ShortcutEntity>>
    @Query("SELECT * FROM jarvis_shortcut ORDER BY position, id") suspend fun shortcuts(): List<ShortcutEntity>
    @Upsert suspend fun upsertShortcut(s: ShortcutEntity): Long
    @Query("DELETE FROM jarvis_shortcut WHERE id = :id") suspend fun deleteShortcut(id: Long)
}

@Database(entities = [ReminderEntity::class, ShortcutEntity::class], version = 1, exportSchema = false)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun dao(): JarvisDao

    companion object {
        @Volatile private var instance: JarvisDatabase? = null
        fun get(context: Context): JarvisDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, JarvisDatabase::class.java, "jarvis.db").build().also { instance = it }
        }
    }
}

enum class AiProvider(val label: String) { NONE("Désactivée"), ANTHROPIC("Anthropic"), OPENAI("Compatible OpenAI") }

data class AiConfig(val provider: AiProvider, val baseUrl: String, val model: String) {
    companion object {
        const val ANTHROPIC_BASE = "https://api.anthropic.com"
        const val ANTHROPIC_MODEL = "claude-sonnet-5-5"
        const val OPENAI_BASE = "https://api.openai.com/v1"
    }
}

/** Réglages JARVIS (non secrets). La clé API IA est dans SecretStore. */
class JarvisSettings(context: Context) {
    private val p = context.getSharedPreferences("w4_jarvis", Context.MODE_PRIVATE)

    var briefingEnabled: Boolean
        get() = p.getBoolean("briefing_enabled", false)
        set(v) { p.edit().putBoolean("briefing_enabled", v).apply() }
    var briefingHour: Int
        get() = p.getInt("briefing_hour", 7)
        set(v) { p.edit().putInt("briefing_hour", v.coerceIn(0, 23)).apply() }
    var briefingMinute: Int
        get() = p.getInt("briefing_minute", 30)
        set(v) { p.edit().putInt("briefing_minute", v.coerceIn(0, 59)).apply() }
    var speakReplies: Boolean
        get() = p.getBoolean("speak", true)
        set(v) { p.edit().putBoolean("speak", v).apply() }

    var ai: AiConfig
        get() = AiConfig(
            runCatching { AiProvider.valueOf(p.getString("ai_provider", "NONE")!!) }.getOrDefault(AiProvider.NONE),
            p.getString("ai_base", "") ?: "",
            p.getString("ai_model", "") ?: "",
        )
        set(v) { p.edit().putString("ai_provider", v.provider.name).putString("ai_base", v.baseUrl.trim()).putString("ai_model", v.model.trim()).apply() }
}
