package com.glass.widgets.feature.campus

import android.Manifest
import android.app.Application
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.CourseItem
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.util.CalendarInfo
import com.glass.widgets.core.util.CalendarReader
import com.glass.widgets.core.util.TimeFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

class CampusViewModel(app: Application, private val repo: CampusRepository) : AndroidViewModel(app) {
    val sources = repo.dao.observeSources().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tasks = repo.dao.observeTasks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val courses = MutableStateFlow<List<CourseItem>>(emptyList())
    val calendars = MutableStateFlow<List<CalendarInfo>>(emptyList())
    val selectedCalendars = MutableStateFlow(repo.selectedCalendarIds())
    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)

    init { refreshLocal() }

    fun refreshLocal() = viewModelScope.launch {
        calendars.value = CalendarReader.calendars(getApplication())
        courses.value = repo.nextCourses(12)
        WidgetUpdater.updateType(getApplication(), WidgetType.SMART_CAMPUS)
    }

    private fun report(r: SyncResult) {
        message.value = when (r) {
            is SyncResult.Success -> "${r.events} cours importés sur les ${CampusRepository.WINDOW_DAYS} prochains jours."
            is SyncResult.Failure -> r.message
        }
    }

    private fun work(block: suspend () -> Unit) = viewModelScope.launch {
        busy.value = true
        try { block() } finally { busy.value = false; refreshLocal() }
    }

    fun addUrl(label: String, url: String) = work {
        val (_, r) = repo.addUrlSource(label, url)
        report(r)
        if (repo.dao.sources().any { it.kind == CampusRepository.KIND_URL }) CampusSyncWorker.schedule(getApplication())
    }

    fun importFile(uri: Uri, label: String) = work { report(repo.importFile(uri, label)) }
    fun sync(id: Long) = work { report(repo.sync(id)) }
    fun deleteSource(id: Long) = work {
        repo.deleteSource(id)
        if (repo.dao.sources().none { it.kind == CampusRepository.KIND_URL }) CampusSyncWorker.cancel(getApplication())
    }

    fun toggleCalendar(id: Long) {
        val s = selectedCalendars.value.toMutableSet().apply { if (!add(id)) remove(id) }
        repo.setSelectedCalendars(s); selectedCalendars.value = s
        refreshLocal()
    }

    fun saveTask(t: CampusTaskEntity) = work { repo.saveTask(t); message.value = "Enregistré." }
    fun setDone(t: CampusTaskEntity, done: Boolean) = work { repo.setDone(t, done) }
    fun deleteTask(id: Long) = work { repo.deleteTask(id) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CampusScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: CampusViewModel = viewModel(factory = viewModelFactory {
        initializer { CampusViewModel(context.applicationContext as Application, CampusRepository.get(context)) }
    })
    val sources by vm.sources.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val courses by vm.courses.collectAsState()
    val calendars by vm.calendars.collectAsState()
    val selected by vm.selectedCalendars.collectAsState()
    val message by vm.message.collectAsState()
    val busy by vm.busy.collectAsState()

    var label by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFile(uri, label.ifBlank { "Fichier ICS" })
    }
    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.message.value = if (granted) null else "Accès à l'agenda refusé : l'import depuis le calendrier Android est désactivé."
        vm.refreshLocal()
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) vm.message.value = "Notifications refusées : les rappels de devoirs ne s'afficheront pas."
    }

    GlassBackdrop {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { W4TopBar("Smart Campus", onBack) }
            message?.let { m -> item { GlassCard(strong = true) { W4Text(m) } } }

            item { SectionHeader("Prochains cours") }
            if (courses.isEmpty()) item {
                EmptyState("Aucun cours", if (sources.isEmpty() && selected.isEmpty())
                    "Importez votre emploi du temps : lien d'abonnement ICS (ex. export ADE de l'Université de Lorraine), fichier .ics ou agenda Android."
                else "Aucun cours à venir dans les sources choisies.")
            } else items(courses) { c ->
                GlassCard(contentPadding = PaddingValues(14.dp)) {
                    W4Text(c.title, style = MaterialTheme.typography.titleMedium)
                    W4Text(listOfNotNull("${TimeFormat.shortDay(c.startMillis)} ${CampusText.span(c)}", c.room).joinToString(" · "), secondary = true)
                }
            }

            item { SectionHeader("Abonnement ICS (URL)") }
            item {
                GlassCard {
                    W4Text("Collez le lien d'export iCalendar de votre emploi du temps (ADE : « Exporter l'agenda » → lien .ics). Il est actualisé chaque jour en arrière-plan (réseau requis) et reste consultable hors ligne.", secondary = true)
                    Spacer(Modifier.height(8.dp))
                    W4Field(label, { label = it }, "Nom (ex. L3 Informatique)")
                    W4Field(url, { url = it }, "Adresse https:// ou webcal://")
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton(if (busy) "Import…" else "S'abonner", { vm.addUrl(label, url); url = "" }, enabled = !busy && url.isNotBlank())
                        GlassButton("Fichier .ics", { pickFile.launch(arrayOf("text/calendar", "text/*", "application/octet-stream")) }, primary = false, enabled = !busy)
                    }
                }
            }
            items(sources, key = { it.id }) { s ->
                GlassCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            W4Text(s.label, style = MaterialTheme.typography.titleMedium)
                            W4Text((if (s.kind == CampusRepository.KIND_URL) "Abonnement" else "Fichier") + " · ${s.eventCount} cours" +
                                (s.lastSyncMillis?.let { " · mis à jour ${TimeFormat.relative(it)}" } ?: ""), secondary = true)
                            s.lastError?.let { W4Text("⚠ $it", secondary = true) }
                        }
                        if (s.kind == CampusRepository.KIND_URL) GlassIconButton(Icons.Filled.Refresh, "Actualiser ${s.label}", { vm.sync(s.id) })
                        Spacer(Modifier.padding(4.dp))
                        GlassIconButton(Icons.Filled.Delete, "Supprimer ${s.label}", { vm.deleteSource(s.id) })
                    }
                }
            }

            item { SectionHeader("Agendas Android") }
            item {
                GlassCard {
                    if (!CalendarReader.hasPermission(context)) {
                        W4Text("Autorisez l'accès à l'agenda pour utiliser un agenda déjà synchronisé (Google, Samsung…) comme emploi du temps.", secondary = true)
                        Spacer(Modifier.height(10.dp))
                        GlassButton("Autoriser l'agenda", { calendarPermission.launch(Manifest.permission.READ_CALENDAR) })
                    } else if (calendars.isEmpty()) {
                        W4Text("Aucun agenda trouvé sur l'appareil.", secondary = true)
                    } else {
                        W4Text("Choisissez les agendas qui contiennent vos cours :", secondary = true)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            calendars.forEach { c ->
                                GlassChip(c.name, c.id in selected, { vm.toggleCalendar(c.id) },
                                    Modifier.semantics { stateDescription = if (c.id in selected) "sélectionné" else "non sélectionné" })
                            }
                        }
                    }
                }
            }

            item { SectionHeader("Devoirs et examens") }
            item { TaskEditor(context, onSave = { vm.saveTask(it); if (!W4Notify.canNotify(context)) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }) }
            if (tasks.isEmpty()) item { W4Text("Aucun devoir ni examen enregistré.", secondary = true) }
            items(tasks, key = { it.id }) { t ->
                GlassCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            W4Text((if (t.isExam) "📝 " else "📚 ") + t.title, style = MaterialTheme.typography.titleMedium)
                            W4Text(listOfNotNull(t.course, "${TimeFormat.shortDay(t.dueMillis)} ${TimeFormat.hm(t.dueMillis)}",
                                if (t.done) "terminé" else TimeFormat.relative(t.dueMillis)).joinToString(" · "), secondary = true)
                        }
                        GlassChip(if (t.done) "Fait" else "À faire", t.done, { vm.setDone(t, !t.done) })
                        Spacer(Modifier.padding(4.dp))
                        GlassIconButton(Icons.Filled.Delete, "Supprimer ${t.title}", { vm.deleteTask(t.id) })
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskEditor(context: Context, onSave: (CampusTaskEntity) -> Unit) {
    var title by remember { mutableStateOf("") }
    var course by remember { mutableStateOf("") }
    var exam by remember { mutableStateOf(false) }
    var due by remember { mutableStateOf<Long?>(null) }
    var remind by remember { mutableStateOf<Int?>(24 * 60) }
    GlassCard {
        GlassSegmented(listOf(false, true), exam, { if (it) "Examen" else "Devoir" }, { exam = it }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        W4Field(title, { title = it }, "Intitulé")
        W4Field(course, { course = it }, "Matière (facultatif)")
        Spacer(Modifier.height(8.dp))
        GlassButton(due?.let { "Échéance : ${TimeFormat.shortDay(it)} ${TimeFormat.hm(it)}" } ?: "Choisir la date et l'heure", {
            val cal = Calendar.getInstance()
            DatePickerDialog(context, { _, y, m, d ->
                TimePickerDialog(context, { _, h, min ->
                    due = Calendar.getInstance().apply { set(y, m, d, h, min, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                }, 8, 0, true).show()
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }, primary = false)
        Spacer(Modifier.height(8.dp))
        W4Text("Rappel :", secondary = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(null to "Aucun", 60 to "1 h avant", 24 * 60 to "1 jour avant", 2 * 24 * 60 to "2 jours avant").forEach { (v, l) ->
                GlassChip(l, remind == v, { remind = v })
            }
        }
        Spacer(Modifier.height(10.dp))
        GlassButton("Ajouter", {
            onSave(CampusTaskEntity(title = title.trim(), course = course.trim().ifBlank { null },
                kind = if (exam) CampusTaskEntity.KIND_EXAM else CampusTaskEntity.KIND_HOMEWORK, dueMillis = due!!, remindMinutesBefore = remind))
            title = ""; course = ""; due = null
        }, enabled = title.isNotBlank() && due != null)
    }
}
