package com.glass.widgets.feature.transport

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import java.text.Normalizer

@Entity(tableName = "tr_stop", indices = [Index("searchName"), Index("parentStation")])
data class StopEntity(
    @PrimaryKey val stopId: String,
    val name: String,
    val searchName: String,
    val lat: Double?,
    val lon: Double?,
    val parentStation: String?,
    val locationType: Int,
)

@Entity(tableName = "tr_route")
data class RouteEntity(@PrimaryKey val routeId: String, val shortName: String?, val longName: String?, val type: Int, val color: String?, val textColor: String?)

@Entity(tableName = "tr_trip")
data class TripEntity(@PrimaryKey val tripId: String, val routeId: String, val serviceId: String, val headsign: String?, val directionId: Int?)

@Entity(tableName = "tr_stop_time", indices = [Index("stopId")])
data class StopTimeEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val tripId: String, val stopId: String, val departureSecs: Int, val stopSequence: Int)

@Entity(tableName = "tr_calendar")
data class CalendarEntity(@PrimaryKey val serviceId: String, val days: Int, val startDate: Int, val endDate: Int)

@Entity(tableName = "tr_calendar_date", primaryKeys = ["serviceId", "date"])
data class CalendarDateEntity(val serviceId: String, val date: Int, val exceptionType: Int)

@Entity(tableName = "tr_favorite")
data class FavoriteStopEntity(@PrimaryKey val stopId: String, val name: String, val addedAt: Long)

@Dao
interface TransportDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertStops(list: List<StopEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertRoutes(list: List<RouteEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTrips(list: List<TripEntity>)
    @Insert suspend fun insertStopTimes(list: List<StopTimeEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCalendars(list: List<CalendarEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCalendarDates(list: List<CalendarDateEntity>)

    @Query("DELETE FROM tr_stop") suspend fun clearStops()
    @Query("DELETE FROM tr_route") suspend fun clearRoutes()
    @Query("DELETE FROM tr_trip") suspend fun clearTrips()
    @Query("DELETE FROM tr_stop_time") suspend fun clearStopTimes()
    @Query("DELETE FROM tr_calendar") suspend fun clearCalendars()
    @Query("DELETE FROM tr_calendar_date") suspend fun clearCalendarDates()

    @Transaction
    suspend fun replaceBase(stops: List<StopEntity>, routes: List<RouteEntity>, cals: List<CalendarEntity>, dates: List<CalendarDateEntity>) {
        clearStops(); clearRoutes(); clearCalendars(); clearCalendarDates(); clearTrips(); clearStopTimes()
        stops.chunked(500).forEach { insertStops(it) }
        insertRoutes(routes); insertCalendars(cals)
        dates.chunked(500).forEach { insertCalendarDates(it) }
    }

    @Transaction
    suspend fun replaceTimes(times: List<StopTimeEntity>, trips: List<TripEntity>) {
        clearStopTimes(); clearTrips()
        times.chunked(1000).forEach { insertStopTimes(it) }
        trips.chunked(1000).forEach { insertTrips(it) }
    }

    @Query("SELECT * FROM tr_stop WHERE searchName LIKE '%' || :q || '%' AND locationType IN (0, 1) ORDER BY locationType DESC, name LIMIT 40")
    suspend fun search(q: String): List<StopEntity>
    @Query("SELECT * FROM tr_stop WHERE stopId IN (:ids)") suspend fun stops(ids: List<String>): List<StopEntity>
    @Query("SELECT stopId FROM tr_stop WHERE parentStation IN (:ids)") suspend fun childIds(ids: List<String>): List<String>
    @Query("SELECT COUNT(*) FROM tr_stop") suspend fun stopCount(): Int

    @Query("SELECT * FROM tr_stop_time WHERE stopId IN (:ids)") suspend fun stopTimes(ids: List<String>): List<StopTimeEntity>
    @Query("SELECT * FROM tr_trip") suspend fun trips(): List<TripEntity>
    @Query("SELECT * FROM tr_route") suspend fun routes(): List<RouteEntity>
    @Query("SELECT * FROM tr_calendar") suspend fun calendars(): List<CalendarEntity>
    @Query("SELECT * FROM tr_calendar_date") suspend fun calendarDates(): List<CalendarDateEntity>

    @Query("SELECT * FROM tr_favorite ORDER BY addedAt") fun observeFavorites(): Flow<List<FavoriteStopEntity>>
    @Query("SELECT * FROM tr_favorite ORDER BY addedAt") suspend fun favorites(): List<FavoriteStopEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addFavorite(f: FavoriteStopEntity)
    @Query("DELETE FROM tr_favorite WHERE stopId = :id") suspend fun removeFavorite(id: String)
}

@Database(
    entities = [StopEntity::class, RouteEntity::class, TripEntity::class, StopTimeEntity::class, CalendarEntity::class,
        CalendarDateEntity::class, FavoriteStopEntity::class],
    version = 1, exportSchema = false,
)
abstract class TransportDatabase : RoomDatabase() {
    abstract fun dao(): TransportDao

    companion object {
        @Volatile private var instance: TransportDatabase? = null
        fun get(context: Context): TransportDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, TransportDatabase::class.java, "transport.db").build().also { instance = it }
        }

        /** Minuscules sans accents, pour la recherche (« Gare Thiers » ↔ « gare thiers »). */
        fun searchKey(s: String): String =
            Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().trim()
    }
}
