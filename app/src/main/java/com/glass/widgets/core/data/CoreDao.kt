package com.glass.widgets.core.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface WidgetInstanceDao {
    @Query("SELECT * FROM widget_instances WHERE appWidgetId = :id")
    suspend fun get(id: Int): WidgetInstanceEntity?

    @Query("SELECT * FROM widget_instances WHERE appWidgetId = :id")
    fun observe(id: Int): Flow<WidgetInstanceEntity?>

    @Query("SELECT * FROM widget_instances ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<WidgetInstanceEntity>>

    @Query("SELECT * FROM widget_instances WHERE typeId = :typeId")
    suspend fun byType(typeId: String): List<WidgetInstanceEntity>

    @Upsert
    suspend fun upsert(entity: WidgetInstanceEntity)

    @Query("DELETE FROM widget_instances WHERE appWidgetId IN (:ids)")
    suspend fun delete(ids: List<Int>)
}

@Dao
interface SavedConfigDao {
    @Query("SELECT * FROM saved_configs ORDER BY favorite DESC, updatedAt DESC")
    fun observeAll(): Flow<List<SavedConfigEntity>>

    @Query("SELECT * FROM saved_configs WHERE id = :id")
    suspend fun get(id: Long): SavedConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SavedConfigEntity): Long

    @Upsert
    suspend fun upsert(entity: SavedConfigEntity)

    @Query("DELETE FROM saved_configs WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface BuilderLayoutDao {
    @Query("SELECT * FROM builder_layouts ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<BuilderLayoutEntity>>

    @Query("SELECT * FROM builder_layouts WHERE id = :id")
    suspend fun get(id: Long): BuilderLayoutEntity?

    @Query("SELECT * FROM builder_layouts WHERE id = :id")
    fun observe(id: Long): Flow<BuilderLayoutEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BuilderLayoutEntity): Long

    @Upsert
    suspend fun upsert(entity: BuilderLayoutEntity)

    @Query("DELETE FROM builder_layouts WHERE id = :id")
    suspend fun delete(id: Long)
}
