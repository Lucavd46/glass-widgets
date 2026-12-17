package com.glass.widgets.ui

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
import kotlinx.coroutines.flow.MutableStateFlow

/** Implémentation en mémoire de [UiServices] pour les tests (aucun DataStore / Room partagé). */
open class FakeUiServices(initial: AppSettings = AppSettings(onboardingDone = true, reduceMotion = true)) : UiServices {
    override val settings = MutableStateFlow(initial)
    override val placedInstances = MutableStateFlow<List<WidgetInstanceConfig>>(emptyList())
    override val savedConfigs = MutableStateFlow<List<SavedConfigEntity>>(emptyList())
    override val builderLayouts = MutableStateFlow<List<BuilderLayoutEntity>>(emptyList())

    var pinSupported = true
    val pinRequests = mutableListOf<Triple<WidgetType, Long?, Long?>>()
    var cityResults: List<GeoPlace> = emptyList()
    var cityFailure: Throwable? = null
    var importImpl: suspend (String) -> Int = { throw IllegalArgumentException("Fichier de thème invalide") }
    private var nextId = 100L

    private fun edit(f: (AppSettings) -> AppSettings) { settings.value = f(settings.value) }

    override suspend fun setThemeMode(mode: ThemeMode) = edit { it.copy(themeMode = mode) }
    override suspend fun setAccentColor(argb: Long) = edit { it.copy(accentColor = argb) }
    override suspend fun setTextScale(scale: Float) = edit { it.copy(textScale = scale) }
    override suspend fun setHighContrast(v: Boolean) = edit { it.copy(highContrast = v) }
    override suspend fun setReduceMotion(v: Boolean) = edit { it.copy(reduceMotion = v) }
    override suspend fun setLargeTouchTargets(v: Boolean) = edit { it.copy(largeTouchTargets = v) }
    override suspend fun toggleFavorite(typeId: String) = edit {
        it.copy(favoriteTypes = if (typeId in it.favoriteTypes) it.favoriteTypes - typeId else it.favoriteTypes + typeId)
    }
    override suspend fun setOnboardingDone() = edit { it.copy(onboardingDone = true) }

    override suspend fun searchCity(query: String): List<GeoPlace> { cityFailure?.let { throw it }; return cityResults }
    override suspend fun setWeatherCity(place: GeoPlace) = edit { it.copy(weatherCityName = place.name, weatherLat = place.latitude, weatherLon = place.longitude, useDeviceLocation = false) }
    override suspend fun setUseDeviceLocation(v: Boolean) = edit { it.copy(useDeviceLocation = v) }
    override suspend fun weather(forceRefresh: Boolean): Loadable<WeatherSnapshot> =
        if (settings.value.weatherLat == null) Loadable.NotConfigured else Loadable.Error("Hors ligne")

    override suspend fun saveConfig(name: String, type: WidgetType, style: WidgetStyle): Long {
        val id = nextId++
        savedConfigs.value = savedConfigs.value + SavedConfigEntity(id = id, typeId = type.id, name = name, styleJson = "{}")
        return id
    }
    override suspend fun renameSaved(id: Long, name: String) {
        savedConfigs.value = savedConfigs.value.map { if (it.id == id) it.copy(name = name) else it }
    }
    override suspend fun setSavedFavorite(id: Long, favorite: Boolean) {
        savedConfigs.value = savedConfigs.value.map { if (it.id == id) it.copy(favorite = favorite) else it }
    }
    override suspend fun duplicateSaved(id: Long): Long? {
        val src = savedConfigs.value.firstOrNull { it.id == id } ?: return null
        val nid = nextId++
        savedConfigs.value = savedConfigs.value + src.copy(id = nid, name = src.name + " (copie)")
        return nid
    }
    override suspend fun deleteSaved(id: Long) { savedConfigs.value = savedConfigs.value.filterNot { it.id == id } }
    override suspend fun exportThemes(ids: Collection<Long>?): String = "{}"
    override suspend fun importThemes(json: String): Int = importImpl(json)
    override suspend fun deleteBuilderLayout(id: Long) { builderLayouts.value = builderLayouts.value.filterNot { it.id == id } }

    override fun isPinSupported(): Boolean = pinSupported
    override fun requestPin(type: WidgetType, savedConfigId: Long?, builderLayoutId: Long?): Boolean {
        pinRequests += Triple(type, savedConfigId, builderLayoutId)
        return pinSupported
    }
    override fun decodeStyle(json: String?): WidgetStyle = WidgetStyle.Default
}
