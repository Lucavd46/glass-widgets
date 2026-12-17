package com.glass.widgets.feature.builder

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.util.ImageLoading
import com.glass.widgets.studio.AndroidStudioEnvironment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppEntry(val label: String, val packageName: String)

/** Dépendances Android du Builder (remplaçables dans les tests). */
interface BuilderEnvironment {
    suspend fun installedApps(): List<AppEntry>
    suspend fun importImage(uri: Uri): String?
    suspend fun paletteColors(path: String): List<Long>
    /** Après enregistrement : style propagé aux instances, mise à jour immédiate, rafraîchissement planifié. */
    suspend fun afterSave(layoutId: Long, style: WidgetStyle)
    fun isPinSupported(): Boolean
    fun requestPin(layoutId: Long): Boolean
}

class AndroidBuilderEnvironment(context: Context, private val repo: BuilderRepository) : BuilderEnvironment {
    private val app = context.applicationContext
    private val studioEnv = AndroidStudioEnvironment(app)

    override suspend fun installedApps(): List<AppEntry> = withContext(Dispatchers.IO) {
        val pm = app.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
            .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .filter { it.packageName != app.packageName }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    override suspend fun importImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        ImageLoading.importToPrivateStorage(app, uri, "studio_builder", maxSide = 960)
    }

    override suspend fun paletteColors(path: String): List<Long> = studioEnv.paletteColors(path)

    override suspend fun afterSave(layoutId: Long, style: WidgetStyle) {
        runCatching { repo.propagateStyle(layoutId, style) }
        BuilderRefresh.refreshLayout(app, layoutId)
    }

    override fun isPinSupported(): Boolean = runCatching { WidgetUpdater.isPinSupported(app) }.getOrDefault(false)
    override fun requestPin(layoutId: Long): Boolean =
        runCatching { WidgetUpdater.requestPin(app, WidgetType.CUSTOM, builderLayoutId = layoutId) }.getOrDefault(false)
}

data class BuilderUiState(
    val loading: Boolean = true,
    val layoutId: Long? = null,
    val name: String = "",
    val layout: BuilderLayout = BuilderLayout(),
    val style: WidgetStyle = DefaultBuilderStyle,
    val selectedId: String? = null,
    val dirty: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val canUndo: Boolean = false,
    val paletteColors: List<Long> = emptyList(),
    val pinSupported: Boolean = false,
    /** Nouvelle composition encore vide : afficher la galerie de modèles. */
    val showTemplates: Boolean = false,
) {
    val selected: BuilderElement? get() = layout.element(selectedId)
}

