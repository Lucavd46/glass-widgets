package com.glass.widgets.feature.dripr

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DriprRepositoryTest {
    private lateinit var db: DriprDatabase
    private lateinit var repo: DriprRepository
    private var now = 1_800_000_000_000L
    private var autoWeather: WeatherInput? = null

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, DriprDatabase::class.java).allowMainThreadQueries().build()
        val prefs = ctx.getSharedPreferences("test_dripr_${System.nanoTime()}", Context.MODE_PRIVATE)
        repo = DriprRepository(ctx, db, DriprSettings(prefs) { now }, autoWeather = { autoWeather }, clock = { now })
    }

    @After fun tearDown() = db.close()

    private suspend fun basics(): List<Long> = listOf(
        Garment(0, "Tee blanc", GarmentCategory.TSHIRT, 0xFFF5F5F5.toInt()),
        Garment(0, "Baggy denim", GarmentCategory.BAGGY, 0xFF4A6A93.toInt()),
        Garment(0, "AF1", GarmentCategory.SNEAKERS, 0xFFF5F5F5.toInt(), sensitivities = setOf(Sensitivity.BLANC_IMMACULE)),
        Garment(0, "Dunk noire", GarmentCategory.SNEAKERS, 0xFF111111.toInt()),
    ).map { repo.save(it) }

    @Test fun emptyWardrobeDailyIsIncomplete() = runTest {
        val d = repo.daily()
        assertTrue(d.result is GenerationResult.Incomplete)
        assertTrue(d.outfits.isEmpty())
        assertTrue("météo non configurée signalée", !d.weather.known)
    }

    @Test fun saveObserveAndStatus() = runTest {
        val ids = basics()
        assertEquals(4, repo.observeWardrobe().first().size)
        repo.setStatus(listOf(ids[0]), GarmentStatus.SALE)
        assertEquals(GarmentStatus.SALE, repo.garment(ids[0])!!.status)
        assertEquals(1, repo.washAllDirty())
        assertEquals(GarmentStatus.PROPRE, repo.garment(ids[0])!!.status)
    }

    @Test fun wearRecordsHistoryAndLaundry() = runTest {
        basics()
        val best = repo.daily().outfits.first()
        repo.wear(best.outfit, markDirty = true)
        val top = repo.garment(best.outfit.top.id)!!
        assertEquals(1, top.wearCount)
        assertEquals(now, top.lastWornAt)
        assertEquals(GarmentStatus.SALE, top.status)
        assertEquals(GarmentStatus.PROPRE, repo.garment(best.outfit.shoes.id)!!.status)
        assertEquals(1, repo.observeWears(GarmentCategory.SNEAKERS).first().size)
    }

    @Test fun favoritesRoundTrip() = runTest {
        basics()
        val best = repo.daily().outfits.first()
        repo.saveFavorite(best, Occasion.COURS)
        val fav = repo.observeFavorites().first().single()
        val rebuilt = repo.favoriteOutfit(fav)
        assertNotNull(rebuilt)
        assertEquals(best.outfit.key, rebuilt!!.key)
        repo.delete(best.outfit.shoes.id)
        assertEquals(null, repo.favoriteOutfit(fav))
    }

    @Test fun manualWeatherIsUsedWhenForcedOrAsFallback() = runTest {
        repo.settings.manualWeather = WeatherInput(4.0, rainy = true, manual = true)
        assertEquals(4.0, repo.resolveWeather().temperatureC, 0.01)
        autoWeather = WeatherInput(22.0, rainy = false, manual = false)
        assertEquals(22.0, repo.resolveWeather().temperatureC, 0.01)
        repo.settings.forceManualWeather = true
        assertTrue(repo.resolveWeather().manual)
    }

    @Test fun rainyDayAvoidsWhiteSneakers() = runTest {
        basics()
        val d = repo.daily(Occasion.QUOTIDIEN, WeatherInput(15.0, rainy = true, manual = true))
        assertEquals("Dunk noire", d.outfits.first().outfit.shoes.name)
    }

    @Test fun regenerateChangesSeedButStaysDeterministic() = runTest {
        basics()
        val a = repo.daily().seed
        assertEquals(a, repo.daily().seed)
        repo.settings.regenerate()
        assertTrue(repo.daily().seed != a)
        now += 86_400_000L
        assertEquals(0, repo.settings.regenerations)
    }

    @Test fun exportImportMergesWithoutDuplicates() = runTest {
        basics()
        repo.saveFavorite(repo.daily().outfits.first(), Occasion.QUOTIDIEN)
        val export = repo.buildExport(includePhotos = false)
        val json = DriprExchange.encode(export)

        // Ré-import dans le même dressing : tout est doublon.
        val same = repo.applyImport(DriprExchange.decode(json))
        assertEquals(0, same.added)
        assertEquals(4, same.skipped)

        // Import dans un dressing vide (autre base).
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db2 = Room.inMemoryDatabaseBuilder(ctx, DriprDatabase::class.java).allowMainThreadQueries().build()
        val repo2 = DriprRepository(ctx, db2, DriprSettings(ctx.getSharedPreferences("t2_${System.nanoTime()}", Context.MODE_PRIVATE)) { now }, clock = { now })
        val port = object : DriprSyncPort {
            override val label = "mémoire"
            override suspend fun push(export: WardrobeExport) = Unit
            override suspend fun pull() = DriprExchange.decode(json)
        }
        val r = repo2.importFrom(port)
        assertEquals(4, r.added)
        assertEquals(1, r.favoritesAdded)
        assertEquals(4, repo2.wardrobe().size)
        db2.close()
    }
}
