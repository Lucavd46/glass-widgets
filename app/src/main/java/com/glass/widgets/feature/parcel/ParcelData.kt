package com.glass.widgets.feature.parcel

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "parcel", indices = [Index("trackingNumber")])
data class ParcelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackingNumber: String,
    val carrier: String,
    val label: String,
    val createdAt: Long,
    val status: String = ParcelStatus.UNKNOWN.name,
    val statusLabel: String? = null,
    val statusMillis: Long? = null,
    val estimatedDelivery: Long? = null,
    val lastCheckMillis: Long? = null,
    val lastError: String? = null,
    val archived: Boolean = false,
) {
    val parcelStatus: ParcelStatus get() = ParcelStatus.fromName(status)
    val carrierEnum: Carrier get() = Carrier.fromName(carrier)
    val active: Boolean get() = !archived && !parcelStatus.final
}

@Entity(
    tableName = "parcel_event",
    foreignKeys = [ForeignKey(entity = ParcelEntity::class, parentColumns = ["id"], childColumns = ["parcelId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["parcelId", "millis", "label"], unique = true)],
)
data class ParcelEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parcelId: Long,
    val millis: Long,
    val label: String,
    val code: String? = null,
    val status: String,
    /** "API" ou "MANUEL". */
    val source: String,
)

@Dao
interface ParcelDao {
    @Query("SELECT * FROM parcel ORDER BY archived, createdAt DESC") fun observeAll(): Flow<List<ParcelEntity>>
    @Query("SELECT * FROM parcel ORDER BY archived, createdAt DESC") suspend fun all(): List<ParcelEntity>
    @Query("SELECT * FROM parcel WHERE id = :id") suspend fun get(id: Long): ParcelEntity?
    @Upsert suspend fun upsert(p: ParcelEntity): Long
    @Query("DELETE FROM parcel WHERE id = :id") suspend fun delete(id: Long)

    @Query("SELECT * FROM parcel_event WHERE parcelId = :id ORDER BY millis DESC") fun observeEvents(id: Long): Flow<List<ParcelEventEntity>>
    @Query("SELECT * FROM parcel_event WHERE parcelId = :id ORDER BY millis DESC") suspend fun events(id: Long): List<ParcelEventEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertEvents(list: List<ParcelEventEntity>): List<Long>
}

@Database(entities = [ParcelEntity::class, ParcelEventEntity::class], version = 1, exportSchema = false)
abstract class ParcelDatabase : RoomDatabase() {
    abstract fun dao(): ParcelDao

    companion object {
        @Volatile private var instance: ParcelDatabase? = null
        fun get(context: Context): ParcelDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, ParcelDatabase::class.java, "parcel.db").build().also { instance = it }
        }
    }
}
