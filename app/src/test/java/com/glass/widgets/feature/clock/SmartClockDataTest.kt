package com.glass.widgets.feature.clock

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.AppPreferences
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.AppJson
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.weather.ForecastResponse
import com.glass.widgets.core.weather.GeocodingApi
import com.glass.widgets.core.weather.GeocodingResponse
import com.glass.widgets.core.weather.OpenMeteoApi
import com.glass.widgets.core.weather.WeatherRepository
import com.glass.widgets.core.weather.WeatherSnapshot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
// Application nue : évite les tâches WorkManager planifiées par GlassApp.onCreate, qui fuient entre les tests.
@Config(sdk = [34], application = Application::class)
class SmartClockDataTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: CoreDatabase
    private lateinit var configs: WidgetConfigRepository
    private lateinit var cacheFile: File

    /** API qui échoue toujours (réseau coupé / serveur injoignable). */
    private val failingForecast = object : OpenMeteoApi {
        override suspend fun forecast(lat: Double, lon: Double, current: String, hourly: String, daily: String, timezone: String,
                                      days: Int, timeformat: String): ForecastResponse = throw IOException("offline")
    }
    private val noGeocoding = object : GeocodingApi {
        override suspend fun search(name: String, count: Int, language: String, format: String) = GeocodingResponse()
    }

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, CoreDatabase::class.java).allowMainThreadQueries().build()
        configs = WidgetConfigRepository(db)
        cacheFile = File(context.cacheDir, "w1_weather_test.json").also { it.delete() }
    }

    @After fun tearDown() { db.close(); cacheFile.delete() }

    private fun snapshot(fetchedAt: Long) = WeatherSnapshot("Nancy", 48.69, 6.18, 7.0, 5.0, 61, true, 12.0, 80.0,
        emptyList(), emptyList(), null, null, fetchedAt)

    @Test fun offlineUsesCacheMarkedStale() = runTest {
        val prefs = AppPreferences(context)
        prefs.setWeatherCity("Nancy", 48.69, 6.18)
        val fetchedAt = 1_000_000L
        cacheFile.writeText(AppJson.encodeToString(snapshot(fetchedAt)))
        val repo = WeatherRepository(context, prefs, failingForecast, noGeocoding, cacheFile, clock = { fetchedAt + 6 * 3_600_000L })
        val cfg = configs.getOrCreate(10, WidgetType.SMART_CLOCK)
        val data = ClockDataLoader.load(repo, cfg, fetchedAt + 6 * 3_600_000L)
        val w = data.weather
        assertTrue("attendu : cache hors ligne, obtenu $w", w is Loadable.Ready)
        w as Loadable.Ready
        assertTrue(w.stale)
        assertEquals("Nancy", w.value.city)
        assertEquals(fetchedAt, w.fetchedAt)
    }

    @Test fun offlineWithoutCacheIsAnErrorNotFakeData() = runTest {
        val prefs = AppPreferences(context)
        prefs.setWeatherCity("Nancy", 48.69, 6.18)
        val repo = WeatherRepository(context, prefs, failingForecast, noGeocoding, cacheFile, clock = { 5L })
        val data = ClockDataLoader.load(repo, configs.getOrCreate(11, WidgetType.SMART_CLOCK), 5L)
        assertTrue(data.weather is Loadable.Error)
        assertEquals("Météo indisponible", ClockFormat.statusText(data.weather))
    }

    @Test fun eachInstanceKeepsItsOwnOptions() = runTest {
        val prefs = AppPreferences(context)
        val repo = WeatherRepository(context, prefs, failingForecast, noGeocoding, cacheFile)
        configs.getOrCreate(1, WidgetType.SMART_CLOCK)
        configs.getOrCreate(2, WidgetType.SMART_CLOCK)
        configs.updateSettings(1, WidgetType.SMART_CLOCK, ClockOptions(showForecast = false, hourFormat = HourFormat.H24).toSettings())
        configs.updateSettings(2, WidgetType.SMART_CLOCK, ClockOptions(dynamicAppearance = true, hourFormat = HourFormat.H12).toSettings())
        val a = ClockDataLoader.load(repo, configs.get(1)!!, 0).options
        val b = ClockDataLoader.load(repo, configs.get(2)!!, 0).options
        assertFalse(a.showForecast); assertEquals(HourFormat.H24, a.hourFormat); assertFalse(a.dynamicAppearance)
        assertTrue(b.showForecast); assertEquals(HourFormat.H12, b.hourFormat); assertTrue(b.dynamicAppearance)
    }
}
