package com.glass.widgets.feature.drops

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
import kotlinx.coroutines.flow.Flow

enum class DropType(val label: String, val emoji: String) { SNEAKERS("Sneakers", "👟"), VETEMENTS("Vêtements", "👕"), ACCESSOIRES("Accessoires", "🧢"), AUTRE("Autre", "📦") }

@Entity(tableName = "drops", indices = [Index("releaseAt"), Index(value = ["externalUid"], unique = true)])
data class DropEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val brand: String,
    val releaseAt: Long,
    val priceCents: Long? = null,
    val url: String? = null,
    val imagePath: String? = null,
    val type: String = DropType.SNEAKERS.name,
    /** Rappel N minutes avant la sortie ; 0 = pas de rappel. */
    val notifyMinutesBefore: Int = 60,
    /** MANUEL ou ICS. */
    val source: String = "MANUEL",
    /** UID iCalendar (déduplication des imports). */
    val externalUid: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val dropType: DropType get() = runCatching { DropType.valueOf(type) }.getOrDefault(DropType.AUTRE)
    val priceLabel: String? get() = priceCents?.let { c -> if (c % 100 == 0L) "${c / 100} €" else "%d,%02d €".format(c / 100, c % 100) }
}

@Entity(tableName = "brands")
data class BrandEntity(@PrimaryKey val name: String)

@Dao
interface DropDao {
    @Query("SELECT * FROM drops ORDER BY releaseAt") fun observeAll(): Flow<List<DropEntity>>
    @Query("SELECT * FROM drops WHERE releaseAt >= :from ORDER BY releaseAt LIMIT :limit") suspend fun upcoming(from: Long, limit: Int): List<DropEntity>
    @Query("SELECT * FROM drops WHERE releaseAt >= :from ORDER BY releaseAt") suspend fun allUpcoming(from: Long): List<DropEntity>
    @Query("SELECT * FROM drops WHERE id = :id") suspend fun get(id: Long): DropEntity?
    @Query("SELECT * FROM drops WHERE externalUid = :uid") suspend fun byUid(uid: String): DropEntity?
    @Upsert suspend fun upsert(d: DropEntity): Long
    @Query("DELETE FROM drops WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM drops WHERE releaseAt < :before") suspend fun deleteBefore(before: Long): Int

    @Query("SELECT * FROM brands ORDER BY name COLLATE NOCASE") fun observeBrands(): Flow<List<BrandEntity>>
    @Query("SELECT * FROM brands") suspend fun brands(): List<BrandEntity>
    @Upsert suspend fun upsertBrand(b: BrandEntity)
    @Query("DELETE FROM brands WHERE name = :name") suspend fun deleteBrand(name: String)
}

@Database(entities = [DropEntity::class, BrandEntity::class], version = 1, exportSchema = false)
abstract class DropDatabase : RoomDatabase() {
    abstract fun dao(): DropDao

    companion object {
        const val NAME = "w3_drops.db"
        @Volatile private var instance: DropDatabase? = null
        fun get(context: Context): DropDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, DropDatabase::class.java, NAME).build().also { instance = it }
        }
    }
}

/** Conversion d'un événement ICS en sortie (Kotlin pur, testable). */
object DropMapping {
    private val priceRegex = Regex("""(\d{1,5})(?:[.,](\d{2}))?\s?(?:€|eur\b|euros?)""", RegexOption.IGNORE_CASE)
    private val brandLine = Regex("""(?im)^\s*(?:marque|brand)\s*[:\-]\s*(.+)$""")
    private val sneakerWords = listOf("sneaker", "dunk", "jordan", "air max", "air force", "yeezy", "new balance", "asics", "chaussure", "shoe", "samba", "gazelle", "550", "990")
    private val clothingWords = listOf("hoodie", "tee", "t-shirt", "jacket", "veste", "pantalon", "pants", "collection", "capsule", "sweat", "maillot", "jersey", "cargo")
    private val accessoryWords = listOf("cap", "casquette", "bag", "sac", "bonnet", "beanie", "chaussettes", "socks")

    fun price(text: String?): Long? = text?.let { priceRegex.find(it) }?.let { m -> m.groupValues[1].toLong() * 100 + (m.groupValues[2].ifEmpty { "0" }.toLong()) }

    fun brand(e: IcsEvent, favoriteBrands: List<String>): String {
        val hay = "${e.summary} ${e.description.orEmpty()}".lowercase()
        favoriteBrands.sortedByDescending { it.length }.firstOrNull { hay.contains(it.lowercase()) }?.let { return it }
        e.description?.let { brandLine.find(it) }?.let { return it.groupValues[1].trim() }
        return e.categories.firstOrNull().orEmpty()
    }

    fun type(e: IcsEvent): DropType {
        val t = "${e.summary} ${e.categories.joinToString(" ")}".lowercase()
        return when {
            sneakerWords.any { t.contains(it) } -> DropType.SNEAKERS
            accessoryWords.any { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(t) } -> DropType.ACCESSOIRES
            clothingWords.any { t.contains(it) } -> DropType.VETEMENTS
            else -> DropType.AUTRE
        }
    }

    fun fromIcs(e: IcsEvent, favoriteBrands: List<String>, sourceUrl: String?): DropEntity = DropEntity(
        name = e.summary.take(120),
        brand = brand(e, favoriteBrands),
        releaseAt = e.start,
        priceCents = price(e.summary) ?: price(e.description),
        url = e.url ?: e.description?.let { Regex("""https?://\S+""").find(it)?.value },
        type = type(e).name,
        source = "ICS",
        externalUid = e.uid?.let { "ics:" + it } ?: "ics:${sourceUrl.orEmpty()}|${e.summary}|${e.start}",
    )
}
