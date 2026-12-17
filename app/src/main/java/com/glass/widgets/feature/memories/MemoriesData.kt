package com.glass.widgets.feature.memories

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import com.glass.widgets.core.util.ImageLoading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale

@Entity(tableName = "w2_albums")
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "w2_photos",
    foreignKeys = [ForeignKey(AlbumEntity::class, ["id"], ["albumId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("albumId")],
)
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val albumId: Long,
    /** Copie privée de la photo (survit au redémarrage, aucune permission d'URI). */
    val path: String,
    val caption: String = "",
    /** Date de prise de vue (EXIF) si connue. */
    val takenAt: Long? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val focusX: Float = 0.5f,
    val focusY: Float = 0.5f,
    val zoom: Float = 1f,
)

data class AlbumWithCount(val id: Long, val name: String, val createdAt: Long, val count: Int)

@Dao
interface MemoriesDao {
    @Query("SELECT a.id, a.name, a.createdAt, (SELECT COUNT(*) FROM w2_photos p WHERE p.albumId = a.id) AS count FROM w2_albums a ORDER BY a.createdAt ASC")
    fun observeAlbums(): Flow<List<AlbumWithCount>>
    @Query("SELECT * FROM w2_albums ORDER BY createdAt ASC") suspend fun albums(): List<AlbumEntity>
    @Query("SELECT * FROM w2_albums WHERE id = :id") suspend fun album(id: Long): AlbumEntity?
    @Insert suspend fun insertAlbum(a: AlbumEntity): Long
    @Update suspend fun updateAlbum(a: AlbumEntity)
    @Query("DELETE FROM w2_albums WHERE id = :id") suspend fun deleteAlbum(id: Long)

    @Query("SELECT * FROM w2_photos WHERE albumId = :albumId ORDER BY COALESCE(takenAt, addedAt) ASC, id ASC")
    suspend fun photos(albumId: Long): List<PhotoEntity>
    @Query("SELECT * FROM w2_photos ORDER BY COALESCE(takenAt, addedAt) ASC, id ASC") suspend fun allPhotos(): List<PhotoEntity>
    @Query("SELECT * FROM w2_photos WHERE albumId = :albumId ORDER BY COALESCE(takenAt, addedAt) ASC, id ASC")
    fun observePhotos(albumId: Long): Flow<List<PhotoEntity>>
    @Query("SELECT * FROM w2_photos WHERE id = :id") suspend fun photo(id: Long): PhotoEntity?
    @Insert suspend fun insertPhoto(p: PhotoEntity): Long
    @Update suspend fun updatePhoto(p: PhotoEntity)
    @Query("DELETE FROM w2_photos WHERE id = :id") suspend fun deletePhoto(id: Long)
}

@Database(entities = [AlbumEntity::class, PhotoEntity::class], version = 1, exportSchema = false)
abstract class MemoriesDatabase : RoomDatabase() {
    abstract fun dao(): MemoriesDao

    companion object {
        @Volatile private var instance: MemoriesDatabase? = null
        fun get(context: Context): MemoriesDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, MemoriesDatabase::class.java, "w2_memories.db").build().also { instance = it }
        }
    }
}

data class ImportedPhoto(val path: String, val takenAt: Long?)

/** Accès aux fichiers (copie privée / suppression) — remplaçable dans les tests. */
interface PhotoFiles {
    suspend fun import(uri: Uri): ImportedPhoto?
    fun delete(path: String)
}

class AndroidPhotoFiles(private val context: Context) : PhotoFiles {
    override suspend fun import(uri: Uri): ImportedPhoto? = withContext(Dispatchers.IO) {
        val path = ImageLoading.importToPrivateStorage(context, uri, FOLDER, maxSide = 1440) ?: return@withContext null
        val taken = runCatching {
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) }
                ?.let { SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(it)?.time }
        }.getOrNull()
        ImportedPhoto(path, taken)
    }

    override fun delete(path: String) = ImageLoading.deletePrivate(path)

    companion object { const val FOLDER = "w2_memories" }
}

class MemoriesRepository(
    db: MemoriesDatabase,
    private val files: PhotoFiles,
    private val onChanged: suspend () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.dao()

    fun observeAlbums(): Flow<List<AlbumWithCount>> = dao.observeAlbums()
    suspend fun albums(): List<AlbumEntity> = dao.albums()
    fun observePhotos(albumId: Long): Flow<List<PhotoEntity>> = dao.observePhotos(albumId)

    /** Photos à afficher pour une instance : l'album choisi, ou toutes si aucun / album supprimé. */
    suspend fun photosFor(albumId: Long?): List<PhotoEntity> =
        if (albumId != null && dao.album(albumId) != null) dao.photos(albumId) else dao.allPhotos()

    suspend fun photo(id: Long) = dao.photo(id)

    suspend fun createAlbum(name: String): Long? {
        val n = name.trim().take(40)
        if (n.isEmpty()) return null
        return dao.insertAlbum(AlbumEntity(name = n, createdAt = clock())).also { onChanged() }
    }

    suspend fun renameAlbum(id: Long, name: String) {
        val n = name.trim().take(40)
        val a = dao.album(id) ?: return
        if (n.isEmpty()) return
        dao.updateAlbum(a.copy(name = n)); onChanged()
    }

    /** Supprime l'album, ses photos et leurs fichiers privés. */
    suspend fun deleteAlbum(id: Long) {
        dao.photos(id).forEach { files.delete(it.path) }
        dao.deleteAlbum(id) // cascade sur les photos
        onChanged()
    }

    /** Importe les photos choisies (Photo Picker) ; renvoie le nombre réellement importé. */
    suspend fun importPhotos(albumId: Long, uris: List<Uri>): Int {
        if (dao.album(albumId) == null) return 0
        var n = 0
        uris.forEach { uri ->
            val imported = runCatching { files.import(uri) }.getOrNull() ?: return@forEach
            dao.insertPhoto(PhotoEntity(albumId = albumId, path = imported.path, takenAt = imported.takenAt, addedAt = clock() + n))
            n++
        }
        if (n > 0) onChanged()
        return n
    }

    suspend fun updatePhoto(p: PhotoEntity) {
        dao.updatePhoto(p.copy(
            caption = p.caption.take(60),
            focusX = p.focusX.coerceIn(0f, 1f), focusY = p.focusY.coerceIn(0f, 1f),
            zoom = p.zoom.coerceIn(CropMath.MIN_ZOOM, CropMath.MAX_ZOOM),
        ))
        onChanged()
    }

    suspend fun deletePhoto(id: Long) {
        val p = dao.photo(id) ?: return
        files.delete(p.path)
        dao.deletePhoto(id)
        onChanged()
    }

    companion object {
        @Volatile private var instance: MemoriesRepository? = null
        fun get(context: Context): MemoriesRepository = instance ?: synchronized(this) {
            val app = context.applicationContext
            instance ?: MemoriesRepository(MemoriesDatabase.get(app), AndroidPhotoFiles(app), onChanged = {
                com.glass.widgets.feature.focus.common.W2Refresh.refresh(app, MemoriesWidget())
            }).also { instance = it }
        }
    }
}
