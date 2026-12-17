package com.glass.widgets.feature.concert

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.selection.toggleable
import androidx.core.app.ActivityCompat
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
import com.glass.widgets.core.util.CalendarEvent
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.dripr.W3Ui
import com.glass.widgets.feature.drops.Countdown
import com.glass.widgets.feature.drops.DateTimeField
import com.glass.widgets.feature.drops.NotificationPermissionCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ConcertViewModel(private val repo: ConcertRepository, private val refresh: suspend () -> Unit) : ViewModel() {
    val concerts: StateFlow<List<ConcertEntity>> = repo.observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val message = MutableStateFlow<String?>(null)
    /** null = sélecteur fermé. */
    val candidates = MutableStateFlow<CalendarCandidates?>(null)

    fun save(c: ConcertEntity) = viewModelScope.launch {
        runCatching { repo.save(c) }.onSuccess { message.value = "« ${c.headline} » enregistré"; refresh() }.onFailure { message.value = it.message }
    }

    fun delete(c: ConcertEntity) = viewModelScope.launch { repo.delete(c.id); message.value = "« ${c.headline} » supprimé"; refresh() }

    fun loadCalendar() = viewModelScope.launch { candidates.value = repo.calendarCandidates() }
    fun closeCalendar() { candidates.value = null }

    fun importEvents(events: List<CalendarEvent>) = viewModelScope.launch {
        val (added, updated) = repo.importFromCalendar(events)
        candidates.value = null
        message.value = "Calendrier : $added ajouté(s), $updated mis à jour"
        refresh()
    }

    suspend fun importImage(uri: Uri) = repo.importImage(uri)
    suspend fun importTicket(uri: Uri): Result<Pair<String, String>> = runCatching { repo.importTicket(uri) }
}

private fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

@Composable
fun ConcertScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext
    val vm: ConcertViewModel = viewModel(factory = viewModelFactory {
        initializer { ConcertViewModel(ConcertRepository.get(app)) { runCatching { WidgetUpdater.updateTypes(app, WidgetType.CONCERT_RADAR, WidgetType.NIGHT_MODE) } } }
    })
    var editing by remember { mutableStateOf<ConcertEntity?>(null) }
    val candidates by vm.candidates.collectAsState()
    editing?.let { c -> ConcertEditor(c, vm) { editing = null }; return }
    candidates?.let { CalendarPicker(it, vm); return }

    val concerts by vm.concerts.collectAsState()
    val message by vm.message.collectAsState()
    val now = System.currentTimeMillis()
    val upcoming = concerts.filter { (it.endAt ?: (it.startAt + 3 * 3_600_000L)) >= now }
    val past = concerts.filter { (it.endAt ?: (it.startAt + 3 * 3_600_000L)) < now }
    val newConcert = {
        val start = java.time.LocalDate.now().plusDays(1).atTime(20, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        ConcertEntity(artist = "", startAt = start)
    }

    W3Ui.Screen("Concert Radar", onBack, actions = { GlassIconButton(Icons.Filled.Add, "Ajouter un concert ou une soirée", { editing = newConcert() }) }) {
        message?.let { GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding, onClick = { vm.message.value = null }, onClickLabel = "Masquer") { W3Ui.Body(it) }; Spacer(Modifier.height(8.dp)) }
        NotificationPermissionCard()

        SectionHeader("À venir (${upcoming.size})")
        if (upcoming.isEmpty()) EmptyState("Aucun concert ni soirée", "Ajoutez un événement à la main ou importez-le depuis votre calendrier.",
            actionLabel = "Ajouter un événement", onAction = { editing = newConcert() })
        upcoming.forEach { c -> ConcertRow(c, now) { editing = c }; Spacer(Modifier.height(8.dp)) }

        SectionHeader("Importer depuis le calendrier")
        GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
            W3Ui.Caption("Choisissez les événements de votre agenda (Samsung Calendar, Google Agenda…) à suivre dans Concert Radar.")
            Spacer(Modifier.height(8.dp))
            GlassButton("Parcourir le calendrier", vm::loadCalendar, Modifier.fillMaxWidth(), primary = false)
        }

        if (past.isNotEmpty()) {
            SectionHeader("Passés (${past.size})")
            past.takeLast(10).reversed().forEach { c -> ConcertRow(c, now) { editing = c }; Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun ConcertRow(c: ConcertEntity, now: Long, onEdit: () -> Unit) {
    val context = LocalContext.current
    val cd = Countdown.of(c.startAt, now, c.endAt ?: (c.startAt + 3 * 3_600_000L))
    GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            W3Ui.Thumb(c.imagePath, 0xFF2B1F3A.toInt(), c.concertType.emoji, "Image de ${c.headline}", 56.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                W3Ui.Title(c.headline)
                val sub = listOfNotNull(c.title.takeIf { it.isNotBlank() && it != c.headline }, c.concertType.label, c.venue.ifBlank { null })
                W3Ui.Caption(sub.joinToString(" · "))
                W3Ui.Caption("${TimeFormat.dayDate(c.startAt)} · ${TimeFormat.hm(c.startAt)}")
                Text(cd.label + if (!cd.isPast && cd.label != "En cours") " (${cd.compact})" else "", color = Glass.tokens.accent)
            }
            GlassIconButton(Icons.Filled.Edit, "Modifier ${c.headline}", onEdit)
        }
        if (c.hasTicket) {
            Spacer(Modifier.height(6.dp))
            GlassButton("🎫 Ouvrir le billet", {
                ConcertRepository.ticketIntent(context, c)?.let { i -> runCatching { context.startActivity(i) } }
            }, Modifier.fillMaxWidth(), primary = false)
        }
    }
}

