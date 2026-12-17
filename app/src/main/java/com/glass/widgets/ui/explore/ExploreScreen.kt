package com.glass.widgets.ui.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassTextField
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.ui.common.ButtonFlow
import com.glass.widgets.ui.common.LocalSnackbar
import com.glass.widgets.ui.common.LocalUiServices
import com.glass.widgets.ui.common.PresetRow
import com.glass.widgets.ui.common.SizeSelector
import com.glass.widgets.ui.common.TabHeader
import com.glass.widgets.ui.common.WidgetPreview
import com.glass.widgets.ui.common.rememberPinController
import com.glass.widgets.ui.shell.AppNavigator
import com.glass.widgets.ui.shell.tabContentPadding
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExploreScreen(navigator: AppNavigator) {
    val services = LocalUiServices.current
    val vm: ExploreViewModel = viewModel(factory = viewModelFactory { initializer { ExploreViewModel(services) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val pin = rememberPinController()
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val t = Glass.tokens

    LazyColumn(Modifier.fillMaxSize().testTag("explore_list"), contentPadding = tabContentPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { TabHeader("Catalogue", "Explorer", subtitle = "${WidgetType.catalog.size} widgets à poser et personnaliser") }
        item {
            GlassTextField(
                value = state.filters.query, onValueChange = vm::setQuery,
                placeholder = "Rechercher un widget", leadingIcon = Icons.Filled.Search,
                modifier = Modifier.fillMaxWidth().testTag("explore_search"),
            )
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip("Tous", state.filters.category == null && !state.filters.favoritesOnly, {
                    vm.setCategory(null); vm.setFavoritesOnly(false)
                })
                GlassChip("Favoris", state.filters.favoritesOnly, { vm.setFavoritesOnly(!state.filters.favoritesOnly) }, icon = Icons.Filled.Star)
                ExploreLogic.categories.forEach { c ->
                    GlassChip(c.label, state.filters.category == c, { vm.setCategory(if (state.filters.category == c) null else c) })
                }
            }
        }
        item {
            SectionHeader("Galerie de modèles")
            Text("Le modèle choisi s'applique aux aperçus ci-dessous ; enregistrez-le pour le réutiliser.",
                style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
            Spacer(Modifier.height(10.dp))
            PresetRow(StylePresets.all, state.filters.presetIndex, vm::setPreset)
        }
        item {
            Text(
                when (state.results.size) { 0 -> "Aucun résultat"; 1 -> "1 widget"; else -> "${state.results.size} widgets" },
                style = MaterialTheme.typography.labelMedium, color = t.onGlassSecondary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("explore_count"),
            )
        }
        if (state.results.isEmpty()) {
            item {
                EmptyState(
                    title = if (state.filters.favoritesOnly && state.favorites.isEmpty()) "Pas encore de favoris" else "Aucun widget trouvé",
                    message = if (state.filters.favoritesOnly && state.favorites.isEmpty()) "Touchez l'étoile d'un widget pour le retrouver ici et sur l'accueil."
                    else "Essayez un autre mot (ex. « météo », « bus », « photos ») ou retirez les filtres.",
                    actionLabel = "Effacer les filtres", onAction = vm::clearFilters,
                )
            }
        }
        items(state.results, key = { it.id }) { type ->
            ExploreCard(
                type = type, state = state,
                onFavorite = { vm.toggleFavorite(type) },
                onSize = { vm.setSize(type, it) },
                onPin = {
                    if (state.filters.presetIndex == 0) pin.pin(type)
                    else vm.saveCurrentStyle(type) { id, name ->
                        scope.launch { snackbar.showSnackbar("« $name » enregistré dans Mes widgets.") }
                        pin.pin(type, savedConfigId = id, label = type.title)
                    }
                },
                onCustomize = { navigator.studioNew(type) },
                onManage = { navigator.feature(type) },
                onSaveStyle = {
                    vm.saveCurrentStyle(type) { _, name -> scope.launch { snackbar.showSnackbar("« $name » enregistré dans Mes widgets.") } }
                },
            )
        }
    }
}

@Composable
private fun ExploreCard(
    type: WidgetType,
    state: ExploreState,
    onFavorite: () -> Unit,
    onSize: (com.glass.widgets.core.model.WidgetSizeClass) -> Unit,
    onPin: () -> Unit,
    onCustomize: () -> Unit,
    onManage: () -> Unit,
    onSaveStyle: () -> Unit,
) {
    val t = Glass.tokens
    val fav = state.isFavorite(type)
    val size = state.sizeFor(type)
    GlassCard(Modifier.fillMaxWidth().testTag("explore_card_${type.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(type.category.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = t.onGlassSecondary)
                Text(type.title, style = MaterialTheme.typography.titleLarge, color = t.onGlass, modifier = Modifier.semantics { heading() })
            }
            GlassIconButton(
                if (fav) Icons.Filled.Star else Icons.Filled.StarBorder,
                if (fav) "Retirer ${type.title} des favoris" else "Ajouter ${type.title} aux favoris",
                onFavorite, selected = fav, tint = if (fav) Color(0xFFFFC857) else null,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(type.description, style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
        Spacer(Modifier.height(14.dp))
        WidgetPreview(type, state.presetStyle, size, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        SizeSelector(type.sizes, size, onSize)
        Spacer(Modifier.height(14.dp))
        ButtonFlow {
            GlassButton("Ajouter à l'écran d'accueil", onPin, icon = Icons.Filled.AddToHomeScreen)
            GlassButton("Personnaliser", onCustomize, icon = Icons.Filled.Brush, primary = false)
            if (FeatureRegistry.screens.containsKey(type)) GlassButton("Gérer", onManage, icon = Icons.Filled.Tune, primary = false)
            if (state.filters.presetIndex != 0) GlassButton("Enregistrer « ${state.presetName} »", onSaveStyle, icon = Icons.Filled.Save, primary = false)
        }
    }
}

