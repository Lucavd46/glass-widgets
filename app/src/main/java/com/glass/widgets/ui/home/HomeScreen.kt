package com.glass.widgets.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glass.widgets.core.data.AppSettings
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassDialog
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.core.weather.WeatherCodes
import com.glass.widgets.core.weather.WeatherSnapshot
import com.glass.widgets.ui.common.ButtonFlow
import com.glass.widgets.ui.common.IconBadge
import com.glass.widgets.ui.common.InlineNote
import com.glass.widgets.ui.common.LocalUiServices
import com.glass.widgets.ui.common.TabHeader
import com.glass.widgets.ui.mywidgets.InstanceCard
import com.glass.widgets.ui.common.rememberPinController
import com.glass.widgets.ui.settings.PermissionCatalog
import com.glass.widgets.ui.shell.AppNavigator
import com.glass.widgets.ui.shell.Tab
import com.glass.widgets.ui.shell.tabContentPadding
import java.time.LocalTime
import kotlin.math.roundToInt

@Composable
fun HomeScreen(navigator: AppNavigator) {
    val services = LocalUiServices.current
    val context = LocalContext.current
    val t = Glass.tokens
    val settings by services.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val placed by services.placedInstances.collectAsStateWithLifecycle(initialValue = emptyList())
    val pin = rememberPinController()

    // Statuts des autorisations relus à chaque retour sur l'écran (l'utilisateur a pu les changer dans Android).
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { resumeTick++; onPauseOrDispose { } }
    val permStates = remember(resumeTick) { PermissionCatalog.states(context) }
    val hasLocation = remember(resumeTick) { PermissionCatalog.hasLocation(context) }
    val weatherConfigured = settings.weatherLat != null || (settings.useDeviceLocation && hasLocation)

    val weather by produceState<Loadable<WeatherSnapshot>?>(null, weatherConfigured, settings.weatherLat, settings.useDeviceLocation) {
        value = if (weatherConfigured) services.weather() else null
    }

    val hour = remember(resumeTick) { LocalTime.now().hour }
    val placedTypes = placed.map { it.type }.toSet()
    val recs = HomeLogic.recommendations(HomeInputs(hour, weatherConfigured, PermissionCatalog.missingCount(permStates), settings.favoriteTypes, placedTypes))
    var studioPicker by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().testTag("home_list"), contentPadding = tabContentPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            TabHeader(TimeFormat.dayDate(System.currentTimeMillis()), HomeLogic.greeting(hour))
        }
        (weather as? Loadable.Ready)?.let { w -> item { WeatherCard(w.value, w.stale, onEdit = navigator::weather) } }
        (weather as? Loadable.Error)?.let { e ->
            item { InlineNote("Météo indisponible pour le moment (${e.message}). Elle sera réessayée automatiquement.") }
        }

        if (recs.isNotEmpty()) {
            item { SectionHeader("Pour vous") }
            items(recs, key = { it.id }) { r ->
                RecommendationCard(r) {
                    when (val a = r.action) {
                        RecAction.WeatherSetup -> navigator.weather()
                        RecAction.Permissions -> navigator.permissions()
                        RecAction.Explore -> navigator.tab(Tab.EXPLORE)
                        is RecAction.Pin -> pin.pin(a.type)
                    }
                }
            }
        }

        item { SectionHeader("Accès rapide") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuickCard("Widget Studio", "Personnaliser un widget", Icons.Filled.Brush, Modifier.weight(1f)) { studioPicker = true }
                QuickCard("Widget Builder", "Composer le vôtre", Icons.Filled.DashboardCustomize, Modifier.weight(1f)) { navigator.builder(null) }
            }
        }

        item {
            SectionHeader("Sur votre écran d'accueil", action = if (placed.size > 3) ({
                TextButton(onClick = { navigator.tab(Tab.MINE) }) { Text("Tout voir", color = t.onGlass) }
            }) else null)
        }
        if (placed.isEmpty()) item { InlineNote("Aucun widget posé pour l'instant. Ajoutez-en un depuis l'Explorer ou les recommandations ci-dessus.") }
        items(placed.take(3), key = { "inst_${it.appWidgetId}" }) { cfg ->
            InstanceCard(cfg, onEdit = { navigator.studioInstance(cfg.appWidgetId) })
        }

        item { SectionHeader("Favoris") }
        val favs = WidgetType.catalog.filter { it.id in settings.favoriteTypes }
        if (favs.isEmpty()) item { InlineNote("Touchez l'étoile d'un widget dans l'Explorer pour le retrouver ici.") }
        items(favs, key = { "fav_${it.id}" }) { type ->
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Filled.Star, tint = androidx.compose.ui.graphics.Color(0xFFFFC857))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(type.title, style = MaterialTheme.typography.titleMedium, color = t.onGlass)
                        Text(if (type in placedTypes) "Déjà sur l'écran d'accueil" else type.description,
                            style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary)
                    }
                }
                Spacer(Modifier.height(12.dp))
                ButtonFlow {
                    GlassButton("Ajouter", { pin.pin(type) }, icon = Icons.Filled.AddToHomeScreen)
                    GlassButton("Personnaliser", { navigator.studioNew(type) }, icon = Icons.Filled.Brush, primary = false)
                }
            }
        }
    }

    if (studioPicker) {
        GlassDialog({ studioPicker = false }, "Quel widget personnaliser ?", content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WidgetType.catalog.forEach { type ->
                    GlassButton(type.title, { studioPicker = false; navigator.studioNew(type) }, Modifier.fillMaxWidth(), primary = false)
                }
            }
        }) { GlassButton("Fermer", { studioPicker = false }, primary = false) }
    }
}

@Composable
private fun WeatherCard(w: WeatherSnapshot, stale: Boolean, onEdit: () -> Unit) {
    val t = Glass.tokens
    GlassCard(Modifier.fillMaxWidth(), strong = true, onClick = onEdit, onClickLabel = "Modifier la ville de la météo") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(WeatherCodes.emoji(w.code, w.isDay), fontSize = 44.sp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(w.city, style = MaterialTheme.typography.titleMedium, color = t.onGlass)
                Text(w.description, style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
                if (stale) Text("Dernière mise à jour ${TimeFormat.hm(w.fetchedAt)} (hors ligne)", style = MaterialTheme.typography.bodySmall, color = t.warning)
            }
            Text("${w.temperature.roundToInt()}°", style = MaterialTheme.typography.displayLarge, color = t.onGlass)
        }
    }
}

@Composable
private fun RecommendationCard(r: Recommendation, onAction: () -> Unit) {
    val t = Glass.tokens
    val icon = when (r.action) {
        RecAction.WeatherSetup -> Icons.Filled.Cloud
        RecAction.Permissions -> Icons.Filled.Lock
        RecAction.Explore -> Icons.Filled.AddToHomeScreen
        is RecAction.Pin -> Icons.Filled.Lightbulb
    }
    GlassCard(Modifier.fillMaxWidth().testTag("rec_${r.id}")) {
        Row(verticalAlignment = Alignment.Top) {
            IconBadge(icon)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.titleMedium, color = t.onGlass, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(2.dp))
                Text(r.message, style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassButton(r.actionLabel, onAction)
    }
}

@Composable
private fun QuickCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val t = Glass.tokens
    GlassCard(modifier.height(140.dp), onClick = onClick, onClickLabel = "Ouvrir $title") {
        IconBadge(icon)
        Spacer(Modifier.weight(1f))
        Text(title, style = MaterialTheme.typography.titleMedium, color = t.onGlass, maxLines = 1)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary, maxLines = 2)
    }
}
