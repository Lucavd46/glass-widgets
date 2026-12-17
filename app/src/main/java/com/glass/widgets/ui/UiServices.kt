package com.glass.widgets.ui

import android.content.Context
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.data.AppSettings
import com.glass.widgets.core.data.BuilderLayoutEntity
import com.glass.widgets.core.data.SavedConfigEntity
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.weather.GeoPlace
import com.glass.widgets.core.weather.WeatherSnapshot
import com.glass.widgets.core.weather.WeatherWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Point d'accès unique de l'interface aux données et actions de l'application.
 * Interface pour pouvoir tester l'UI (Robolectric / Compose) avec une implémentation factice,
 * sans DataStore ni Room partagés entre tests.
 */
interface UiServices {
    val settings: Flow<AppSettings>
    /** Instances réellement posées sur l'écran d'accueil (les lignes orphelines sont ignorées). */
    val placedInstances: Flow<List<WidgetInstanceConfig>>
    val savedConfigs: Flow<List<SavedConfigEntity>>
    val builderLayouts: Flow<List<BuilderLayoutEntity>>

    // Préférences
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setAccentColor(argb: Long)
    suspend fun setTextScale(scale: Float)
    suspend fun setHighContrast(v: Boolean)
    suspend fun setReduceMotion(v: Boolean)
    suspend fun setLargeTouchTargets(v: Boolean)
    suspend fun toggleFavorite(typeId: String)
    suspend fun setOnboardingDone()

    // Météo
    suspend fun searchCity(query: String): List<GeoPlace>
    suspend fun setWeatherCity(place: GeoPlace)
    suspend fun setUseDeviceLocation(v: Boolean)
    suspend fun weather(forceRefresh: Boolean = false): Loadable<WeatherSnapshot>

    // Configurations enregistrées
    suspend fun saveConfig(name: String, type: WidgetType, style: WidgetStyle): Long
    suspend fun renameSaved(id: Long, name: String)
    suspend fun setSavedFavorite(id: Long, favorite: Boolean)
    suspend fun duplicateSaved(id: Long): Long?
    suspend fun deleteSaved(id: Long)
    suspend fun exportThemes(ids: Collection<Long>? = null): String
    /** Lève [IllegalArgumentException] si le fichier est invalide. */
    suspend fun importThemes(json: String): Int

    // Compositions du Builder
    suspend fun deleteBuilderLayout(id: Long)

    // Écran d'accueil
    fun isPinSupported(): Boolean
    fun requestPin(type: WidgetType, savedConfigId: Long? = null, builderLayoutId: Long? = null): Boolean

    fun decodeStyle(json: String?): WidgetStyle
}

/** Implémentation réelle, branchée sur [AppContainer]. */
class AppUiServices(context: Context) : UiServices {
    private val ctx = context.applicationContext
    private val c = AppContainer.get(ctx)

    override val settings: Flow<AppSettings> = c.preferences.settings
    override val placedInstances: Flow<List<WidgetInstanceConfig>> = c.widgetConfigs.observeAll().map { list ->
        list.filter { cfg -> runCatching { cfg.appWidgetId in WidgetUpdater.instanceIds(ctx, cfg.type) }.getOrDefault(false) }
    }
    override val savedConfigs: Flow<List<SavedConfigEntity>> = c.widgetConfigs.observeSaved()
    override val builderLayouts: Flow<List<BuilderLayoutEntity>> = c.coreDb.builderLayouts().observeAll()

    override suspend fun setThemeMode(mode: ThemeMode) { c.preferences.setThemeMode(mode) }
    override suspend fun setAccentColor(argb: Long) { c.preferences.setAccentColor(argb) }
    override suspend fun setTextScale(scale: Float) { c.preferences.setTextScale(scale) }
    override suspend fun setHighContrast(v: Boolean) { c.preferences.setHighContrast(v) }
    override suspend fun setReduceMotion(v: Boolean) { c.preferences.setReduceMotion(v) }
    override suspend fun setLargeTouchTargets(v: Boolean) { c.preferences.setLargeTouchTargets(v) }
    override suspend fun toggleFavorite(typeId: String) { c.preferences.toggleFavorite(typeId) }
    override suspend fun setOnboardingDone() { c.preferences.setOnboardingDone() }

    override suspend fun searchCity(query: String): List<GeoPlace> = c.weather.searchCity(query)
    override suspend fun setWeatherCity(place: GeoPlace) {
        c.preferences.setWeatherCity(place.name, place.latitude, place.longitude)
        refreshWeatherWidgets()
    }
    override suspend fun setUseDeviceLocation(v: Boolean) {
        c.preferences.setUseDeviceLocation(v)
        refreshWeatherWidgets()
    }
    private suspend fun refreshWeatherWidgets() {
        runCatching { c.weather.get(forceRefresh = true) }
        runCatching { WidgetUpdater.updateTypes(ctx, *WeatherWorker.WEATHER_WIDGETS) }
    }
    override suspend fun weather(forceRefresh: Boolean): Loadable<WeatherSnapshot> =
        runCatching { c.weather.get(forceRefresh = forceRefresh) }.getOrElse { Loadable.Error(it.message ?: "Erreur") }

    override suspend fun saveConfig(name: String, type: WidgetType, style: WidgetStyle): Long = c.widgetConfigs.saveConfig(name, type, style)
    override suspend fun renameSaved(id: Long, name: String) {
        val e = c.widgetConfigs.getSaved(id) ?: return
        c.widgetConfigs.updateSaved(e.copy(name = name.trim()))
    }
    override suspend fun setSavedFavorite(id: Long, favorite: Boolean) {
        val e = c.widgetConfigs.getSaved(id) ?: return
        c.widgetConfigs.updateSaved(e.copy(favorite = favorite))
    }
    override suspend fun duplicateSaved(id: Long): Long? = c.widgetConfigs.duplicateSaved(id)
    override suspend fun deleteSaved(id: Long) = c.widgetConfigs.deleteSaved(id)
    override suspend fun exportThemes(ids: Collection<Long>?): String = withContext(Dispatchers.IO) {
        val all = ids?.mapNotNull { c.widgetConfigs.getSaved(it) } ?: c.coreDb.savedConfigs().observeAll().first()
        c.widgetConfigs.exportThemes(all)
    }
    override suspend fun importThemes(json: String): Int = c.widgetConfigs.importThemes(json)

    override suspend fun deleteBuilderLayout(id: Long) {
        c.coreDb.builderLayouts().delete(id)
        runCatching { WidgetUpdater.updateType(ctx, WidgetType.CUSTOM) }
    }

    override fun isPinSupported(): Boolean = WidgetUpdater.isPinSupported(ctx)
    override fun requestPin(type: WidgetType, savedConfigId: Long?, builderLayoutId: Long?): Boolean =
        runCatching { WidgetUpdater.requestPin(ctx, type, savedConfigId, builderLayoutId) }.getOrDefault(false)

    override fun decodeStyle(json: String?): WidgetStyle = c.widgetConfigs.decodeStyle(json)
}