@Composable
private fun CalendarPicker(state: CalendarCandidates, vm: ConcertViewModel) {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) vm.loadCalendar() else refused = true }
    W3Ui.Screen("Importer du calendrier", vm::closeCalendar) {
        when (state) {
            CalendarCandidates.PermissionDenied -> {
                val permanently = refused && context.findActivity()?.let { !ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.READ_CALENDAR) } == true
                EmptyState(
                    "Accès au calendrier nécessaire",
                    if (!refused) "Concert Radar lit votre agenda uniquement pour vous laisser choisir les événements à importer. Rien n'est modifié."
                    else "Permission refusée : l'import depuis le calendrier est indisponible. Vous pouvez toujours ajouter vos événements à la main.",
                    actionLabel = if (permanently) "Ouvrir les réglages de l'app" else "Autoriser l'accès au calendrier",
                    onAction = {
                        if (permanently) runCatching {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } else launcher.launch(Manifest.permission.READ_CALENDAR)
                    },
                )
            }
            is CalendarCandidates.Events -> {
                var selected by remember(state) { mutableStateOf(emptySet<String>()) }
                if (state.events.isEmpty()) EmptyState("Aucun événement", "Aucun événement dans votre calendrier pour les 4 prochains mois.")
                state.events.forEach { e ->
                    val key = ConcertMapping.calendarKey(e)
                    val imported = key in state.alreadyImported
                    val checked = key in selected
                    GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
                        Row(
                            Modifier.fillMaxWidth().defaultMinSize(minHeight = Glass.tokens.minTouch)
                                .toggleable(checked, role = Role.Checkbox) { selected = if (it) selected + key else selected - key },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                W3Ui.Title(e.title)
                                W3Ui.Caption(listOfNotNull("${TimeFormat.dayDate(e.startMillis)} · ${if (e.allDay) "journée" else TimeFormat.hm(e.startMillis)}", e.location?.ifBlank { null }).joinToString(" · "))
                                if (imported) W3Ui.Caption("Déjà importé (sera mis à jour)")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(8.dp))
                GlassButton("Importer ${selected.size} événement(s)", {
                    vm.importEvents(state.events.filter { ConcertMapping.calendarKey(it) in selected })
                }, Modifier.fillMaxWidth(), enabled = selected.isNotEmpty())
            }
        }
    }
}

