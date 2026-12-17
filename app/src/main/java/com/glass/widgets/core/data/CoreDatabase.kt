package com.glass.widgets.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Base « socle » : configurations des widgets, configurations enregistrées et layouts du Builder.
 * Chaque fonctionnalité possède sa propre base Room (isolation des domaines, migrations indépendantes).
 */
@Database(
    entities = [WidgetInstanceEntity::class, SavedConfigEntity::class, BuilderLayoutEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class CoreDatabase : RoomDatabase() {
    abstract fun instances(): WidgetInstanceDao
    abstract fun savedConfigs(): SavedConfigDao
    abstract fun builderLayouts(): BuilderLayoutDao

    companion object {
        @Volatile private var instance: CoreDatabase? = null
        fun get(context: Context): CoreDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, CoreDatabase::class.java, "glass_core.db")
                .build().also { instance = it }
        }
    }
}
