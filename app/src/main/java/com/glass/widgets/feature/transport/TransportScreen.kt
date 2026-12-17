package com.glass.widgets.feature.transport

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.campus.W4Field
import com.glass.widgets.feature.campus.W4Text
import com.glass.widgets.feature.campus.W4TopBar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TransportViewModel(app: Application, private val repo: TransportRepository) : AndroidViewModel(app) {
    val status = MutableStateFlow<TransportStatus?>(null)
    val favorites = repo.dao.observeFavorites().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val results = MutableStateFlow<List<StopEntity>>(emptyList())
    val departures = MutableStateFlow<DeparturesResult?>(null)
    val progress = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)

    init { reload() }

    fun reload() = viewModelScope.launch {
        status.value = repo.status()
        departures.value = repo.departures(12)
        WidgetUpdater.updateType(getApplication(), WidgetType.SMART_TRANSPORT)
    }

    fun import(url: String) = viewModelScope.launch {
        progress.value = "Démarrage…"
        val r = repo.importFromUrl(url) { progress.value = it }
        progress.value = null
        message.value = r.fold({ "$it arrêts importés." }, { it.message })
        reload()
    }

    fun search(q: String) = viewModelScope.launch { results.value = repo.search(q) }
    fun add(s: StopEntity) = viewModelScope.launch { progress.value = "Extraction des horaires…"; repo.addFavorite(s); progress.value = null; reload() }
    fun remove(id: String) = viewModelScope.launch { repo.removeFavorite(id); reload() }
    fun saveRealtime(url: String) { repo.setRealtimeUrl(url); message.value = if (url.isBlank()) "Temps réel désactivé." else "URL temps réel enregistrée."; reload() }
}

@Composable
fun TransportScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: TransportViewModel = viewModel(factory = viewModelFactory {
        initializer { TransportViewModel(context.applicationContext as Application, TransportRepository.get(context)) }
    })
    val status by vm.status.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val results by vm.results.collectAsState()
    val deps by vm.departures.collectAsState()
    val progress by vm.progress.collectAsState()
    val message by vm.message.collectAsState()
    var url by remember { mutableStateOf("") }
    var rtUrl by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(status?.gtfsUrl, status?.realtimeUrl) {
        if (url.isEmpty()) url = status?.gtfsUrl.orEmpty()
        if (rtUrl.isEmpty()) rtUrl = status?.realtimeUrl.orEmpty()
    }
    LaunchedEffect(query) { vm.search(query) }

    GlassBackdrop {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { W4TopBar("Smart Transport", onBack, actions = { GlassIconButton(Icons.Filled.Refresh, "Actualiser les passages", { vm.reload() }) }) }
            (progress ?: message)?.let { item { GlassCard(strong = true) { W4Text(it) } } }

            item { SectionHeader("Prochains passages") }
            val list = deps?.departures.orEmpty()
            when {
                status?.importedAt == null -> item { EmptyState("Aucun horaire", "Importez d'abord les données GTFS du réseau Stan (section ci-dessous).") }
                favorites.isEmpty() -> item { EmptyState("Aucun arrêt favori", "Recherchez un arrêt ci-dessous et ajoutez-le en favori.") }
                list.isEmpty() -> item { EmptyState("Aucun passage", "Pas de passage dans les 12 prochaines heures pour vos arrêts.") }
                else -> {
                    item {
                        W4Text(if (deps?.realtimeUsed == true) "⏱ = temps réel (GTFS-RT). Les autres horaires sont théoriques."
                            else "Horaires THÉORIQUES issus du fichier GTFS (pas de temps réel).", secondary = true)
                        deps?.realtimeNote?.let { W4Text(it, secondary = true) }
                    }
                    items(list) { d -> DepartureRow(d) }
                }
            }

            item { SectionHeader("Arrêts favoris") }
            items(favorites, key = { it.stopId }) { f ->
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        W4Text("⭐ ${f.name}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        GlassIconButton(Icons.Filled.Delete, "Retirer ${f.name} des favoris", { vm.remove(f.stopId) })
                    }
                }
            }
            if (status?.importedAt != null) item {
                GlassCard {
                    W4Field(query, { query = it }, "Rechercher un arrêt (ex. Gare)")
                    if (query.length >= 2 && results.isEmpty()) W4Text("Aucun arrêt trouvé.", secondary = true)
                }
            }
            items(results, key = { "r_" + it.stopId }) { s ->
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            W4Text(s.name)
                            W4Text(if (s.locationType == 1) "Pôle (tous les quais)" else "Quai ${s.stopId}", secondary = true)
                        }
                        GlassIconButton(Icons.Filled.Star, "Ajouter ${s.name} aux favoris", { vm.add(s) })
                    }
                }
            }

            item { SectionHeader("Données GTFS (horaires théoriques)") }
            item {
                GlassCard {
                    W4Text("Collez l'adresse du fichier ZIP GTFS du réseau Stan, publiée sur transport.data.gouv.fr (jeu de données « Stan » / Grand Nancy, ressource au format GTFS). L'URL n'est pas pré-remplie car elle n'a pas pu être vérifiée.", secondary = true)
                    Spacer(Modifier.height(8.dp))
                    W4Field(url, { url = it }, "URL du ZIP GTFS")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton(if (progress != null) "Import…" else "Importer", { vm.import(url) }, enabled = progress == null && url.isNotBlank())
                        GlassButton("Trouver l'URL", {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TransportRepository.DATASET_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }, primary = false)
                    }
                    status?.let { s ->
                        Spacer(Modifier.height(8.dp))
                        W4Text(s.importedAt?.let { "Importé ${TimeFormat.relative(it)} · ${s.stopCount} arrêts" } ?: "Aucun import.", secondary = true)
                        s.lastError?.let { W4Text("⚠ $it", secondary = true) }
                    }
                }
            }
            item { SectionHeader("Temps réel GTFS-RT (facultatif)") }
            item {
                GlassCard {
                    W4Text("Si le réseau publie un flux GTFS-RT « TripUpdates », collez son URL : les passages concernés seront marqués « temps réel ». Sans flux, seuls les horaires théoriques sont affichés.", secondary = true)
                    W4Field(rtUrl, { rtUrl = it }, "URL TripUpdates (protobuf)")
                    Spacer(Modifier.height(8.dp))
                    GlassButton("Enregistrer", { vm.saveRealtime(rtUrl) })
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun DepartureRow(d: Departure) {
    val t = Glass.tokens
    GlassCard(contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(TransportText.lineColor(d.color, t.accent)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text(d.line, color = TransportText.lineColor(d.textColor, Color.White), fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                W4Text("${if (d.isTram) "Tram" else "Bus"} → ${d.headsign}")
                W4Text("${d.stopName} · ${TransportText.kind(d)}", secondary = true)
            }
            Column(horizontalAlignment = Alignment.End) {
                W4Text(TimeFormat.hm(d.millis), style = MaterialTheme.typography.titleLarge)
                W4Text(TimeFormat.relative(d.millis), secondary = true)
            }
        }
    }
}
