package com.glass.widgets.feature.parcel

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.security.SecretStore
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.campus.W4Field
import com.glass.widgets.feature.campus.W4Notify
import com.glass.widgets.feature.campus.W4Text
import com.glass.widgets.feature.campus.W4TopBar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ParcelViewModel(app: Application, private val repo: ParcelRepository) : AndroidViewModel(app) {
    private val secrets = AppContainer.get(app).secrets
    val parcels = repo.dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val selected = MutableStateFlow<Long?>(null)
    val events = selected.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.dao.observeEvents(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val message = MutableStateFlow<String?>(null)
    val hasKey = MutableStateFlow(secrets.has(SecretStore.PARCEL_API_KEY))

    private fun changed() = viewModelScope.launch {
        WidgetUpdater.updateType(getApplication(), WidgetType.PARCEL_TRACKER)
        ParcelScheduler.sync(getApplication())
    }

    fun add(number: String, carrier: Carrier, label: String) = viewModelScope.launch {
        runCatching { repo.add(number, carrier, label) }.onSuccess { id ->
            selected.value = id
            if (carrier.laPosteApi && hasKey.value) refresh(id) else message.value =
                if (carrier.laPosteApi) "Colis ajouté. Configurez la clé La Poste pour le suivi automatique." else "Colis ajouté en suivi manuel."
            changed()
        }.onFailure { message.value = it.message }
    }

    fun refresh(id: Long) = viewModelScope.launch {
        val r = repo.refresh(id)
        message.value = r.outcome.userMessage() ?: if (r.changed) "Nouveau statut : ${r.parcel?.statusLabel}" else "Aucun changement."
        changed()
    }

    fun addManual(id: Long, status: ParcelStatus, label: String) = viewModelScope.launch { repo.addManualStatus(id, status, label); changed() }
    fun archive(id: Long, archived: Boolean) = viewModelScope.launch { repo.setArchived(id, archived); changed() }
    fun delete(id: Long) = viewModelScope.launch { repo.delete(id); if (selected.value == id) selected.value = null; changed() }

    fun saveKey(key: String) {
        secrets.put(SecretStore.PARCEL_API_KEY, key.trim().ifEmpty { null })
        hasKey.value = secrets.has(SecretStore.PARCEL_API_KEY)
        message.value = if (hasKey.value) "Clé enregistrée (chiffrée sur l'appareil)." else "Clé supprimée : suivi manuel."
        changed()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParcelScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: ParcelViewModel = viewModel(factory = viewModelFactory {
        initializer { ParcelViewModel(context.applicationContext as Application, ParcelRepository.get(context)) }
    })
    val parcels by vm.parcels.collectAsState()
    val selected by vm.selected.collectAsState()
    val events by vm.events.collectAsState()
    val message by vm.message.collectAsState()
    val hasKey by vm.hasKey.collectAsState()
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) vm.message.value = "Notifications refusées : les changements de statut ne seront pas signalés."
    }

    var number by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var carrier by remember { mutableStateOf<Carrier?>(null) }
    val detected = remember(number) { Carrier.detect(number) }
    LaunchedEffect(detected) { carrier = detected.firstOrNull() }
    var keyInput by remember { mutableStateOf("") }

    GlassBackdrop {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { W4TopBar("Parcel Tracker", onBack) }
            message?.let { item { GlassCard(strong = true) { W4Text(it) } } }

            item { SectionHeader("Ajouter un colis") }
            item {
                GlassCard {
                    W4Field(number, { number = it }, "Numéro de suivi")
                    W4Field(label, { label = it }, "Libellé (ex. Baskets)")
                    Spacer(Modifier.height(8.dp))
                    W4Text(if (detected.isEmpty() && number.length >= 8) "Transporteur non reconnu : choisissez-le." else "Transporteur :", secondary = true)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (detected + Carrier.entries.filter { it !in detected }).forEach { c ->
                            GlassChip(c.label, carrier == c, { carrier = c })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    GlassButton("Suivre ce colis", {
                        vm.add(number, carrier ?: Carrier.OTHER, label); number = ""; label = ""
                        if (!W4Notify.canNotify(context)) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }, enabled = Carrier.normalize(number).length >= 5)
                }
            }

            item { SectionHeader("Mes colis") }
            if (parcels.isEmpty()) item { EmptyState("Aucun colis", "Ajoutez un numéro de suivi ci-dessus.") }
            items(parcels, key = { it.id }) { p ->
                GlassCard(onClick = { vm.selected.value = if (selected == p.id) null else p.id }, onClickLabel = "Afficher l'historique") {
                    W4Text("${p.parcelStatus.emoji} ${p.label}", style = MaterialTheme.typography.titleMedium)
                    W4Text("${p.carrierEnum.label} · ${p.trackingNumber}", secondary = true)
                    W4Text((p.statusLabel ?: p.parcelStatus.label) + (p.statusMillis?.let { " · ${TimeFormat.shortDay(it)} ${TimeFormat.hm(it)}" } ?: ""))
                    p.estimatedDelivery?.let { W4Text("Livraison estimée : ${TimeFormat.dayDate(it)}", secondary = true) }
                    p.lastError?.let { W4Text("⚠ $it", secondary = true) }
                    if (selected == p.id) ParcelDetail(p, events, vm, hasKey) { url -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }

            item { SectionHeader("API La Poste (facultatif)") }
            item {
                GlassCard {
                    W4Text("Le suivi automatique des envois La Poste, Colissimo et Chronopost utilise l'API officielle « Suivi v2 ». Créez une clé gratuite sur developer.laposte.fr puis collez-la ici. Seul le numéro de suivi est envoyé à La Poste.", secondary = true)
                    Spacer(Modifier.height(8.dp))
                    W4Text(if (hasKey) "✓ Clé configurée" else "Aucune clé : suivi manuel.")
                    W4Field(keyInput, { keyInput = it }, "Clé X-Okapi-Key", secret = true)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton("Enregistrer", { vm.saveKey(keyInput); keyInput = "" }, enabled = keyInput.isNotBlank())
                        if (hasKey) GlassButton("Supprimer", { vm.saveKey("") }, primary = false)
                        GlassButton("Obtenir une clé", {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://developer.laposte.fr/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }, primary = false)
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParcelDetail(p: ParcelEntity, events: List<ParcelEventEntity>, vm: ParcelViewModel, hasKey: Boolean, open: (String) -> Unit) {
    var manualStatus by remember { mutableStateOf(ParcelStatus.IN_TRANSIT) }
    var manualLabel by remember { mutableStateOf("") }
    Column {
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (p.carrierEnum.laPosteApi && hasKey) GlassIconButton(Icons.Filled.Refresh, "Actualiser ${p.label}", { vm.refresh(p.id) })
            p.carrierEnum.trackingPage(p.trackingNumber)?.let { url -> GlassButton("Suivi ${p.carrierEnum.label}", { open(url) }, primary = false) }
            GlassButton(if (p.archived) "Désarchiver" else "Archiver", { vm.archive(p.id, !p.archived) }, primary = false)
            GlassIconButton(Icons.Filled.Delete, "Supprimer ${p.label}", { vm.delete(p.id) })
        }
        SectionHeader("Historique")
        if (events.isEmpty()) W4Text("Aucun statut pour l'instant.", secondary = true)
        events.forEach { e ->
            Row(verticalAlignment = Alignment.Top) {
                W4Text("${TimeFormat.shortDay(e.millis)} ${TimeFormat.hm(e.millis)}", secondary = true, modifier = Modifier.weight(0.38f))
                W4Text(e.label + if (e.source == ParcelRepository.SOURCE_MANUAL) " (manuel)" else "", modifier = Modifier.weight(0.62f))
            }
        }
        SectionHeader("Ajouter un statut manuellement")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ParcelStatus.entries.filter { it != ParcelStatus.UNKNOWN }.forEach { s -> GlassChip("${s.emoji} ${s.label}", manualStatus == s, { manualStatus = s }) }
        }
        W4Field(manualLabel, { manualLabel = it }, "Détail (facultatif)")
        Spacer(Modifier.height(8.dp))
        GlassButton("Ajouter le statut", { vm.addManual(p.id, manualStatus, manualLabel); manualLabel = "" })
    }
}
