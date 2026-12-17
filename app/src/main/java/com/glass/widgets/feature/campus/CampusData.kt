package com.glass.widgets.feature.campus

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Source d'emploi du temps : abonnement ICS par URL ou fichier ICS importé. */
@Entity(tableName = "campus_source")
data class CampusSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "URL" ou "FILE". */
    val kind: String,
    val label: String,
    val url: String? = null,
    val lastSyncMillis: Long? = null,
    val lastError: String? = null,
    val eventCount: Int = 0,
)

@Entity(tableName = "campus_course", indices = [Index("sourceId"), Index("startMillis")])
data class CampusCourseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val uid: String,
    val title: String,
    val location: String?,
    val description: String?,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
)

/** Devoir ou examen saisi par l'utilisateur. */
@Entity(tableName = "campus_task", indices = [Index("dueMillis")])
data class CampusTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val course: String? = null,
    /** "DEVOIR" ou "EXAMEN". */
    val kind: String = KIND_HOMEWORK,
    val dueMillis: Long,
    val notes: String? = null,
    val done: Boolean = false,
    /** Rappel N minutes avant l'échéance ; null = pas de rappel. */
    val remindMinutesBefore: Int? = 24 * 60,
) {
    val isExam: Boolean get() = kind == KIND_EXAM
    companion object { const val KIND_HOMEWORK = "DEVOIR"; const val KIND_EXAM = "EXAMEN" }
}

@Dao
interface CampusDao {
    @Query("SELECT * FROM campus_source ORDER BY id") fun observeSources(): Flow<List<CampusSourceEntity>>
    @Query("SELECT * FROM campus_source ORDER BY id") suspend fun sources(): List<CampusSourceEntity>
    @Query("SELECT * FROM campus_source WHERE id = :id") suspend fun source(id: Long): CampusSourceEntity?
    @Upsert suspend fun upsertSource(s: CampusSourceEntity): Long
    @Query("DELETE FROM campus_source WHERE id = :id") suspend fun deleteSource(id: Long)

    @Insert suspend fun insertCourses(list: List<CampusCourseEntity>)
    @Query("DELETE FROM campus_course WHERE sourceId = :sourceId") suspend fun deleteCourses(sourceId: Long)

    @Transaction
    suspend fun replaceCourses(sourceId: Long, list: List<CampusCourseEntity>) {
        deleteCourses(sourceId)
        if (list.isNotEmpty()) insertCourses(list)
    }

    @Query("SELECT * FROM campus_course WHERE endMillis > :now ORDER BY startMillis LIMIT :limit")
    suspend fun upcoming(now: Long, limit: Int): List<CampusCourseEntity>

    @Query("SELECT * FROM campus_course WHERE endMillis > :from AND startMillis < :to ORDER BY startMillis")
    fun observeBetween(from: Long, to: Long): Flow<List<CampusCourseEntity>>

    @Query("SELECT COUNT(*) FROM campus_course") suspend fun courseCount(): Int

    @Query("SELECT * FROM campus_task ORDER BY done, dueMillis") fun observeTasks(): Flow<List<CampusTaskEntity>>
    @Query("SELECT * FROM campus_task WHERE done = 0 ORDER BY dueMillis") suspend fun openTasks(): List<CampusTaskEntity>
    @Query("SELECT * FROM campus_task WHERE id = :id") suspend fun task(id: Long): CampusTaskEntity?
    @Upsert suspend fun upsertTask(t: CampusTaskEntity): Long
    @Query("DELETE FROM campus_task WHERE id = :id") suspend fun deleteTask(id: Long)
}

@Database(entities = [CampusSourceEntity::class, CampusCourseEntity::class, CampusTaskEntity::class], version = 1, exportSchema = false)
abstract class CampusDatabase : RoomDatabase() {
    abstract fun dao(): CampusDao

    companion object {
        @Volatile private var instance: CampusDatabase? = null
        fun get(context: Context): CampusDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, CampusDatabase::class.java, "campus.db").build().also { instance = it }
        }
    }
}
