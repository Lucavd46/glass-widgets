package com.glass.widgets.ui.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glass.widgets.core.model.WidgetCategory
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.ui.UiServices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Normalizer

data class ExploreFilters(
    val query: String = "",
    val category: WidgetCategory? = null,
    val favoritesOnly: Boolean = false,
    /** Index dans [StylePresets.all] appliqué aux aperçus. */
    val presetIndex: Int = 0,
    val sizes: Map<WidgetType, WidgetSizeClass> = emptyMap(),
)

data class ExploreState(
    val filters: ExploreFilters = ExploreFilters(),
    val favorites: Set<String> = emptySet(),
    val results: List<WidgetType> = WidgetType.catalog,
) {
    val presetName: String get() = StylePresets.all[filters.presetIndex].first
    val presetStyle: WidgetStyle get() = StylePresets.all[filters.presetIndex].second
    fun sizeFor(type: WidgetType): WidgetSizeClass = filters.sizes[type] ?: ExploreLogic.defaultSize(type)
    fun isFavorite(type: WidgetType) = type.id in favorites
}

/** Logique pure (testable) de l'Explorer. */
object ExploreLogic {
    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").trim()

    fun matches(type: WidgetType, query: String): Boolean {
        val q = normalize(query)
        if (q.isEmpty()) return true
        val haystack = buildList {
            add(type.title); add(type.description); add(type.category.label); addAll(type.keywords)
        }.joinToString(" ") { normalize(it) }
        // Tous les mots de la requête doivent être présents.
        return q.split(Regex("\\s+")).all { it in haystack }
    }

    fun filter(catalog: List<WidgetType>, f: ExploreFilters, favorites: Set<String>): List<WidgetType> = catalog.filter { t ->
        (f.category == null || t.category == f.category) &&
            (!f.favoritesOnly || t.id in favorites) &&
            matches(t, f.query)
    }

    fun defaultSize(type: WidgetType): WidgetSizeClass =
        if (WidgetSizeClass.S2x2 in type.sizes) WidgetSizeClass.S2x2 else type.sizes.minBy { it.ordinal }

    /** Catégories présentes dans le catalogue (pas de filtre menant à une liste vide). */
    val categories: List<WidgetCategory> = WidgetCategory.entries.filter { c -> WidgetType.catalog.any { it.category == c } }
}

class ExploreViewModel(private val services: UiServices) : ViewModel() {
    private val filters = MutableStateFlow(ExploreFilters())
    private val favorites = services.settings.map { it.favoriteTypes }

    val state: StateFlow<ExploreState> = combine(filters, favorites) { f, fav ->
        ExploreState(f, fav, ExploreLogic.filter(WidgetType.catalog, f, fav))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ExploreState())

    fun setQuery(q: String) { filters.value = filters.value.copy(query = q) }
    fun setCategory(c: WidgetCategory?) { filters.value = filters.value.copy(category = c) }
    fun setFavoritesOnly(v: Boolean) { filters.value = filters.value.copy(favoritesOnly = v) }
    fun setPreset(index: Int) {
        if (index in StylePresets.all.indices) filters.value = filters.value.copy(presetIndex = index)
    }
    fun setSize(type: WidgetType, size: WidgetSizeClass) {
        if (size in type.sizes) filters.value = filters.value.copy(sizes = filters.value.sizes + (type to size))
    }
    fun clearFilters() { filters.value = filters.value.copy(query = "", category = null, favoritesOnly = false) }

    fun toggleFavorite(type: WidgetType) { viewModelScope.launch { services.toggleFavorite(type.id) } }

    /** Enregistre le modèle courant appliqué à [type] dans « Mes widgets ». Retourne l'id via [onSaved]. */
    fun saveCurrentStyle(type: WidgetType, onSaved: (Long, String) -> Unit) {
        val s = state.value
        val name = "${type.title} · ${s.presetName}"
        viewModelScope.launch { onSaved(services.saveConfig(name, type, s.presetStyle), name) }
    }
}
