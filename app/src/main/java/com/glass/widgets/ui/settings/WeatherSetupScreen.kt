package com.glass.widgets.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassSwitchRow
import com.glass.widgets.core.ui.components.GlassTextField
import com.glass.widgets.core.ui.components.GlassTopBar
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.core.weather.WeatherCodes
import com.glass.widgets.ui.common.LocalUiServices
import com.glass.widgets.ui.shell.screenContentPadding
import kotlin.math.roundToInt

/** Réglage de la météo : recherche de ville (Open-Meteo) ou position de l'appareil. */
@Composable
fun WeatherSetupScreen(onBack: () -> Unit) {
    val services = LocalUiServices.current
    val vm: SettingsViewModel = viewModel(factory = viewModelFactory { initializer { SettingsViewModel(services) } })
    val settings by vm.settings.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val t = Glass.tokens
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val hasLocation = remember(tick) { PermissionCatalog.hasLocation(context) }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        tick++
        if (granted) vm.useDeviceLocation(true)
    }
    LaunchedEffect(Unit) { vm.refreshWeather() }

    val s = settings
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenContentPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { GlassTopBar("Météo", onBack) }
        item {
            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                when (val w = weather) {
                    is Loadable.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(WeatherCodes.emoji(w.value.code, w.value.isDay), fontSize = 40.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(w.value.city, style = MaterialTheme.typography.titleMedium, color = t.onGlass)
                            Text("${w.value.description} · ${w.value.temperature.roundToInt()}°", style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
                            Text("Mise à jour ${TimeFormat.hm(w.fetchedAt)}" + if (w.stale) " (hors ligne)" else "",
                                style = MaterialTheme.typography.bodySmall, color = if (w.stale) t.warning else t.onGlassSecondary)
                        }
                    }
                    is Loadable.Error -> Text("Météo indisponible : ${w.message}", style = MaterialTheme.typography.bodyMedium, color = t.onGlass)
                    Loadable.NotConfigured -> Text("Aucune ville choisie : recherchez votre ville ou utilisez la position de l'appareil.",
                        style = MaterialTheme.typography.bodyMedium, color = t.onGlass)
                    null -> Text("Chargement…", style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
                }
                if (weather is Loadable.Ready || weather is Loadable.Error) {
                    Spacer(Modifier.height(10.dp))
                    GlassButton("Actualiser", { vm.refreshWeather(force = true) }, icon = Icons.Filled.Refresh, primary = false)
                }
            }
        }

        item { SectionHeader("Position de l'appareil") }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                GlassSwitchRow(
                    "Utiliser ma position", (s?.useDeviceLocation == true) && hasLocation,
                    onCheckedChange = { on ->
                        if (!on) vm.useDeviceLocation(false)
                        else if (hasLocation) vm.useDeviceLocation(true)
                        else locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    },
                    subtitle = if (hasLocation) "Position approximative, lue sur le téléphone" else "Demande l'autorisation de localisation approximative",
                )
                if (s?.useDeviceLocation == true && !hasLocation) {
                    Text("Autorisation refusée : la ville choisie ci-dessous est utilisée à la place.", style = MaterialTheme.typography.bodySmall, color = t.warning)
                }
            }
        }

        item { SectionHeader("Choisir une ville") }
        item {
            GlassTextField(
                search.query, vm::setQuery, "Nom de la ville (ex. Nancy)", Modifier.fillMaxWidth().testTag("city_search"),
                leadingIcon = Icons.Filled.Search, imeAction = ImeAction.Search, onImeAction = vm::searchNow,
            )
        }
        if (search.searching) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), color = t.accent, strokeWidth = 3.dp)
                Spacer(Modifier.width(10.dp))
                Text("Recherche…", color = t.onGlassSecondary, style = MaterialTheme.typography.bodyMedium)
            }
        }
        search.info?.let { info ->
            item { Text(info, color = t.onGlass, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }
        items(search.results, key = { "${it.latitude},${it.longitude},${it.name}" }) { place ->
            GlassCard(Modifier.fillMaxWidth(), onClick = { vm.chooseCity(place) }, onClickLabel = "Choisir ${place.label}") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(Icons.Filled.LocationCity, null, tint = t.accent)
                    Spacer(Modifier.width(12.dp))
                    Text(place.label, style = MaterialTheme.typography.titleSmall, color = t.onGlass)
                }
            }
        }
        item {
            Text("Les recherches et prévisions passent par Open-Meteo (service gratuit, sans compte ni clé). Seules les coordonnées de la ville sont envoyées.",
                style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary)
        }
    }
}
