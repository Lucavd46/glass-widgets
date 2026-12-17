package com.glass.widgets.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.glass.widgets.core.style.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.appPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "app_prefs")

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.AUTO,
    /** Échelle du texte de l'application (accessibilité). */
    val textScale: Float = 1f,
    val highContrast: Boolean = false,
    val reduceMotion: Boolean = false,
    val largeTouchTargets: Boolean = true,
    val accentColor: Long = 0xFF5AA9FF,
    val favoriteTypes: Set<String> = emptySet(),
    val weatherCityName: String? = null,
    val weatherLat: Double? = null,
    val weatherLon: Double? = null,
    val useDeviceLocation: Boolean = false,
    val onboardingDone: Boolean = false,
)

/** Préférences globales de l'application (DataStore). */
class AppPreferences(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme_mode")
        val textScale = floatPreferencesKey("text_scale")
        val highContrast = booleanPreferencesKey("high_contrast")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val largeTouch = booleanPreferencesKey("large_touch")
        val accent = stringPreferencesKey("accent")
        val favorites = stringSetPreferencesKey("favorites")
        val city = stringPreferencesKey("weather_city")
        val lat = doublePreferencesKey("weather_lat")
        val lon = doublePreferencesKey("weather_lon")
        val deviceLoc = booleanPreferencesKey("weather_device_loc")
        val onboarding = booleanPreferencesKey("onboarding_done")
    }

    val settings: Flow<AppSettings> = context.appPrefsStore.data.map { p ->
        AppSettings(
            themeMode = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.AUTO,
            textScale = p[K.textScale] ?: 1f,
            highContrast = p[K.highContrast] ?: false,
            reduceMotion = p[K.reduceMotion] ?: false,
            largeTouchTargets = p[K.largeTouch] ?: true,
            accentColor = p[K.accent]?.toLongOrNull() ?: 0xFF5AA9FF,
            favoriteTypes = p[K.favorites] ?: emptySet(),
            weatherCityName = p[K.city],
            weatherLat = p[K.lat],
            weatherLon = p[K.lon],
            useDeviceLocation = p[K.deviceLoc] ?: false,
            onboardingDone = p[K.onboarding] ?: false,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setThemeMode(mode: ThemeMode) = context.appPrefsStore.edit { it[K.theme] = mode.name }
    suspend fun setTextScale(scale: Float) = context.appPrefsStore.edit { it[K.textScale] = scale.coerceIn(0.85f, 1.6f) }
    suspend fun setHighContrast(v: Boolean) = context.appPrefsStore.edit { it[K.highContrast] = v }
    suspend fun setReduceMotion(v: Boolean) = context.appPrefsStore.edit { it[K.reduceMotion] = v }
    suspend fun setLargeTouchTargets(v: Boolean) = context.appPrefsStore.edit { it[K.largeTouch] = v }
    suspend fun setAccentColor(argb: Long) = context.appPrefsStore.edit { it[K.accent] = argb.toString() }
    suspend fun setOnboardingDone() = context.appPrefsStore.edit { it[K.onboarding] = true }
    suspend fun toggleFavorite(typeId: String) = context.appPrefsStore.edit {
        val cur = it[K.favorites] ?: emptySet()
        it[K.favorites] = if (typeId in cur) cur - typeId else cur + typeId
    }
    suspend fun setWeatherCity(name: String, lat: Double, lon: Double) = context.appPrefsStore.edit {
        it[K.city] = name; it[K.lat] = lat; it[K.lon] = lon; it[K.deviceLoc] = false
    }
    suspend fun setUseDeviceLocation(v: Boolean) = context.appPrefsStore.edit { it[K.deviceLoc] = v }
}
