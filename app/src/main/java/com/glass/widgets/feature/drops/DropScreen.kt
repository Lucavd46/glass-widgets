package com.glass.widgets.feature.drops

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.EventSource
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.contracts.UpcomingEvent
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.dripr.W3Ui
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DropViewModel(private val repo: DropRepository, private val refresh: suspend () -> Unit) : ViewModel() {
    val drops: StateFlow<List<DropEntity>> = repo.observeDrops().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val brands: StateFlow<List<BrandEntity>> = repo.observeBrands().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val favoritesOnly = MutableStateFlow(repo.favoritesOnly)
    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val lastUrl get() = repo.lastIcsUrl

    fun setFavoritesOnly(v: Boolean) { repo.favoritesOnly = v; favoritesOnly.value = v; viewModelScope.launch { refresh() } }
    fun addBrand(n: String) = viewModelScope.launch { repo.addBrand(n); refresh() }
    fun removeBrand(n: String) = viewModelScope.launch { repo.removeBrand(n); refresh() }

    fun save(d: DropEntity) = viewModelScope.launch {
        runCatching { repo.save(d) }.onSuccess { message.value = "« ${d.name} » enregistré"; refresh() }.onFailure { message.value = it.message }
    }

    fun delete(d: DropEntity) = viewModelScope.launch { repo.delete(d.id); message.value = "« ${d.name} » supprimé"; refresh() }

    suspend fun importImage(uri: Uri) = repo.importImage(uri)

    private fun runImport(block: suspend () -> IcsImportReport) = viewModelScope.launch {
        busy.value = true
        runCatching { block() }
            .onSuccess { r -> message.value = "Import ICS : ${r.added} ajoutée(s), ${r.updated} mise(s) à jour, ${r.ignoredPast} passée(s) ignorée(s)"; refresh() }
            .onFailure { message.value = "Import impossible : ${it.message}" }
        busy.value = false
    }

    fun importFile(uri: Uri) = runImport { repo.importIcsUri(uri) }
    fun importUrl(url: String) = runImport { repo.importIcsUrl(url) }
}

private val reminderChoices = listOf(0 to "Aucun", 15 to "15 min", 60 to "1 h", 180 to "3 h", 1440 to "1 jour")

