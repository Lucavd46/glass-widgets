package com.glass.widgets.feature.focus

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
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Priorité : 0 basse, 1 normale, 2 haute. */
@Entity(tableName = "w2_tasks", indices = [Index("done")])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val priority: Int = 1,
    val dueMillis: Long? = null,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val doneAt: Long? = null,
)

@Entity(tableName = "w2_focus_sessions", indices = [Index("endedAt")])
data class FocusSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mode: String,
    val startedAt: Long,
    val endedAt: Long,
    val durationMs: Long,
)

/** Objectif quotidien (partagé Focus / Day Progress). [target] = 1 → case à cocher ; > 1 → compteur. */
@Entity(tableName = "w2_goals")
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val target: Int = 1,
    val sortIndex: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Avancement d'un objectif pour un jour donné (clé ISO yyyy-MM-dd) → remis à zéro naturellement chaque jour. */
@Entity(tableName = "w2_goal_progress", primaryKeys = ["goalId", "day"])
data class GoalProgressEntity(val goalId: Long, val day: String, val count: Int)

@Entity(tableName = "w2_focus_kv")
data class KvEntity(@PrimaryKey val key: String, val value: String)

@Dao
interface FocusDao {
    // Tâches
    @Query("SELECT * FROM w2_tasks ORDER BY done ASC, priority DESC, CASE WHEN dueMillis IS NULL THEN 1 ELSE 0 END, dueMillis ASC, createdAt ASC")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM w2_tasks WHERE done = 0 ORDER BY priority DESC, CASE WHEN dueMillis IS NULL THEN 1 ELSE 0 END, dueMillis ASC, createdAt ASC LIMIT :limit")
    suspend fun openTasks(limit: Int): List<TaskEntity>

    @Query("SELECT * FROM w2_tasks WHERE id = :id")
    suspend fun task(id: Long): TaskEntity?

    @Upsert suspend fun upsertTask(task: TaskEntity): Long
    @Query("DELETE FROM w2_tasks WHERE id = :id") suspend fun deleteTask(id: Long)
    @Query("DELETE FROM w2_tasks WHERE done = 1") suspend fun deleteDoneTasks()

    // Sessions
    @Insert suspend fun insertSession(s: FocusSessionEntity): Long
    @Query("SELECT * FROM w2_focus_sessions WHERE endedAt >= :from ORDER BY endedAt ASC")
    suspend fun sessionsSince(from: Long): List<FocusSessionEntity>
    @Query("SELECT * FROM w2_focus_sessions WHERE endedAt >= :from ORDER BY endedAt ASC")
    fun observeSessionsSince(from: Long): Flow<List<FocusSessionEntity>>

    // Objectifs
    @Query("SELECT * FROM w2_goals ORDER BY sortIndex ASC, id ASC") fun observeGoals(): Flow<List<GoalEntity>>
    @Query("SELECT * FROM w2_goals ORDER BY sortIndex ASC, id ASC") suspend fun goals(): List<GoalEntity>
    @Upsert suspend fun upsertGoal(goal: GoalEntity): Long
    @Query("DELETE FROM w2_goals WHERE id = :id") suspend fun deleteGoal(id: Long)
    @Query("DELETE FROM w2_goal_progress WHERE goalId = :id") suspend fun deleteGoalProgress(id: Long)
    @Query("SELECT * FROM w2_goal_progress WHERE day = :day") suspend fun progressOf(day: String): List<GoalProgressEntity>
    @Query("SELECT * FROM w2_goal_progress WHERE day = :day") fun observeProgressOf(day: String): Flow<List<GoalProgressEntity>>
    @Upsert suspend fun upsertProgress(p: GoalProgressEntity)
    @Query("DELETE FROM w2_goal_progress WHERE day < :beforeDay") suspend fun purgeProgressBefore(beforeDay: String)

    // Clé / valeur (état du minuteur, réglages)
    @Query("SELECT value FROM w2_focus_kv WHERE `key` = :key") suspend fun kv(key: String): String?
    @Query("SELECT value FROM w2_focus_kv WHERE `key` = :key") fun observeKv(key: String): Flow<String?>
    @Upsert suspend fun putKv(e: KvEntity)
}

@Database(
    entities = [TaskEntity::class, FocusSessionEntity::class, GoalEntity::class, GoalProgressEntity::class, KvEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class FocusDatabase : RoomDatabase() {
    abstract fun dao(): FocusDao

    companion object {
        @Volatile private var instance: FocusDatabase? = null
        fun get(context: Context): FocusDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, FocusDatabase::class.java, "w2_focus.db").build().also { instance = it }
        }
    }
}
