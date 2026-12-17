package com.glass.widgets.feature.dripr

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Tenue affichée (peut différer de la génération après un remplacement de pièce). */
data class FavoriteView(val entity: FavoriteOutfitEntity, val outfit: Outfit?, val score: ScoreBreakdown?)

class DriprViewModel(
    private val repo: DriprRepository,
    private val refreshWidgets: suspend () -> Unit = {},
) : ViewModel() {

    val wardrobe: StateFlow<List<Garment>> = repo.observeWardrobe().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _daily = MutableStateFlow<DailyOutfits?>(null)
    val daily: StateFlow<DailyOutfits?> = _daily.asStateFlow()

    /** Tenues affichées (remplacements de pièces appliqués). */
    private val _shown = MutableStateFlow<List<ScoredOutfit>>(emptyList())
    val shown: StateFlow<List<ScoredOutfit>> = _shown.asStateFlow()

    private val _favorites = MutableStateFlow<List<FavoriteView>>(emptyList())
    val favorites: StateFlow<List<FavoriteView>> = _favorites.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    val settings get() = repo.settings

    init {
        regenerateView()
        viewModelScope.launch { repo.observeFavorites().collect { list -> _favorites.value = buildFavorites(list) } }
    }

    private suspend fun buildFavorites(list: List<FavoriteOutfitEntity>): List<FavoriteView> {
        val weather = _daily.value?.weather ?: repo.resolveWeather()
        return list.map { f ->
            val o = repo.favoriteOutfit(f)
            val occ = runCatching { Occasion.valueOf(f.occasion) }.getOrDefault(Occasion.QUOTIDIEN)
            FavoriteView(f, o, o?.let { repo.score(it, occ, weather) })
        }
    }

    fun consumeMessage() { _message.value = null }
    private fun say(m: String) { _message.value = m }

    /** Recalcule les tenues du jour (après toute modification). */
    fun regenerateView() = viewModelScope.launch {
        _busy.value = true
        val d = runCatching { repo.daily() }.getOrNull()
        _daily.value = d
        _shown.value = d?.outfits.orEmpty()
        _busy.value = false
    }

    private fun changed(msg: String? = null) = viewModelScope.launch {
        msg?.let(::say)
        regenerateView().join()
        _favorites.value = buildFavorites(_favorites.value.map { it.entity })
        refreshWidgets()
    }

    fun setOccasion(o: Occasion) { repo.settings.occasion = o; changed() }

    fun regenerate() { repo.settings.regenerate(); changed("Nouvelles tenues générées") }

    fun setManualWeather(temp: Double, rainy: Boolean, force: Boolean) {
        repo.settings.manualWeather = WeatherInput(temp, rainy, manual = true)
        repo.settings.forceManualWeather = force
        changed("Météo manuelle enregistrée")
    }

    fun clearManualWeather() { repo.settings.manualWeather = null; repo.settings.forceManualWeather = false; changed("Météo automatique rétablie") }

    fun replace(index: Int, slot: OutfitSlot) = viewModelScope.launch {
        val d = _daily.value ?: return@launch
        val current = _shown.value.getOrNull(index) ?: return@launch
        val r = repo.replace(current.outfit, slot, d.occasion, d.weather)
        if (r == null) say("Aucune autre pièce propre pour : ${slot.label.lowercase()}")
        else { _shown.update { l -> l.toMutableList().also { it[index] = r } }; say("${slot.label} remplacé(e) par ${r.outfit.piece(slot)?.name}") }
    }

    /** Ajoute ou retire la couche (pull/veste) d'une tenue. */
    fun removeLayer(index: Int, slot: OutfitSlot) {
        val d = _daily.value ?: return
        val current = _shown.value.getOrNull(index) ?: return
        if (slot != OutfitSlot.SWEATER && slot != OutfitSlot.JACKET) return
        val o = current.outfit.with(slot, null)
        _shown.update { l -> l.toMutableList().also { it[index] = ScoredOutfit(o, repo.score(o, d.occasion, d.weather)) } }
    }

    fun wear(o: Outfit, toLaundry: Boolean) = viewModelScope.launch {
        repo.wear(o, markDirty = toLaundry)
        changed(if (toLaundry) "Tenue portée — t-shirt au panier" else "Tenue portée : compteurs mis à jour")
    }

    fun favorite(o: ScoredOutfit) = viewModelScope.launch {
        val occ = _daily.value?.occasion ?: repo.settings.occasion
        repo.saveFavorite(o, occ)
        say("Tenue ajoutée aux favoris")
    }

    fun deleteFavorite(id: Long) = viewModelScope.launch { repo.deleteFavorite(id); say("Favori supprimé") }

    fun setStatus(ids: List<Long>, status: GarmentStatus) = viewModelScope.launch {
        repo.setStatus(ids, status)
        changed(if (ids.size > 1) "${ids.size} pièces : ${status.label.lowercase()}" else null)
    }

    fun washAll() = viewModelScope.launch {
        val n = repo.washAllDirty()
        changed(if (n == 0) "Le panier est déjà vide" else "Lessive faite : $n pièce${if (n > 1) "s" else ""} propre${if (n > 1) "s" else ""}")
    }

    fun toggleFavoriteGarment(g: Garment) = viewModelScope.launch { repo.setFavorite(g.id, !g.favorite); changed() }

    fun save(g: Garment) = viewModelScope.launch {
        if (g.name.isBlank()) { say("Donnez un nom à la pièce"); return@launch }
        repo.save(g)
        changed(if (g.id == 0L) "« ${g.name} » ajouté au dressing" else "« ${g.name} » mis à jour")
    }

    fun delete(g: Garment) = viewModelScope.launch { repo.delete(g.id); changed("« ${g.name} » supprimé") }

    suspend fun importPhoto(uri: Uri): DriprRepository.ImportedPhoto? = repo.importPhoto(uri).also {
        if (it == null) say("Impossible d'importer cette photo")
    }

    fun export(context: Context, uri: Uri, includePhotos: Boolean) = viewModelScope.launch {
        _busy.value = true
        runCatching { repo.exportTo(FileDriprSyncPort(context, uri), includePhotos) }
            .onSuccess { say("Dressing exporté (format dripr-wardrobe v1)") }
            .onFailure { say("Échec de l'export : ${it.message}") }
        _busy.value = false
    }

    fun import(context: Context, uri: Uri) = viewModelScope.launch {
        _busy.value = true
        runCatching { repo.importFrom(FileDriprSyncPort(context, uri)) }
            .onSuccess { r -> changed("Import : ${r.added} ajoutée(s), ${r.skipped} ignorée(s) (doublons/invalides), ${r.favoritesAdded} favori(s)") }
            .onFailure { say(it.message ?: "Fichier invalide") }
        _busy.value = false
    }
}
