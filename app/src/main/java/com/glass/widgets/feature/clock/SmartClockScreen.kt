package com.glass.widgets.feature.clock

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.data.AppPreferences
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.weather.GeoPlace
import com.glass.widgets.core.weather.WeatherCodes
import com.glass.widgets.core.weather.WeatherRepository
import com.glass.widgets.core.weather.WeatherSnapshot
import com.glass.widgets.core.weather.WeatherWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

object SmartClockFeature {
    val screen: FeatureScreen = FeatureScreen { appWidgetId, onBack -> SmartClockScreen(appWidgetId, onBack) }
}

data class ClockUiState(
    val query: String = "",
    val searching: Boolean = false,
    val results: List<GeoPlace> = emptyList(),
    val searchError: String? = null,
    val weather: Loadable<WeatherSnapshot>? = null,
    val refreshing: Boolean = false,
    val usingDeviceLocation: Boolean = false,
    val cityName: String? = null,
    val message: String? = null,
    val options: ClockOptions = ClockOptions(),
)

class SmartClockViewModel(
    private val weather: WeatherRepository,
    private val prefs: AppPreferences,
    private val configs: WidgetConfigRepository,
    private val onWeatherChanged: suspend () -> Unit,
    private val onInstanceChanged: suspend (Int) -> Unit,
) : ViewModel() {
    private val _state = MutableStateFlow(ClockUiState())
    val state: StateFlow<ClockUiState> = _state.asStateFlow()
    private var instanceId: Int? = null

    init { refresh(force = false) }

    fun selectInstance(id: Int?) {
        instanceId = id
        viewModelScope.launch {
            val opts = id?.let { ClockOptions.from(configs.getOrCreate(it, WidgetType.SMART_CLOCK).settings) } ?: ClockOptions()
            _state.update { it.copy(options = opts) }
        }
    }

    fun onQuery(q: String) = _state.update { it.copy(query = q, searchError = null) }

    fun search() {
        val q = _state.value.query.trim()
        if (q.length < 2) { _state.update { it.copy(searchError = "Saisissez au moins 2 lettres.") }; return }
        _state.update { it.copy(searching = true, searchError = null) }
        viewModelScope.launch {
            val r = runCatching { weather.searchCity(q) }
            _state.update {
                it.copy(
                    searching = false,
                    results = r.getOrDefault(emptyList()),
                    searchError = when {
                        r.isFailure -> "Recherche impossible (connexion ?)."
                        r.getOrNull().isNullOrEmpty() -> "Aucune ville trouvée pour « $q »."
                        else -> null
                    },
                )
            }
        }
    }

    fun choose(place: GeoPlace) {
        viewModelScope.launch {
            prefs.setWeatherCity(place.label, place.latitude, place.longitude)
            _state.update { it.copy(results = emptyList(), query = "", message = "Ville choisie : ${place.name}") }
            refresh(force = true)
        }
    }

    fun setDeviceLocation(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setUseDeviceLocation(enabled)
            refresh(force = true)
        }
    }

    fun locationDenied(permanently: Boolean) = _state.update {
        it.copy(message = if (permanently) "Localisation refusée. Vous pouvez l'autoriser dans les réglages ou choisir une ville."
        else "Localisation refusée : choisissez une ville manuellement.")
    }

    fun refresh(force: Boolean) {
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val w = runCatching { weather.get(forceRefresh = force) }.getOrElse { Loadable.Error(it.message ?: "Erreur") }
            val s = prefs.current()
            _state.update { it.copy(weather = w, refreshing = false, usingDeviceLocation = s.useDeviceLocation, cityName = s.weatherCityName) }
            if (force) runCatching { onWeatherChanged() }
        }
    }

    fun setOptions(options: ClockOptions) {
        _state.update { it.copy(options = options) }
        val id = instanceId ?: return
        viewModelScope.launch {
            configs.updateSettings(id, WidgetType.SMART_CLOCK, options.toSettings())
            runCatching { onInstanceChanged(id) }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SmartClockScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val t = Glass.tokens
    val vm: SmartClockViewModel = viewModel(
        key = "smart_clock_${appWidgetId ?: 0}",
        factory = viewModelFactory {
            initializer {
                val c = AppContainer.get(context)
                SmartClockViewModel(c.weather, c.preferences, c.widgetConfigs,
                    onWeatherChanged = { WidgetUpdater.updateTypes(context.applicationContext, *WeatherWorker.WEATHER_WIDGETS) },
                    onInstanceChanged = { WidgetUpdater.updateInstance(context.applicationContext, it) })
            }
        },
    )
    val state by vm.state.collectAsState()
    val (ids, selected) = rememberInstanceSelection(WidgetType.SMART_CLOCK, appWidgetId)
    LaunchedEffect(selected.value) { vm.selectInstance(selected.value) }
    var explain by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setDeviceLocation(true)
        else {
            val act = context.findActivity()
            val permanently = act != null && !ActivityCompat.shouldShowRequestPermissionRationale(act, Manifest.permission.ACCESS_COARSE_LOCATION)
            vm.locationDenied(permanently)
        }
    }
    if (explain) W1ExplainDialog(
        title = "Utiliser votre position ?",
        message = "Smart Clock utilise votre position approximative (à quelques kilomètres près) uniquement pour afficher la météo locale. " +
            "Elle est uniquement transmise au service météo Open-Meteo pour obtenir les prévisions. Vous pouvez aussi choisir une ville.",
        confirm = "Autoriser",
        onConfirm = { explain = false; launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
        onDismiss = { explain = false },
    )

    W1ScreenScaffold("Smart Clock", onBack) {
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Météo actuelle")
                Spacer(Modifier.padding(4.dp))
                when (val w = state.weather) {
                    null -> W1Body("Chargement…", secondary = true)
                    Loadable.NotConfigured -> W1Body("Aucune ville choisie : recherchez une ville ou utilisez votre position.", secondary = true)
                    is Loadable.Error -> W1Body("Météo indisponible : ${w.message}", secondary = true)
                    is Loadable.Ready -> {
                        val s = w.value
                        Text("${WeatherCodes.emoji(s.code, s.isDay)} ${ClockFormat.temperature(s.temperature)} · ${s.description}",
                            style = MaterialTheme.typography.headlineMedium, color = t.onGlass)
                        W1Body(s.city)
                        if (w.stale) W1Body(ClockFormat.staleLabel(w.fetchedAt), secondary = true)
                    }
                }
                Spacer(Modifier.padding(6.dp))
                GlassButton(if (state.refreshing) "Actualisation…" else "Actualiser", onClick = { vm.refresh(force = true) },
                    icon = Icons.Filled.Refresh, primary = false, enabled = !state.refreshing)
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Ville")
                state.cityName?.let { W1Body("Ville enregistrée : $it", secondary = true) }
                Spacer(Modifier.padding(4.dp))
                OutlinedTextField(
                    value = state.query, onValueChange = vm::onQuery, singleLine = true,
                    label = { Text("Rechercher une ville") }, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.padding(4.dp))
                GlassButton(if (state.searching) "Recherche…" else "Rechercher", onClick = vm::search, icon = Icons.Filled.Search, enabled = !state.searching)
                state.searchError?.let { Spacer(Modifier.padding(4.dp)); W1Body(it, secondary = true) }
            }
        }
        items(state.results, key = { "${it.latitude},${it.longitude}" }) { place ->
            GlassCard(Modifier.fillMaxWidth(), onClick = { vm.choose(place) }, onClickLabel = "Choisir ${place.name}") {
                W1Body(place.label)
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Ma position")
                W1Body(if (state.usingDeviceLocation) "La météo suit votre position approximative." else "Désactivée : la ville choisie est utilisée.", secondary = true)
                Spacer(Modifier.padding(4.dp))
                if (state.usingDeviceLocation) {
                    GlassButton("Ne plus utiliser ma position", onClick = { vm.setDeviceLocation(false) }, primary = false)
                } else {
                    GlassButton("Utiliser ma position", icon = Icons.Filled.MyLocation, onClick = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        if (granted) vm.setDeviceLocation(true) else explain = true
                    })
                }
                state.message?.let { msg ->
                    Spacer(Modifier.padding(4.dp))
                    W1Body(msg, secondary = true)
                    if (msg.contains("réglages")) {
                        Text("Ouvrir les réglages de l'application", color = t.accent,
                            modifier = Modifier.heightIn(min = 48.dp).padding(vertical = 12.dp)
                                .clickable(role = Role.Button) { W1Intents.safeStart(context, W1Intents.appDetails(context)) })
                    }
                }
            }
        }
        item { W1InstancePicker(WidgetType.SMART_CLOCK, ids, selected.value, { selected.value = it }, fromWidget = appWidgetId != null) }
        if (selected.value != null) item {
            val o = state.options
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Options de ce widget")
                W1ToggleRow("Prévisions", o.showForecast, { vm.setOptions(o.copy(showForecast = it)) },
                    supporting = "Heure par heure (4×2) et sur plusieurs jours (4×4)")
                W1ToggleRow("Apparence dynamique", o.dynamicAppearance, { vm.setOptions(o.copy(dynamicAppearance = it)) },
                    supporting = "Dégradé selon le moment de la journée et la météo (remplace les couleurs du style)")
                Spacer(Modifier.padding(4.dp))
                W1Body("Format de l'heure", secondary = true)
                Spacer(Modifier.padding(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassSegmented(HourFormat.entries, o.hourFormat, { it.label }, { vm.setOptions(o.copy(hourFormat = it)) }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
