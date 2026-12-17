package com.glass.widgets.feature.night

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.FavoriteContact
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.dripr.W3Ui
import com.glass.widgets.feature.drops.Countdown
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class NightViewModel(private val repo: NightRepository, private val refresh: suspend () -> Unit) : ViewModel() {
    val state = MutableStateFlow<NightState?>(null)
    val message = MutableStateFlow<String?>(null)
    val ownContacts = MutableStateFlow(repo.ownContacts)
    val address = MutableStateFlow(repo.homeAddress.orEmpty())

    init { reload() }

    fun reload() = viewModelScope.launch { state.value = runCatching { repo.load() }.getOrNull(); ownContacts.value = repo.ownContacts }

    fun saveAddress(a: String) { repo.homeAddress = a; address.value = a; message.value = if (a.isBlank()) "Adresse effacée" else "Adresse enregistrée"; changed() }
    fun addContact(c: FavoriteContact?) {
        message.value = when {
            c == null -> "Contact illisible"
            repo.addContact(c) -> "${c.name} ajouté"
            else -> "Contact déjà présent ou limite de ${NightRepository.MAX_CONTACTS} atteinte"
        }
        changed()
    }
    fun removeContact(c: FavoriteContact) { repo.removeContact(c); changed() }
    private fun changed() { reload(); viewModelScope.launch { refresh() } }
}

private fun start(context: Context, i: Intent?) { if (i != null) runCatching { context.startActivity(i) } }

@Composable
fun NightScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val vm: NightViewModel = viewModel(factory = viewModelFactory {
        initializer { NightViewModel(NightRepository.get(app)) { runCatching { WidgetUpdater.updateType(app, WidgetType.NIGHT_MODE) } } }
    })
    val state by vm.state.collectAsState()
    val message by vm.message.collectAsState()
    val own by vm.ownContacts.collectAsState()
    val saved by vm.address.collectAsState()
    var address by remember(saved) { mutableStateOf(saved) }
    val calLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        vm.message.value = if (ok) null else "Permission refusée : seuls les événements de Concert Radar sont affichés."
        vm.reload()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.data?.let { vm.addContact(NightRepository.readPickedContact(context, it)) }
    }
    LaunchedEffect(Unit) { vm.reload() }

    W3Ui.Screen("Night Mode", onBack, actions = { GlassIconButton(Icons.Filled.Refresh, "Actualiser", { vm.reload() }) }) {
        message?.let { GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding, onClick = { vm.message.value = null }, onClickLabel = "Masquer") { W3Ui.Body(it) }; Spacer(Modifier.height(8.dp)) }
        val s = state ?: return@Screen

        if (s.musicApps.isNotEmpty()) {
            SectionHeader("Musique")
            W3Ui.Flow { s.musicApps.forEach { m -> GlassButton("${m.emoji} ${m.label}", { start(context, NightRepository.launchIntent(context, m.packageName)) }, primary = false) } }
        }

        SectionHeader("Ce soir")
        if (s.events.isEmpty()) W3Ui.Caption("Aucun événement ce soir (Concert Radar" + (if (s.calendarPermission) " et calendrier)." else ")."))
        s.events.forEach { e ->
            val cd = Countdown.of(e.startMillis, s.now, e.endMillis ?: (e.startMillis + 3 * 3_600_000L))
            GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
                W3Ui.Title(e.title)
                W3Ui.Caption(listOfNotNull(TimeFormat.hm(e.startMillis), e.location, e.source).joinToString(" · "))
                W3Ui.Body(cd.label)
            }
            Spacer(Modifier.height(8.dp))
        }
        if (!s.calendarPermission) GlassButton("Inclure mon calendrier", { calLauncher.launch(Manifest.permission.READ_CALENDAR) }, Modifier.fillMaxWidth(), primary = false)

        SectionHeader("Retour à la maison")
        GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
            W3Ui.Field(address, { address = it.take(200) }, "Adresse du domicile")
            Spacer(Modifier.height(8.dp))
            GlassButton("Enregistrer l'adresse", { vm.saveAddress(address) }, Modifier.fillMaxWidth(), enabled = address != saved)
            if (s.routes.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                W3Ui.Flow { s.routes.forEach { r -> GlassButton("🏠 ${r.label}", { start(context, NightRepository.routeIntent(r)) }, primary = r == s.routes.first()) } }
            }
        }

        SectionHeader("Contacts favoris")
        if (s.contacts.isEmpty()) W3Ui.Caption("Aucun contact favori.")
        s.contacts.forEach { c ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassButton("📞 ${c.name}", { start(context, NightRepository.dialIntent(c.phone)) }, Modifier.weight(1f), primary = false)
                if (c in own) { Spacer(Modifier.width(8.dp)); GlassIconButton(Icons.Filled.Close, "Retirer ${c.name}", { vm.removeContact(c) }) }
            }
            Spacer(Modifier.height(6.dp))
        }
        GlassButton("Choisir un contact", {
            runCatching { picker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
                .onFailure { vm.message.value = "Aucune application de contacts disponible" }
        }, Modifier.fillMaxWidth(), primary = false, enabled = own.size < NightRepository.MAX_CONTACTS)

        if (s.departures.isNotEmpty()) {
            SectionHeader("Transports")
            s.departures.forEach { d ->
                GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
                    Column {
                        W3Ui.Title("${d.line} → ${d.direction}")
                        W3Ui.Caption("${d.stopName} · ${TimeFormat.hm(d.departureMillis)} · ${NightLogic.departureLabel(d)}")
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        if (s.isEmpty && s.setupHints.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            EmptyState("Configurez votre soirée", s.setupHints.joinToString("\n"))
        }
    }
}

object NightFeature {
    val screen: FeatureScreen = FeatureScreen { id, onBack -> NightScreen(id, onBack) }
}
