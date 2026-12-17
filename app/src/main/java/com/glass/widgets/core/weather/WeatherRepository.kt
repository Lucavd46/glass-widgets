package com.glass.widgets.core.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.glass.widgets.core.data.AppPreferences
import com.glass.widgets.core.util.AppJson
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.util.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.Locale

/**
 * Météo locale via Open-Meteo, avec cache disque.
 * - Pas de ville ni de localisation autorisée → [Loadable.NotConfigured] (le widget invite à configurer).
 * - Hors ligne → dernière valeur en cache marquée `stale`.
 */
class WeatherRepository(
    private val context: Context,
    private val prefs: AppPreferences,
    private val forecastApi: OpenMeteoApi,
    private val geocodingApi: GeocodingApi,
    private val cacheFile: File = File(context.filesDir, "weather_cache.json"),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    fun cached(): WeatherSnapshot? = runCatching {
        if (cacheFile.exists()) AppJson.decodeFromString<WeatherSnapshot>(cacheFile.readText()) else null
    }.getOrNull()

    /** Retourne la météo, en utilisant le cache s'il a moins de [maxAgeMs]. */
    suspend fun get(maxAgeMs: Long = 30 * 60_000L, forceRefresh: Boolean = false): Loadable<WeatherSnapshot> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val place = resolvePlace() ?: return@withContext cached()?.let { Loadable.Ready(it, it.fetchedAt, stale = true) } ?: Loadable.NotConfigured
            val cache = cached()
            val sameSpot = cache != null && kotlin.math.abs(cache.lat - place.lat) < 0.05 && kotlin.math.abs(cache.lon - place.lon) < 0.05
            if (!forceRefresh && sameSpot && clock() - cache!!.fetchedAt < maxAgeMs) {
                return@withContext Loadable.Ready(cache, cache.fetchedAt, stale = false)
            }
            if (!Network.isOnline(context)) {
                return@withContext if (cache != null) Loadable.Ready(cache, cache.fetchedAt, stale = true) else Loadable.Error("Hors ligne")
            }
            runCatching { fetch(place) }.fold(
                onSuccess = { snap ->
                    runCatching { cacheFile.writeText(AppJson.encodeToString(snap)) }
                    Loadable.Ready(snap, snap.fetchedAt, stale = false)
                },
                onFailure = { e ->
                    if (cache != null) Loadable.Ready(cache, cache.fetchedAt, stale = true) else Loadable.Error(e.message ?: "Erreur réseau")
                },
            )
        }
    }

    suspend fun searchCity(query: String): List<GeoPlace> = withContext(Dispatchers.IO) {
        if (query.isBlank()) emptyList() else geocodingApi.search(query.trim()).results
    }

    data class Place(val name: String, val lat: Double, val lon: Double)

    private suspend fun resolvePlace(): Place? {
        val s = prefs.current()
        if (s.useDeviceLocation) deviceLocation()?.let { loc ->
            return Place(reverseGeocode(loc) ?: "Position actuelle", loc.latitude, loc.longitude)
        }
        if (s.weatherLat != null && s.weatherLon != null) return Place(s.weatherCityName ?: "Ville", s.weatherLat, s.weatherLon)
        return null
    }

    @SuppressLint("MissingPermission")
    private fun deviceLocation(): Location? {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        return listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocode(loc: Location): String? = runCatching {
        if (!Geocoder.isPresent()) return null
        Geocoder(context, Locale.FRANCE).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()?.locality
    }.getOrNull()

    private suspend fun fetch(place: Place): WeatherSnapshot {
        val r = forecastApi.forecast(place.lat, place.lon)
        return mapResponse(r, place, clock())
    }

    companion object {
        fun mapResponse(r: ForecastResponse, place: Place, now: Long): WeatherSnapshot {
            val cur = r.current ?: error("Réponse météo incomplète")
            val hourly = r.hourly?.let { h ->
                h.time.indices.mapNotNull { i ->
                    val t = h.temperature.getOrNull(i) ?: return@mapNotNull null
                    HourForecast(h.time[i] * 1000, t, h.code.getOrNull(i) ?: 0, h.precipitation.getOrNull(i))
                }.filter { it.epochMillis >= now - 3_600_000 }.take(24)
            } ?: emptyList()
            val daily = r.daily?.let { d ->
                d.time.indices.mapNotNull { i ->
                    DayForecast(d.time[i] * 1000, d.code.getOrNull(i) ?: 0, d.min.getOrNull(i) ?: return@mapNotNull null,
                        d.max.getOrNull(i) ?: return@mapNotNull null, d.precipitation.getOrNull(i))
                }
            } ?: emptyList()
            return WeatherSnapshot(
                city = place.name, lat = place.lat, lon = place.lon,
                temperature = cur.temperature, apparent = cur.apparent, code = cur.code, isDay = cur.isDay == 1,
                wind = cur.wind, humidity = cur.humidity, hourly = hourly, daily = daily,
                sunrise = r.daily?.sunrise?.firstOrNull()?.times(1000), sunset = r.daily?.sunset?.firstOrNull()?.times(1000),
                fetchedAt = now,
            )
        }
    }
}
