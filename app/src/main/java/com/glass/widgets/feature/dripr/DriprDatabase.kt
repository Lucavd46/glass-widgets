package com.glass.widgets.feature.dripr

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

@Entity(tableName = "garments", indices = [Index("category"), Index("status")])
data class GarmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val primaryColor: Int,
    /** Couleurs secondaires « #RRGGBB » séparées par des virgules. */
    val secondaryColors: String = "",
    val styles: String = "",
    val warmth: Int = 3,
    val waterproof: Boolean = false,
    val sensitivities: String = "",
    val occasions: String = "",
    val photoPath: String? = null,
    val status: String = GarmentStatus.PROPRE.name,
    val wearCount: Int = 0,
    val lastWornAt: Long? = null,
    val favorite: Boolean = false,
    val brand: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Historique des ports (partagé avec Sneaker Rotation). */
@Entity(tableName = "wears", indices = [Index("garmentId"), Index("wornAt")])
data class WearEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val garmentId: Long,
    val wornAt: Long,
    /** Clé de la tenue portée (ids triés), null si la pièce a été portée seule (ex. « Je les porte » pour une paire). */
    val outfitKey: String? = null,
)

@Entity(tableName = "favorite_outfits")
data class FavoriteOutfitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Ids des pièces dans l'ordre veste, pull, t-shirt, bas, sneakers (0 = emplacement vide). */
    val pieceIds: String,
    val occasion: String,
    val score: Double,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface DriprDao {
    @Query("SELECT * FROM garments ORDER BY category, name COLLATE NOCASE, id")
    fun observeGarments(): Flow<List<GarmentEntity>>

    @Query("SELECT * FROM garments ORDER BY id")
    suspend fun allGarments(): List<GarmentEntity>

    @Query("SELECT * FROM garments WHERE id = :id")
    suspend fun garment(id: Long): GarmentEntity?

    @Query("SELECT * FROM garments WHERE id IN (:ids)")
    suspend fun garments(ids: List<Long>): List<GarmentEntity>

    @Upsert suspend fun upsertGarment(g: GarmentEntity): Long
    @Insert suspend fun insertGarments(list: List<GarmentEntity>): List<Long>

    @Query("DELETE FROM garments WHERE id = :id") suspend fun deleteGarment(id: Long)
    @Query("DELETE FROM wears WHERE garmentId = :id") suspend fun deleteWearsOf(id: Long)

    @Query("UPDATE garments SET status = :status, updatedAt = :now WHERE id IN (:ids)")
    suspend fun setStatus(ids: List<Long>, status: String, now: Long)

    @Query("UPDATE garments SET status = 'PROPRE', updatedAt = :now WHERE status = 'SALE'")
    suspend fun washAllDirty(now: Long): Int

    @Query("UPDATE garments SET favorite = :fav, updatedAt = :now WHERE id = :id")
    suspend fun setFavorite(id: Long, fav: Boolean, now: Long)

    @Query("UPDATE garments SET wearCount = wearCount + 1, lastWornAt = :at, updatedAt = :at WHERE id IN (:ids)")
    suspend fun incrementWear(ids: List<Long>, at: Long)

    @Insert suspend fun insertWears(list: List<WearEntity>)

    @Transaction
    suspend fun recordWear(ids: List<Long>, at: Long, outfitKey: String?) {
        incrementWear(ids, at)
        insertWears(ids.map { WearEntity(garmentId = it, wornAt = at, outfitKey = outfitKey) })
    }

    @Query("SELECT * FROM wears WHERE garmentId IN (:ids) ORDER BY wornAt DESC LIMIT :limit")
    suspend fun wearsOf(ids: List<Long>, limit: Int): List<WearEntity>

    @Query("SELECT wears.* FROM wears INNER JOIN garments ON garments.id = wears.garmentId WHERE garments.category = :category ORDER BY wornAt DESC LIMIT :limit")
    fun observeWearsByCategory(category: String, limit: Int): Flow<List<WearEntity>>

    @Query("SELECT * FROM favorite_outfits ORDER BY createdAt DESC")
    fun observeFavorites(): Flow<List<FavoriteOutfitEntity>>

    @Query("SELECT * FROM favorite_outfits ORDER BY createdAt DESC")
    suspend fun favorites(): List<FavoriteOutfitEntity>

    @Insert suspend fun insertFavorite(f: FavoriteOutfitEntity): Long
    @Query("DELETE FROM favorite_outfits WHERE id = :id") suspend fun deleteFavorite(id: Long)
}

@Database(entities = [GarmentEntity::class, WearEntity::class, FavoriteOutfitEntity::class], version = 1, exportSchema = false)
abstract class DriprDatabase : RoomDatabase() {
    abstract fun dao(): DriprDao

    companion object {
        const val NAME = "dripr.db"
        @Volatile private var instance: DriprDatabase? = null
        fun get(context: Context): DriprDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, DriprDatabase::class.java, NAME).build().also { instance = it }
        }
    }
}

// ---------------------------------------------------------------- Conversion entité ↔ domaine

private inline fun <reified E : Enum<E>> csvEnums(csv: String): Set<E> =
    csv.split(',').mapNotNull { s -> s.trim().takeIf { it.isNotEmpty() }?.let { v -> runCatching { enumValueOf<E>(v) }.getOrNull() } }.toSet()

fun GarmentEntity.toDomain(): Garment = Garment(
    id = id, name = name,
    category = runCatching { GarmentCategory.valueOf(category) }.getOrDefault(GarmentCategory.TSHIRT),
    primaryColor = primaryColor,
    secondaryColors = secondaryColors.split(',').mapNotNull { ColorHarmony.parseHex(it) },
    styles = csvEnums(styles), warmth = warmth.coerceIn(1, 5), waterproof = waterproof,
    sensitivities = csvEnums(sensitivities), occasions = csvEnums(occasions),
    photoPath = photoPath,
    status = runCatching { GarmentStatus.valueOf(status) }.getOrDefault(GarmentStatus.PROPRE),
    wearCount = wearCount, lastWornAt = lastWornAt, favorite = favorite, brand = brand,
)

fun Garment.toEntity(createdAt: Long = System.currentTimeMillis()): GarmentEntity = GarmentEntity(
    id = id, name = name.trim(), category = category.name, primaryColor = primaryColor,
    secondaryColors = secondaryColors.joinToString(",") { ColorHarmony.toHex(it) },
    styles = styles.joinToString(",") { it.name }, warmth = warmth.coerceIn(1, 5), waterproof = waterproof,
    sensitivities = sensitivities.joinToString(",") { it.name }, occasions = occasions.joinToString(",") { it.name },
    photoPath = photoPath, status = status.name, wearCount = wearCount, lastWornAt = lastWornAt, favorite = favorite,
    brand = brand?.trim()?.ifBlank { null }, createdAt = createdAt, updatedAt = System.currentTimeMillis(),
)
