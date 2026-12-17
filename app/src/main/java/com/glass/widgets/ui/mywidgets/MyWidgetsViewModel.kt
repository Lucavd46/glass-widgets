package com.glass.widgets.ui.mywidgets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glass.widgets.core.data.SavedConfigEntity
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.ui.UiServices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SavedItem(val entity: SavedConfigEntity, val type: WidgetType, val style: WidgetStyle) {
    val id: Long get() = entity.id
    val name: String get() = entity.name
    val favorite: Boolean get() = entity.favorite
}

data class MyWidgetsState(
    val loaded: Boolean = false,
    val instances: List<WidgetInstanceConfig> = emptyList(),
    val saved: List<SavedItem> = emptyList(),
)

class MyWidgetsViewModel(private val services: UiServices) : ViewModel() {
    val state: StateFlow<MyWidgetsState> = combine(services.placedInstances, services.savedConfigs) { inst, saved ->
        MyWidgetsState(
            loaded = true,
            instances = inst,
            saved = saved.map { e -> SavedItem(e, WidgetType.fromId(e.typeId) ?: WidgetType.CUSTOM, services.decodeStyle(e.styleJson)) },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MyWidgetsState())

    private val _message = MutableStateFlow<String?>(null)
    /** Message court à afficher (snackbar), puis à acquitter via [messageShown]. */
    val message: StateFlow<String?> = _message.asStateFlow()
    fun messageShown() { _message.value = null }

    fun toggleFavorite(item: SavedItem) = viewModelScope.launch { services.setSavedFavorite(item.id, !item.favorite) }

    /** Renvoie false (et un message) si le nom est invalide. */
    fun rename(item: SavedItem, newName: String): Boolean {
        val name = newName.trim()
        if (name.isEmpty()) { _message.value = "Le nom ne peut pas être vide."; return false }
        if (name.length > MAX_NAME) { _message.value = "Nom trop long ($MAX_NAME caractères maximum)."; return false }
        viewModelScope.launch { services.renameSaved(item.id, name); _message.value = "Renommé en « $name »." }
        return true
    }

    fun duplicate(item: SavedItem) = viewModelScope.launch {
        _message.value = if (services.duplicateSaved(item.id) != null) "« ${item.name} » dupliqué." else "Configuration introuvable."
    }

    fun delete(item: SavedItem) = viewModelScope.launch {
        services.deleteSaved(item.id)
        _message.value = "« ${item.name} » supprimé."
    }

    /** JSON d'export de toutes les configurations, ou null (avec message) s'il n'y a rien à exporter. */
    suspend fun exportJson(): String? {
        if (state.value.saved.isEmpty()) { _message.value = "Aucune configuration enregistrée à exporter."; return null }
        return runCatching { services.exportThemes(null) }.getOrElse { _message.value = "Export impossible : ${it.message}"; null }
    }

    fun exportDone(ok: Boolean, error: String? = null) {
        _message.value = if (ok) "Thèmes exportés (${state.value.saved.size})." else "Export impossible${error?.let { " : $it" } ?: "."}"
    }

    /** Importe un fichier de thèmes ; le résultat (succès ou erreur claire) est publié dans [message]. */
    fun import(json: String?) = viewModelScope.launch { _message.value = importMessage(json) }

    suspend fun importMessage(json: String?): String {
        if (json.isNullOrBlank()) return "Le fichier est vide ou illisible."
        return try {
            when (val n = services.importThemes(json)) {
                0 -> "Le fichier ne contient aucun thème."
                1 -> "1 thème importé dans vos configurations."
                else -> "$n thèmes importés dans vos configurations."
            }
        } catch (e: IllegalArgumentException) {
            if (e.message?.startsWith("Format non reconnu") == true) "Ce fichier n'est pas un fichier de thèmes GLASS Widgets (${e.message})."
            else "Fichier de thèmes invalide : il est peut-être abîmé ou n'a pas été créé par GLASS Widgets."
        } catch (e: Exception) {
            "Import impossible : ${e.message ?: "erreur inconnue"}"
        }
    }

    fun postMessage(text: String) { _message.value = text }

    companion object { const val MAX_NAME = 60 }
}