@Composable
fun DropScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val vm: DropViewModel = viewModel(factory = viewModelFactory {
        initializer { DropViewModel(DropRepository.get(app)) { runCatching { WidgetUpdater.updateTypes(app, WidgetType.DROP_RADAR, WidgetType.NIGHT_MODE) } } }
    })
    var editing by remember { mutableStateOf<DropEntity?>(null) }
    editing?.let { d -> DropEditor(d, vm) { editing = null }; return }

    val drops by vm.drops.collectAsState()
    val brands by vm.brands.collectAsState()
    val favOnly by vm.favoritesOnly.collectAsState()
    val message by vm.message.collectAsState()
    val busy by vm.busy.collectAsState()
    var brandInput by remember { mutableStateOf("") }
    var url by remember { mutableStateOf(vm.lastUrl.orEmpty()) }
    val fileImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importFile) }
    val now = System.currentTimeMillis()
    val brandNames = brands.map { it.name.lowercase() }
    val visible = drops.filter { !favOnly || brandNames.isEmpty() || brandNames.any { b -> it.brand.lowercase() == b || it.name.lowercase().contains(b) } }
    val upcoming = visible.filter { it.releaseAt >= now - 30 * 60_000L }
    val past = visible.filter { it.releaseAt < now - 30 * 60_000L }

    W3Ui.Screen("Drop Radar", onBack, actions = {
        GlassIconButton(Icons.Filled.Add, "Ajouter une sortie", { editing = DropEntity(name = "", brand = "", releaseAt = now + 86_400_000L) })
    }) {
        message?.let { GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding, onClick = { vm.message.value = null }, onClickLabel = "Masquer") { W3Ui.Body(it) }; Spacer(Modifier.height(8.dp)) }
        NotificationPermissionCard()

        SectionHeader("Marques favorites")
        W3Ui.Flow { brands.forEach { b -> GlassChip("✕ ${b.name}", false, { vm.removeBrand(b.name) }) } }
        if (brands.isEmpty()) W3Ui.Caption("Ajoutez vos marques pour filtrer le radar et détecter la marque des sorties importées.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            W3Ui.Field(brandInput, { brandInput = it }, "Nouvelle marque", Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            GlassButton("Ajouter", { vm.addBrand(brandInput); brandInput = "" }, enabled = brandInput.isNotBlank())
        }
        W3Ui.SwitchRow("Seulement mes marques favorites", favOnly, vm::setFavoritesOnly, sub = "S'applique aussi au widget")

        SectionHeader("Sorties à venir (${upcoming.size})")
        if (upcoming.isEmpty()) EmptyState("Aucune sortie", "Ajoutez une sortie à la main ou importez un calendrier ICS.",
            actionLabel = "Ajouter une sortie", onAction = { editing = DropEntity(name = "", brand = "", releaseAt = now + 86_400_000L) })
        upcoming.forEach { d -> DropRow(d, now) { editing = d }; Spacer(Modifier.height(8.dp)) }

        SectionHeader("Importer un calendrier ICS")
        GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
            W3Ui.Caption("Depuis un fichier .ics, ou une adresse https:// / webcal:// d'un calendrier de sorties que vous êtes autorisé à utiliser.")
            Spacer(Modifier.height(8.dp))
            GlassButton("Choisir un fichier .ics", { fileImporter.launch(arrayOf("text/calendar", "text/plain", "application/octet-stream")) }, Modifier.fillMaxWidth(), primary = false, enabled = !busy)
            Spacer(Modifier.height(8.dp))
            W3Ui.Field(url, { url = it }, "URL du calendrier", keyboard = KeyboardType.Uri)
            Spacer(Modifier.height(8.dp))
            GlassButton(if (busy) "Import…" else "Importer depuis l'URL", { vm.importUrl(url) }, Modifier.fillMaxWidth(), enabled = url.isNotBlank() && !busy)
        }

        if (past.isNotEmpty()) {
            SectionHeader("Passées (${past.size})")
            past.takeLast(10).reversed().forEach { d -> DropRow(d, now) { editing = d }; Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun DropRow(d: DropEntity, now: Long, onEdit: () -> Unit) {
    val context = LocalContext.current
    val cd = Countdown.of(d.releaseAt, now, pastLabel = "Sorti")
    GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            W3Ui.Thumb(d.imagePath, 0xFF2A2A35.toInt(), d.dropType.emoji, d.name, 56.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                W3Ui.Title(d.name)
                W3Ui.Caption(listOfNotNull(d.brand.ifBlank { null }, d.dropType.label, d.priceLabel).joinToString(" · "))
                W3Ui.Caption("${TimeFormat.dayDate(d.releaseAt)} · ${TimeFormat.hm(d.releaseAt)}")
                androidx.compose.material3.Text(cd.label + if (!cd.isPast) " (${cd.compact})" else "", color = Glass.tokens.accent)
            }
            GlassIconButton(Icons.Filled.Edit, "Modifier ${d.name}", onEdit)
        }
        d.url?.let { u ->
            Spacer(Modifier.height(6.dp))
            GlassButton("Ouvrir le lien", { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                Modifier.fillMaxWidth(), primary = false)
        }
    }
}

@Composable
private fun DropEditor(initial: DropEntity, vm: DropViewModel, onClose: () -> Unit) {
    var d by remember { mutableStateOf(initial) }
    var price by remember { mutableStateOf(initial.priceCents?.let { if (it % 100 == 0L) "${it / 100}" else "%d,%02d".format(it / 100, it % 100) }.orEmpty()) }
    var confirm by remember { mutableStateOf(false) }
    val brands by vm.brands.collectAsState()
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { vm.importImage(uri)?.let { d = d.copy(imagePath = it) } }
    }
    W3Ui.Screen(if (initial.id == 0L) "Nouvelle sortie" else "Modifier la sortie", onClose) {
        GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                W3Ui.Thumb(d.imagePath, 0xFF2A2A35.toInt(), d.dropType.emoji, "Image de la sortie", 72.dp)
                Spacer(Modifier.width(12.dp))
                GlassButton(if (d.imagePath == null) "Ajouter une image" else "Changer l'image",
                    { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, primary = false)
            }
            Spacer(Modifier.height(8.dp))
            W3Ui.Field(d.name, { d = d.copy(name = it.take(120)) }, "Nom (ex. Air Max 1 « Patta »)")
            Spacer(Modifier.height(8.dp))
            W3Ui.Field(d.brand, { d = d.copy(brand = it.take(40)) }, "Marque")
            if (brands.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                brands.forEach { b -> GlassChip(b.name, d.brand == b.name, { d = d.copy(brand = b.name) }) }
            }
            Spacer(Modifier.height(8.dp))
            W3Ui.Field(price, { price = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9) }, "Prix (€)", keyboard = KeyboardType.Decimal)
            Spacer(Modifier.height(8.dp))
            W3Ui.Field(d.url.orEmpty(), { d = d.copy(url = it.take(500)) }, "Lien (facultatif)", keyboard = KeyboardType.Uri)
        }
        SectionHeader("Type")
        W3Ui.Flow { DropType.entries.forEach { t -> GlassChip("${t.emoji} ${t.label}", d.dropType == t, { d = d.copy(type = t.name) }) } }
        SectionHeader("Date de sortie")
        DateTimeField(d.releaseAt, { d = d.copy(releaseAt = it) }, "Date et heure de la sortie")
        SectionHeader("Rappel")
        W3Ui.Flow { reminderChoices.forEach { (m, l) -> GlassChip(l, d.notifyMinutesBefore == m, { d = d.copy(notifyMinutesBefore = m) }) } }
        Spacer(Modifier.height(16.dp))
        GlassButton("Enregistrer", {
            val cents = price.replace(',', '.').toDoubleOrNull()?.let { Math.round(it * 100) }
            vm.save(d.copy(priceCents = cents)); onClose()
        }, Modifier.fillMaxWidth(), enabled = d.name.isNotBlank())
        if (initial.id != 0L) {
            Spacer(Modifier.height(8.dp))
            if (!confirm) GlassButton("Supprimer", { confirm = true }, Modifier.fillMaxWidth(), primary = false)
            else GlassButton("Confirmer la suppression", { vm.delete(initial); onClose() }, Modifier.fillMaxWidth(), color = Glass.tokens.danger)
        }
    }
}

object DropFeature {
    val screen: FeatureScreen = FeatureScreen { id, onBack -> DropScreen(id, onBack) }

    fun events(context: Context): EventSource = object : EventSource {
        override suspend fun upcoming(limit: Int, withinHours: Int): List<UpcomingEvent> = runCatching {
            val until = System.currentTimeMillis() + withinHours * 3_600_000L
            DropRepository.get(context).upcoming(limit * 3, favoritesOnly = false).filter { it.releaseAt <= until }.take(limit).map { d ->
                UpcomingEvent(
                    title = listOfNotNull(d.brand.ifBlank { null }, d.name).joinToString(" — "),
                    startMillis = d.releaseAt, endMillis = null, location = d.priceLabel, source = "Drop Radar", url = d.url,
                )
            }
        }.getOrDefault(emptyList())
    }
}
