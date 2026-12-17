package com.glass.widgets.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glass.widgets.core.data.AppSettings
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.weather.GeoPlace
import com.glass.widgets.core.weather.WeatherSnapshot
import com.glass.widgets.ui.UiServices
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CitySearchState(
    val query: String = "",
    val searching: Boolean = false,
    val results: List<GeoPlace> = emptyList(),
    /** Message à afficher (aucun résultat, hors ligne…). */
    val info: String? = null,
)

class SettingsViewModel(private val services: UiServices) : ViewModel() {
    val settings: StateFlow<AppSettings?> = services.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setThemeMode(m: ThemeMode) = viewModelScope.launch { services.setThemeMode(m) }
    fun setAccent(argb: Long) = viewModelScope.launch { services.setAccentColor(argb) }
    fun setTextScale(v: Float) = viewModelScope.launch { services.setTextScale(v.coerceIn(MIN_TEXT, MAX_TEXT)) }
    fun setHighContrast(v: Boolean) = viewModelScope.launch { services.setHighContrast(v) }
    fun setReduceMotion(v: Boolean) = viewModelScope.launch { services.setReduceMotion(v) }
    fun setLargeTouch(v: Boolean) = viewModelScope.launch { services.setLargeTouchTargets(v) }

    // ---- Météo ----
    private val _search = MutableStateFlow(CitySearchState())
    val search: StateFlow<CitySearchState> = _search.asStateFlow()
    private var searchJob: Job? = null

    private val _weather = MutableStateFlow<Loadable<WeatherSnapshot>?>(null)
    val weather: StateFlow<Loadable<WeatherSnapshot>?> = _weather.asStateFlow()

    fun refreshWeather(force: Boolean = false) = viewModelScope.launch { _weather.value = services.weather(force) }

    /** Saisie : recherche automatique après une courte pause (≥ 2 caractères). */
    fun setQuery(q: String) {
        _search.value = _search.value.copy(query = q, info = null)
        searchJob?.cancel()
        if (q.trim().length < 2) { _search.value = _search.value.copy(results = emptyList(), searching = false); return }
        searchJob = viewModelScope.launch { delay(450); runSearch(q) }
    }

    fun searchNow() {
        searchJob?.cancel()
        val q = _search.value.query
        if (q.isBlank()) { _search.value = _search.value.copy(info = "Saisissez le nom d'une ville."); return }
        searchJob = viewModelScope.launch { runSearch(q) }
    }

    private suspend fun runSearch(q: String) {
        _search.value = _search.value.copy(searching = true, info = null)
        val r = runCatching { services.searchCity(q) }
        _search.value = r.fold(
            onSuccess = { list -> _search.value.copy(searching = false, results = list, info = if (list.isEmpty()) "Aucune ville trouvée pour « ${q.trim()} »." else null) },
            onFailure = { _search.value.copy(searching = false, results = emptyList(), info = "Recherche impossible : vérifiez votre connexion internet.") },
        )
    }

    fun chooseCity(place: GeoPlace) = viewModelScope.launch {
        services.setWeatherCity(place)
        _search.value = CitySearchState(info = "Ville enregistrée : ${place.label}")
        _weather.value = services.weather()
    }

    fun useDeviceLocation(v: Boolean) = viewModelScope.launch {
        services.setUseDeviceLocation(v)
        _weather.value = services.weather()
    }

    companion object {
        const val MIN_TEXT = 0.85f
        const val MAX_TEXT = 1.6f
    }
}
