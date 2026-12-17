package com.glass.widgets.feature.sneakers

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.contracts.SneakerSource
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.dripr.DriprRepository
import com.glass.widgets.feature.dripr.DriprViewModel
import com.glass.widgets.feature.dripr.DriprWidgets
import com.glass.widgets.feature.dripr.Garment
import com.glass.widgets.feature.dripr.GarmentCategory
import com.glass.widgets.feature.dripr.GarmentEditor
import com.glass.widgets.feature.dripr.W3Ui
import com.glass.widgets.feature.dripr.WearEntity
import com.glass.widgets.feature.dripr.newGarment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SneakerViewModel(private val repo: SneakerRepository, private val refresh: suspend () -> Unit) : ViewModel() {
    val collection: StateFlow<List<Garment>> = repo.observeCollection().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val history: StateFlow<List<WearEntity>> = repo.observeHistory().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val today = MutableStateFlow<SneakerToday?>(null)
    val message = MutableStateFlow<String?>(null)

    init { reload() }

    fun reload() = viewModelScope.launch { today.value = runCatching { repo.today() }.getOrNull() }

    fun wear(g: Garment) = viewModelScope.launch {
        repo.wear(g.id); message.value = "${g.name} : port enregistré"; reload(); refresh()
    }

    fun toggleFavorite(g: Garment) = viewModelScope.launch { repo.setFavorite(g.id, !g.favorite); reload(); refresh() }
}

@Composable
fun SneakerScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val vm: SneakerViewModel = viewModel(factory = viewModelFactory { initializer { SneakerViewModel(SneakerRepository.get(app)) { DriprWidgets.refreshAll(app) } } })
    val driprVm: DriprViewModel = viewModel(key = "dripr-sneakers", factory = viewModelFactory {
        initializer { DriprViewModel(DriprRepository.get(app)) { DriprWidgets.refreshAll(app) } }
    })
    var editing by remember { mutableStateOf<Garment?>(null) }
    if (editing != null) { GarmentEditor(editing!!, driprVm) { editing = null; vm.reload() }; return }

    val collection by vm.collection.collectAsState()
    val history by vm.history.collectAsState()
    val today by vm.today.collectAsState()
    val message by vm.message.collectAsState()

    W3Ui.Screen("Sneaker Rotation", onBack) {
        message?.let { W3Ui.Body(it, Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)) }
        SectionHeader("Paire du jour")
        when (val r = today?.result) {
            null -> W3Ui.Caption("Calcul…")
            is RotationResult.Empty -> EmptyState("Pas de suggestion", r.message, actionLabel = "Ajouter une paire", onAction = { editing = newGarment(GarmentCategory.SNEAKERS) })
            is RotationResult.Pick -> GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
                val p = r.best.pair
                Row(verticalAlignment = Alignment.CenterVertically) {
                    W3Ui.Thumb(p.photoPath, p.primaryColor, "👟", p.name, 96.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        W3Ui.Title(p.name)
                        W3Ui.Caption(today?.weather?.label.orEmpty())
                        r.best.reasons.forEach { W3Ui.Caption("• $it") }
                    }
                }
                r.warnings.forEach { W3Ui.Caption("⚠️ $it") }
                Spacer(Modifier.height(8.dp))
                GlassButton("Je les porte", { vm.wear(p) }, Modifier.fillMaxWidth())
                if (r.ranking.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    W3Ui.Caption("Ensuite : " + r.ranking.drop(1).take(3).joinToString(" · ") { it.pair.name })
                }
            }
        }

        SectionHeader("Collection (${collection.size})") {
            GlassIconButton(Icons.Filled.Add, "Ajouter une paire", { editing = newGarment(GarmentCategory.SNEAKERS) })
        }
        if (collection.isEmpty()) W3Ui.Caption("Vos sneakers sont celles du dressing DRIPR (catégorie Sneakers).")
        collection.forEach { g ->
            GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    W3Ui.Thumb(g.photoPath, g.primaryColor, "👟", g.name, 56.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        W3Ui.Title(g.name)
                        W3Ui.Caption("${g.wearCount} port${if (g.wearCount > 1) "s" else ""} · ${g.status.label}" + (g.lastWornAt?.let { " · ${TimeFormat.relative(it)}" } ?: "") +
                            (if (g.isSensitive) " · " + g.sensitivities.joinToString { it.label.lowercase() } else ""))
                    }
                    GlassIconButton(if (g.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        if (g.favorite) "Retirer ${g.name} des favoris" else "Mettre ${g.name} en favori", { vm.toggleFavorite(g) }, selected = g.favorite)
                    Spacer(Modifier.width(6.dp))
                    GlassIconButton(Icons.Filled.Edit, "Modifier ${g.name}", { editing = g })
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        SectionHeader("Historique des ports")
        if (history.isEmpty()) W3Ui.Caption("Aucun port enregistré pour l'instant.")
        val names = collection.associate { it.id to it.name }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            history.take(30).forEach { w -> W3Ui.Body("${TimeFormat.shortDay(w.wornAt)} ${TimeFormat.hm(w.wornAt)} — ${names[w.garmentId] ?: "paire supprimée"}") }
        }
    }
}

object SneakerFeature {
    val screen: FeatureScreen = FeatureScreen { id, onBack -> SneakerScreen(id, onBack) }

    fun source(context: Context): SneakerSource = object : SneakerSource {
        override suspend fun todaysPair(): String? = runCatching {
            (SneakerRepository.get(context).today().result as? RotationResult.Pick)?.best?.pair?.name
        }.getOrNull()
    }
}
