package com.glass.widgets.feature.memories

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MemoriesRepositoryTest {
    private lateinit var db: MemoriesDatabase
    private lateinit var repo: MemoriesRepository
    private val files = FakeFiles()
    private var now = 1_000L
    private var changes = 0

    class FakeFiles : PhotoFiles {
        val deleted = mutableListOf<String>()
        var n = 0
        /** uri "bad" → import impossible ; "t<ms>" → date EXIF. */
        override suspend fun import(uri: Uri): ImportedPhoto? {
            val s = uri.toString()
            if (s.contains("bad")) return null
            return ImportedPhoto("/private/w2_memories/${n++}.jpg", s.substringAfter("t=", "").toLongOrNull())
        }
        override fun delete(path: String) { deleted += path }
    }

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), MemoriesDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = MemoriesRepository(db, files, onChanged = { changes++ }, clock = { now })
    }

    @After fun tearDown() = db.close()

    @Test fun albumsImportAndOrderByCaptureDate() = runTest {
        assertNull(repo.createAlbum("   "))
        val a = repo.createAlbum("Vacances")!!
        val n = repo.importPhotos(a, listOf(Uri.parse("content://p/1?t=3000"), Uri.parse("content://p/bad"), Uri.parse("content://p/2?t=1000"), Uri.parse("content://p/3")))
        assertEquals(3, n) // la photo illisible est ignorée
        val photos = repo.photosFor(a)
        // Tri par date de prise de vue (ou d'ajout) : t=1000, puis ajout à 1002 (sans EXIF), puis t=3000.
        assertEquals(listOf(1000L, null, 3000L), photos.map { it.takenAt })
        assertEquals(1, repo.observeAlbums().first().size)
        assertEquals(3, repo.observeAlbums().first().single().count)
        assertTrue(changes > 0)
    }

    @Test fun importIntoMissingAlbumDoesNothing() = runTest {
        assertEquals(0, repo.importPhotos(42, listOf(Uri.parse("content://p/1"))))
    }

    @Test fun deletingPhotoRemovesPrivateFile() = runTest {
        val a = repo.createAlbum("A")!!
        repo.importPhotos(a, listOf(Uri.parse("content://p/1"), Uri.parse("content://p/2")))
        val first = repo.photosFor(a).first()
        repo.deletePhoto(first.id)
        assertEquals(listOf(first.path), files.deleted)
        assertEquals(1, repo.photosFor(a).size)
    }

    @Test fun deletingAlbumCascadesAndCleansFiles() = runTest {
        val a = repo.createAlbum("A")!!
        val b = repo.createAlbum("B")!!
        repo.importPhotos(a, listOf(Uri.parse("content://p/1"), Uri.parse("content://p/2")))
        repo.importPhotos(b, listOf(Uri.parse("content://p/3")))
        repo.deleteAlbum(a)
        assertEquals(2, files.deleted.size)
        assertTrue(repo.photosFor(a).all { it.albumId == b }) // album supprimé → repli sur toutes les photos
        assertEquals(1, repo.photosFor(null).size)
        assertEquals(listOf("B"), repo.albums().map { it.name })
    }

    @Test fun cropValuesAreClampedOnSave() = runTest {
        val a = repo.createAlbum("A")!!
        repo.importPhotos(a, listOf(Uri.parse("content://p/1")))
        val p = repo.photosFor(a).single()
        repo.updatePhoto(p.copy(focusX = 3f, focusY = -1f, zoom = 10f, caption = "x".repeat(100)))
        val saved = repo.photo(p.id)!!
        assertEquals(1f, saved.focusX, 0f)
        assertEquals(0f, saved.focusY, 0f)
        assertEquals(CropMath.MAX_ZOOM, saved.zoom, 0f)
        assertEquals(60, saved.caption.length)
    }

    @Test fun renderedBitmapsStayWithinRemoteViewsLimit() {
        val src = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        val out = MemoriesRender.cropped(src, 900, 900, 0.5f, 0.5f, 1f, 20f)
        assertTrue(out.width <= MemoriesRender.MAX_SIDE && out.height <= MemoriesRender.MAX_SIDE)
        assertEquals(out.width, out.height)
        val mosaic = MemoriesRender.mosaic(List(3) { MemoriesRender.Tile(src, 0.5f, 0.5f, 1f) }, 4, 4, 800, 800, 4f, 8f)
        assertEquals(600, mosaic.width)
    }

    @Test fun eachWidgetInstanceKeepsItsOwnAlbumAndPosition() = runTest {
        val core = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), CoreDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val configs = WidgetConfigRepository(core)
            val a = repo.createAlbum("A")!!
            val b = repo.createAlbum("B")!!
            configs.updateSettings(11, WidgetType.MEMORIES, MemoriesSettings(albumId = a, format = PhotoFormat.POLAROID, index = 2).toMap())
            configs.updateSettings(12, WidgetType.MEMORIES, MemoriesSettings(albumId = b, format = PhotoFormat.MOSAIC).toMap())
            val s11 = MemoriesSettings.from(configs.get(11)!!.settings)
            val s12 = MemoriesSettings.from(configs.get(12)!!.settings)
            assertEquals(a, s11.albumId); assertEquals(PhotoFormat.POLAROID, s11.format); assertEquals(2, s11.index)
            assertEquals(b, s12.albumId); assertEquals(PhotoFormat.MOSAIC, s12.format); assertEquals(0, s12.index)
        } finally { core.close() }
    }
}
