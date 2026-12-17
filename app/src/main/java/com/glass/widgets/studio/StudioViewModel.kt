package com.glass.widgets.studio

import android.appwidget.AppWidgetManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.palette.graphics.Palette
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetRegistry
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.data.SavedConfigEntity
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.util.ImageLoading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Fond derrière l'aperçu, pour juger la transparence. */
enum class PreviewBackdrop(val label: String) { LIGHT("Clair"), DARK("Sombre"), COLORFUL("Coloré") }

/** Dépendances Android du Studio (remplaçables dans les tests). */
interface StudioEnvironment {
    /** Type du widget posé (déduit du fournisseur déclaré au launcher). */
    suspend fun typeOfInstance(appWidgetId: Int): WidgetType?
    suspend fun updateInstance(appWidgetId: Int)
    fun isPinSupported(): Boolean
    fun requestPin(type: WidgetType, savedConfigId: Long): Boolean
    suspend fun importImage(uri: Uri): String?
    suspend fun paletteColors(path: String): List<Long>
    fun deleteImage(path: String)
}

class AndroidStudioEnvironment(context: Context) : StudioEnvironment {
    private val app = context.applicationContext

    override suspend fun typeOfInstance(appWidgetId: Int): WidgetType? = withContext(Dispatchers.IO) {
        val provider = runCatching { AppWidgetManager.getInstance(app).getAppWidgetInfo(appWidgetId)?.provider }.getOrNull()
            ?: return@withContext null
        WidgetType.entries.firstOrNull { WidgetRegistry.receiverClass(it).name == provider.className }
    }

    override suspend fun updateInstance(appWidgetId: Int) {
        runCatching { WidgetUpdater.updateInstance(app, appWidgetId) }
    }

    override fun isPinSupported(): Boolean = runCatching { WidgetUpdater.isPinSupported(app) }.getOrDefault(false)

    override fun requestPin(type: WidgetType, savedConfigId: Long): Boolean =
        runCatching { WidgetUpdater.requestPin(app, type, savedConfigId) }.getOrDefault(false)

    override suspend fun importImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        ImageLoading.importToPrivateStorage(app, uri, "studio_backgrounds")
    }

    override suspend fun paletteColors(path: String): List<Long> = withContext(Dispatchers.Default) {
        val bmp = ImageLoading.decodeSampled(app, path, 240) ?: return@withContext emptyList()
        val p = Palette.from(bmp).maximumColorCount(16).generate()
        listOfNotNull(p.vibrantSwatch, p.lightVibrantSwatch, p.darkVibrantSwatch, p.mutedSwatch, p.lightMutedSwatch, p.darkMutedSwatch, p.dominantSwatch)
            .map { (it.rgb.toLong() and 0xFFFFFFFFL) or 0xFF000000L }
            .distinct()
            .take(7)
    }

    override fun deleteImage(path: String) = ImageLoading.deletePrivate(path)
}

data class StudioUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val type: WidgetType? = null,
    val appWidgetId: Int? = null,
    val savedConfigId: Long? = null,
    val style: WidgetStyle = WidgetStyle.Default,
    /** Dernier style enregistré (sert à détecter les modifications non enregistrées). */
    val persistedStyle: WidgetStyle = WidgetStyle.Default,
    val name: String = "",
    val persistedName: String = "",
    val settings: Map<String, String> = emptyMap(),
    val builderLayoutId: Long? = null,
    val canUndo: Boolean = false,
    val pinAfterSave: Boolean = false,
    val pinSupported: Boolean = false,
    val saving: Boolean = false,
    val paletteColors: List<Long> = emptyList(),
    val previewSize: WidgetSizeClass = WidgetSizeClass.S2x2,
    val backdrop: PreviewBackdrop = PreviewBackdrop.COLORFUL,
    /** Cible « nouvelle configuration » pas encore enregistrée. */
    val isNew: Boolean = false,
) {
    val hasName: Boolean get() = appWidgetId == null
    val dirty: Boolean get() = style != persistedStyle || (hasName && name != persistedName)
}

sealed interface SaveOutcome {
    /** [pinRequested] : null si aucun ajout demandé, sinon résultat de la demande au launcher. */
    data class Saved(val savedConfigId: Long?, val appWidgetId: Int?, val pinRequested: Boolean?) : SaveOutcome
    data class Failed(val message: String) : SaveOutcome
}