@Composable
private fun ConcertEditor(initial: ConcertEntity, vm: ConcertViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    var c by remember { mutableStateOf(initial) }
    var confirm by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { vm.importImage(uri)?.let { c = c.copy(imagePath = it) } ?: run { error = "Image illisible" } }
    }
    val ticketPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            vm.importTicket(uri).onSuccess { (p, m) -> c = c.copy(ticketPath = p, ticketMime = m); error = null }.onFailure { error = it.message }
        }
    }
    W3Ui.Screen(if (initial.id == 0L) "Nouvel événement" else "Modifier l'événement", onClose) {
        error?.let { GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) { W3Ui.Body(it) }; Spacer(Modifier.height(8.dp)) }
        GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                W3Ui.Thumb(c.imagePath, 0xFF2B1F3A.toInt(), c.concertType.emoji, "Image d'artiste", 72.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    GlassButton(if (c.imagePath == null) "Image d'artiste" else "Changer l'image",
                        { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, primary = false)
                    if (c.imagePath != null) GlassButton("Retirer l'image", { c = c.copy(imagePath = null) }, primary = false)
                }
            }
            Spacer(Modifier.height(8.dp))
            W3Ui.Field(c.artist, { c = c.copy(artist = it.take(80)) }, "Artiste")
            Spacer(Modifier.height(8.dp))
            W3Ui.Field(c.title, { c = c.copy(title = it.take(120)) }, "Titre (tournée, nom de la soirée…)")
            Spacer(Modifier.height(8.dp))
            W3Ui.Field(c.venue, { c = c.copy(venue = it.take(120)) }, "Lieu")
        }
        SectionHeader("Type")
        W3Ui.Flow { ConcertType.entries.forEach { t -> GlassChip("${t.emoji} ${t.label}", c.concertType == t, { c = c.copy(type = t.name) }) } }
        SectionHeader("Date et heure")
        DateTimeField(c.startAt, { c = c.copy(startAt = it, endAt = c.endAt?.takeIf { e -> e > it }) }, "Début")
        Spacer(Modifier.height(8.dp))
        if (c.endAt == null) GlassButton("Ajouter une heure de fin", { c = c.copy(endAt = c.startAt + 3 * 3_600_000L) }, Modifier.fillMaxWidth(), primary = false)
        else {
            DateTimeField(c.endAt!!, { c = c.copy(endAt = it) }, "Fin")
            GlassButton("Retirer l'heure de fin", { c = c.copy(endAt = null) }, Modifier.fillMaxWidth(), primary = false)
        }
        SectionHeader("Rappels")
        W3Ui.Caption("Choisissez un ou plusieurs délais avant le début.")
        Spacer(Modifier.height(6.dp))
        W3Ui.Flow {
            ConcertMapping.reminderChoices.forEach { (m, l) ->
                val on = m in c.reminderMinutes
                GlassChip(l, on, { c = c.copy(reminders = ConcertMapping.formatReminders(if (on) c.reminderMinutes - m else c.reminderMinutes + m)) })
            }
        }
        SectionHeader("Billet")
        GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
            W3Ui.Field(c.ticketUrl.orEmpty(), { c = c.copy(ticketUrl = it.take(500)) }, "Lien du billet (facultatif)", keyboard = KeyboardType.Uri)
            Spacer(Modifier.height(8.dp))
            if (c.ticketPath == null) GlassButton("Joindre un billet (PDF ou image)", { ticketPicker.launch(arrayOf("application/pdf", "image/*")) }, Modifier.fillMaxWidth(), primary = false)
            else {
                W3Ui.Caption(if (c.ticketMime == "application/pdf") "Billet PDF enregistré dans l'app" else "Billet (image) enregistré dans l'app")
                Spacer(Modifier.height(6.dp))
                GlassButton("Ouvrir le billet", { ConcertRepository.ticketIntent(context, c)?.let { runCatching { context.startActivity(it) } } }, Modifier.fillMaxWidth(), primary = false)
                Spacer(Modifier.height(6.dp))
                GlassButton("Retirer le fichier", { c = c.copy(ticketPath = null, ticketMime = null) }, Modifier.fillMaxWidth(), primary = false)
            }
        }
        Spacer(Modifier.height(16.dp))
        GlassButton("Enregistrer", { vm.save(c); onClose() }, Modifier.fillMaxWidth(), enabled = c.headline.isNotBlank())
        if (initial.id != 0L) {
            Spacer(Modifier.height(8.dp))
            if (!confirm) GlassButton("Supprimer", { confirm = true }, Modifier.fillMaxWidth(), primary = false)
            else GlassButton("Confirmer la suppression", { vm.delete(initial); onClose() }, Modifier.fillMaxWidth(), color = Glass.tokens.danger)
        }
    }
}

object ConcertFeature {
    val screen: FeatureScreen = FeatureScreen { id, onBack -> ConcertScreen(id, onBack) }

    fun events(context: Context): EventSource = object : EventSource {
        override suspend fun upcoming(limit: Int, withinHours: Int): List<UpcomingEvent> = runCatching {
            val until = System.currentTimeMillis() + withinHours * 3_600_000L
            ConcertRepository.get(context).upcoming().filter { it.startAt <= until }.take(limit).map { c ->
                UpcomingEvent(
                    title = listOfNotNull(c.headline, c.title.takeIf { it.isNotBlank() && it != c.headline }).joinToString(" — "),
                    startMillis = c.startAt, endMillis = c.endAt, location = c.venue.ifBlank { null }, source = "Concert Radar", url = c.ticketUrl,
                )
            }
        }.getOrDefault(emptyList())
    }
}