/** Éditeur du Widget Builder : opérations sur la composition, historique, enregistrement. */
class BuilderViewModel(
    private val initialLayoutId: Long?,
    private val repo: BuilderRepository,
    private val env: BuilderEnvironment,
    autoLoad: Boolean = true,
) : ViewModel() {
    private val _state = MutableStateFlow(BuilderUiState())
    val state: StateFlow<BuilderUiState> = _state.asStateFlow()

    private val _apps = MutableStateFlow<List<AppEntry>?>(null)
    val apps: StateFlow<List<AppEntry>?> = _apps.asStateFlow()

    private val history = ArrayDeque<Pair<BuilderLayout, WidgetStyle>>()
    private var lastKey: String? = null

    init {
        if (autoLoad) viewModelScope.launch { load() }
    }

    suspend fun load() {
        val pin = env.isPinSupported()
        val saved = initialLayoutId?.let { repo.get(it) }
        _state.value = if (saved != null) BuilderUiState(
            loading = false, layoutId = saved.id, name = saved.name, layout = saved.layout, style = saved.style, pinSupported = pin,
        ) else BuilderUiState(
            loading = false, pinSupported = pin, showTemplates = true,
            error = if (initialLayoutId != null) "Cette composition n'existe plus : nouvelle composition." else null,
        )
        history.clear()
        _state.value.style.backgroundImageUri?.let { refreshPalette(it) }
    }

    private fun push(key: String?) {
        val s = _state.value
        if (key == null || key != lastKey) {
            history.addLast(s.layout to s.style)
            while (history.size > 60) history.removeFirst()
        }
        lastKey = key
    }

    /** Applique une modification de la composition (clé non nulle = étapes successives fusionnées dans l'historique). */
    private fun edit(key: String? = null, f: (BuilderLayout) -> BuilderLayout) {
        val cur = _state.value.layout
        val next = f(cur)
        if (next == cur) return
        push(key)
        _state.update { it.copy(layout = next, dirty = true, canUndo = true, showTemplates = false) }
    }

    fun undo() {
        val (l, st) = history.removeLastOrNull() ?: return
        lastKey = null
        _state.update { s -> s.copy(layout = l, style = st, dirty = true, canUndo = history.isNotEmpty(),
            selectedId = s.selectedId?.takeIf { id -> l.element(id) != null }) }
    }

    fun select(id: String?) = _state.update { it.copy(selectedId = id) }
    fun setName(name: String) = _state.update { it.copy(name = name.take(60), dirty = true) }
    fun dismissTemplates() = _state.update { it.copy(showTemplates = false) }
    fun clearMessages() = _state.update { it.copy(error = null, message = null) }

    fun applyTemplate(t: BuilderTemplate) {
        val fresh = t.layout.copy(elements = t.layout.elements.map { it.copy(id = BuilderElement.newId()) })
        push(null)
        _state.update {
            it.copy(layout = fresh, style = t.style, name = it.name.ifBlank { t.name }, dirty = true, canUndo = true,
                showTemplates = false, selectedId = null)
        }
    }

    fun addElement(kind: ElementKind) {
        val el = BuilderEditor.defaultElement(kind, _state.value.layout.grid)
        edit { BuilderEditor.add(it, el) }
        _state.update { it.copy(selectedId = el.id) }
    }

    private fun onSelected(key: String?, f: (BuilderLayout, String) -> BuilderLayout) {
        val id = _state.value.selectedId ?: return
        edit(key) { f(it, id) }
    }

    fun move(dx: Int, dy: Int) = onSelected(null) { l, id -> BuilderEditor.move(l, id, dx, dy) }
    fun moveTo(id: String, x: Int, y: Int) { select(id); edit("drag:$id") { BuilderEditor.moveTo(it, id, x, y) } }
    /** Fin d'un glisser : le prochain glisser formera une nouvelle étape d'annulation. */
    fun endGesture() { lastKey = null }
    fun resize(dw: Int, dh: Int) = onSelected(null) { l, id -> BuilderEditor.resize(l, id, dw, dh) }
    fun resizeTo(id: String, w: Int, h: Int) { select(id); edit("resize:$id") { BuilderEditor.resizeTo(it, id, w, h) } }
    fun layer(up: Boolean) = onSelected(null) { l, id -> BuilderEditor.moveLayer(l, id, up) }
    fun deleteSelected() { onSelected(null) { l, id -> BuilderEditor.remove(l, id) }; select(null) }

    fun duplicateSelected() {
        val id = _state.value.selectedId ?: return
        val (next, newId) = BuilderEditor.duplicate(_state.value.layout, id)
        edit { next }
        if (newId != null) select(newId)
    }

    /** Modifie les propriétés de l'élément sélectionné. */
    fun updateSelected(key: String, f: (BuilderElement) -> BuilderElement) =
        onSelected("prop:$key") { l, id -> BuilderEditor.update(l, id, f) }

    fun changeSize(size: WidgetSizeClass) = edit { BuilderEditor.changeSize(it, size) }

    fun updateStyle(key: String, f: (WidgetStyle) -> WidgetStyle) {
        val cur = _state.value.style
        val next = f(cur).normalized()
        if (next == cur) return
        push("style:$key")
        _state.update { it.copy(style = next, dirty = true, canUndo = true) }
    }

    fun applyPreset(p: WidgetStyle) = updateStyle("preset:${p.hashCode()}") { p.copy(backgroundImageUri = it.backgroundImageUri) }

    fun importBackground(uri: Uri) {
        viewModelScope.launch {
            val path = env.importImage(uri) ?: return@launch _state.update { it.copy(error = "Impossible d'importer cette image.") }
            updateStyle("background") { it.copy(backgroundImageUri = path) }
            refreshPalette(path)
        }
    }

    fun removeBackground() {
        updateStyle("background") { it.copy(backgroundImageUri = null) }
        _state.update { it.copy(paletteColors = emptyList()) }
    }

    /** Image d'un élément Image. */
    fun importElementImage(uri: Uri) {
        val id = _state.value.selectedId ?: return
        viewModelScope.launch {
            val path = env.importImage(uri) ?: return@launch _state.update { it.copy(error = "Impossible d'importer cette image.") }
            edit { BuilderEditor.update(it, id) { e -> e.copy(imagePath = path) } }
        }
    }

    fun loadApps() {
        if (_apps.value != null) return
        viewModelScope.launch { _apps.value = runCatching { env.installedApps() }.getOrDefault(emptyList()) }
    }

    private suspend fun refreshPalette(path: String) {
        val c = runCatching { env.paletteColors(path) }.getOrDefault(emptyList())
        _state.update { it.copy(paletteColors = c) }
    }

    /** Enregistre la composition (création ou mise à jour) puis met à jour les widgets qui l'utilisent. */
    suspend fun saveNow(): Long? {
        val s = _state.value
        if (s.saving) return null
        _state.update { it.copy(saving = true) }
        return runCatching {
            val name = s.name.trim().ifBlank { "Ma composition" }
            val id = repo.save(s.layoutId, name, s.layout, s.style)
            env.afterSave(id, s.style)
            _state.update { it.copy(layoutId = id, name = name, dirty = false, saving = false, error = null, message = "Composition enregistrée") }
            id
        }.getOrElse { e ->
            _state.update { it.copy(saving = false, error = e.message ?: "Erreur d'enregistrement") }
            null
        }
    }

    fun save(onSaved: (Long) -> Unit = {}) {
        viewModelScope.launch { saveNow()?.let(onSaved) }
    }

    /** Enregistre puis demande au launcher d'ajouter un widget affichant cette composition. */
    fun saveAndPin() {
        viewModelScope.launch {
            val id = saveNow() ?: return@launch
            val ok = env.requestPin(id)
            _state.update { it.copy(message = if (ok) "Choisissez l'emplacement sur l'écran d'accueil" else "Votre écran d'accueil ne permet pas l'ajout automatique : ajoutez le widget « Widget personnalisé » manuellement.") }
        }
    }

    companion object {
        fun factory(context: Context, layoutId: Long?): BuilderViewModel {
            val repo = BuilderFeature.repository(context)
            return BuilderViewModel(layoutId, repo, AndroidBuilderEnvironment(context, repo))
        }
    }
}