/**
 * Logique du Widget Studio : modification du style avec historique (annuler), réinitialisation,
 * enregistrement selon la cible (instance posée, configuration enregistrée, nouvelle configuration).
 */
class StudioViewModel(
    private val target: StudioTarget,
    private val repo: WidgetConfigRepository,
    private val env: StudioEnvironment,
    private val clock: () -> Long = System::currentTimeMillis,
    autoLoad: Boolean = true,
) : ViewModel() {

    private val _state = MutableStateFlow(StudioUiState())
    val state: StateFlow<StudioUiState> = _state.asStateFlow()

    private val undoStack = ArrayDeque<WidgetStyle>()
    private var lastKey: String? = null
    private var lastChangeAt = 0L
    /** Images importées pendant cette session (supprimées si elles ne sont finalement pas utilisées). */
    private val importedThisSession = mutableSetOf<String>()

    init {
        if (autoLoad) viewModelScope.launch { load() }
    }

    suspend fun load() {
        val pin = env.isPinSupported()
        val loaded: StudioUiState = when (target) {
            is StudioTarget.Instance -> {
                val existing = repo.get(target.appWidgetId)
                val type = existing?.type ?: env.typeOfInstance(target.appWidgetId)
                if (type == null) StudioUiState(loading = false, error = "Ce widget n'existe plus sur l'écran d'accueil.")
                else {
                    val cfg = existing ?: repo.getOrCreate(target.appWidgetId, type)
                    StudioUiState(
                        loading = false, type = type, appWidgetId = target.appWidgetId, style = cfg.style, persistedStyle = cfg.style,
                        settings = cfg.settings, builderLayoutId = cfg.builderLayoutId, previewSize = defaultSize(type),
                    )
                }
            }
            is StudioTarget.Saved -> {
                val e = repo.getSaved(target.savedConfigId)
                val type = e?.let { WidgetType.fromId(it.typeId) }
                if (e == null || type == null) StudioUiState(loading = false, error = "Cette configuration n'existe plus.")
                else {
                    val style = repo.decodeStyle(e.styleJson)
                    StudioUiState(
                        loading = false, type = type, savedConfigId = e.id, style = style, persistedStyle = style,
                        name = e.name, persistedName = e.name, settings = repo.decodeSettings(e.settingsJson),
                        builderLayoutId = e.builderLayoutId, previewSize = defaultSize(type), pinSupported = pin,
                    )
                }
            }
            is StudioTarget.New -> StudioUiState(
                loading = false, type = target.type, isNew = true, name = "", persistedName = "",
                previewSize = defaultSize(target.type), pinSupported = pin, pinAfterSave = false,
            )
        }
        _state.value = loaded.copy(pinSupported = pin)
        undoStack.clear()
        loaded.style.backgroundImageUri?.let { refreshPalette(it) }
    }

    /**
     * Modifie le style. Les changements successifs d'un même réglage ([key]) rapprochés dans le temps
     * (glissement d'un curseur) ne forment qu'une seule étape d'annulation.
     */
    fun update(key: String, transform: (WidgetStyle) -> WidgetStyle) {
        val cur = _state.value.style
        val next = transform(cur).normalized()
        if (next == cur) return
        val now = clock()
        if (key != lastKey || now - lastChangeAt > COALESCE_MS) {
            undoStack.addLast(cur)
            while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        }
        lastKey = key; lastChangeAt = now
        _state.update { it.copy(style = next, canUndo = undoStack.isNotEmpty()) }
    }

    fun applyPreset(preset: WidgetStyle) = update("preset:${preset.hashCode()}") {
        preset.copy(backgroundImageUri = it.backgroundImageUri)
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        lastKey = null
        _state.update { it.copy(style = prev, canUndo = undoStack.isNotEmpty()) }
    }

    /** Revient au style par défaut (l'étape est annulable). */
    fun resetToDefault() = update("reset") { WidgetStyle.Default }

    /** Abandonne les modifications non enregistrées. */
    fun revert() {
        lastKey = null
        _state.update { it.copy(style = it.persistedStyle, name = it.persistedName, canUndo = false) }
        undoStack.clear()
    }

    fun setName(name: String) = _state.update { it.copy(name = name.take(60)) }
    fun setPinAfterSave(v: Boolean) = _state.update { it.copy(pinAfterSave = v) }
    fun setPreviewSize(size: WidgetSizeClass) = _state.update { it.copy(previewSize = size) }
    fun setBackdrop(b: PreviewBackdrop) = _state.update { it.copy(backdrop = b) }

    fun importBackground(uri: Uri) {
        viewModelScope.launch {
            val path = env.importImage(uri)
            if (path == null) { _state.update { it.copy(error = "Impossible d'importer cette image.") }; return@launch }
            importedThisSession += path
            update("background") { it.copy(backgroundImageUri = path) }
            refreshPalette(path)
        }
    }

    fun removeBackground() {
        update("background") { it.copy(backgroundImageUri = null) }
        _state.update { it.copy(paletteColors = emptyList()) }
    }

    fun clearError() = _state.update { it.copy(error = null) }

    private suspend fun refreshPalette(path: String) {
        val colors = runCatching { env.paletteColors(path) }.getOrDefault(emptyList())
        _state.update { it.copy(paletteColors = colors) }
    }

    fun save(onDone: (SaveOutcome) -> Unit) {
        viewModelScope.launch { onDone(saveNow()) }
    }

    suspend fun saveNow(): SaveOutcome {
        val s = _state.value
        val type = s.type ?: return SaveOutcome.Failed("Widget introuvable")
        if (s.saving) return SaveOutcome.Failed("Enregistrement en cours")
        _state.update { it.copy(saving = true) }
        val outcome = runCatching {
            when (target) {
                is StudioTarget.Instance -> {
                    // Seul le style est réécrit : les réglages de la fonctionnalité (settings, composition) restent intacts.
                    repo.updateStyle(target.appWidgetId, type, s.style)
                    env.updateInstance(target.appWidgetId)
                    SaveOutcome.Saved(null, target.appWidgetId, null)
                }
                is StudioTarget.Saved, is StudioTarget.New -> {
                    val name = s.name.trim().ifBlank { defaultName(type) }
                    val id = s.savedConfigId
                    val savedId = if (id != null) {
                        val e: SavedConfigEntity = repo.getSaved(id) ?: error("Cette configuration n'existe plus.")
                        repo.updateSaved(e.copy(name = name, styleJson = repo.encodeStyle(s.style)))
                        id
                    } else repo.saveConfig(name, type, s.style, s.settings, s.builderLayoutId)
                    val pin = if (s.pinAfterSave && s.pinSupported) env.requestPin(type, savedId) else null
                    _state.update { it.copy(savedConfigId = savedId, isNew = false, name = name, persistedName = name) }
                    SaveOutcome.Saved(savedId, null, pin)
                }
            }
        }.getOrElse { SaveOutcome.Failed(it.message ?: "Erreur d'enregistrement") }
        if (outcome is SaveOutcome.Saved) {
            val used = _state.value.style.backgroundImageUri
            importedThisSession.filter { it != used && it != s.persistedStyle.backgroundImageUri }.forEach { env.deleteImage(it) }
            importedThisSession.clear()
            _state.update { it.copy(persistedStyle = s.style, saving = false, error = null) }
        } else {
            _state.update { it.copy(saving = false, error = (outcome as SaveOutcome.Failed).message) }
        }
        return outcome
    }

    /** Sortie sans enregistrer : supprime les images importées inutilisées. */
    fun discard() {
        importedThisSession.filter { it != _state.value.persistedStyle.backgroundImageUri }.forEach { env.deleteImage(it) }
        importedThisSession.clear()
        revert()
    }

    companion object {
        const val COALESCE_MS = 800L
        const val MAX_UNDO = 50

        fun defaultName(type: WidgetType) = "${type.title} perso"

        fun defaultSize(type: WidgetType): WidgetSizeClass = listOf(
            WidgetSizeClass.S4x2, WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S2x1, WidgetSizeClass.S4x4, WidgetSizeClass.S1x1,
        ).firstOrNull { it in type.sizes } ?: type.sizes.first()

        fun factory(context: Context, target: StudioTarget): StudioViewModel {
            val c = AppContainer.get(context)
            return StudioViewModel(target, c.widgetConfigs, AndroidStudioEnvironment(context))
        }
    }
}
