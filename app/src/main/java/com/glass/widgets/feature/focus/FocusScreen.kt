package com.glass.widgets.feature.focus

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.contracts.TaskItem
import com.glass.widgets.core.contracts.TaskSource
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.GlassSlider
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.focus.common.W2ConfirmDialog
import com.glass.widgets.feature.focus.common.W2InstancePicker
import com.glass.widgets.feature.focus.common.W2Label
import com.glass.widgets.feature.focus.common.W2Screen
import com.glass.widgets.feature.focus.common.W2TextField
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

object FocusFeature {
    val screen = FeatureScreen { appWidgetId, onBack -> FocusScreen(appWidgetId, onBack) }

    /** Tâches prioritaires non terminées, pour JARVIS. */
    fun tasks(context: Context): TaskSource = object : TaskSource {
        override suspend fun priorityTasks(limit: Int): List<TaskItem> =
            runCatching { FocusRepository.get(context.applicationContext).openTasks(limit) }.getOrDefault(emptyList())
                .map { TaskItem(it.id, it.title, it.dueMillis, it.priority, it.done) }
    }
}

class FocusViewModel(private val context: Context, val repo: FocusRepository) : ViewModel() {
    val state: StateFlow<TimerState?> = repo.observeState().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val settings: StateFlow<PomodoroSettings> = repo.observeSettings().stateIn(viewModelScope, SharingStarted.Eagerly, PomodoroSettings())
    val tasks: StateFlow<List<TaskEntity>> = repo.observeTasks().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val goals: StateFlow<List<GoalStatus>> = repo.observeGoalsToday().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val stats: StateFlow<FocusStatsSummary?> = repo.observeStats().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init { viewModelScope.launch { repo.state() } }

    fun run(block: suspend FocusRepository.() -> Unit) { viewModelScope.launch { repo.block() } }

    suspend fun instanceView(id: Int): FocusView = AppContainer.get(context).widgetConfigs.getOrCreate(id, WidgetType.FOCUS)
        .setting(FocusWidget.KEY_VIEW, FocusView.BOTH.name).let { runCatching { FocusView.valueOf(it) }.getOrDefault(FocusView.BOTH) }

    fun setInstanceView(id: Int, view: FocusView) = viewModelScope.launch {
        AppContainer.get(context).widgetConfigs.updateSettings(id, WidgetType.FOCUS, mapOf(FocusWidget.KEY_VIEW to view.name))
    }
}

@Composable
fun FocusScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val vm: FocusViewModel = viewModel(factory = viewModelFactory { initializer { FocusViewModel(context, FocusRepository.get(context)) } })
    val state by vm.state.collectAsState()
    val settings by vm.settings.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val goals by vm.goals.collectAsState()
    val stats by vm.stats.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state?.running) {
        while (state?.running == true) { now = System.currentTimeMillis(); delay(1000) }
        now = System.currentTimeMillis()
    }
    var notifAllowed by remember { mutableStateOf(FocusNotifications.canNotify(context)) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifAllowed = FocusNotifications.canNotify(context) }
    var selectedInstance by remember { mutableStateOf(appWidgetId) }
    var instanceView by remember { mutableStateOf<FocusView?>(null) }
    LaunchedEffect(selectedInstance) { instanceView = selectedInstance?.let { vm.instanceView(it) } }
    var confirmDeleteDone by remember { mutableStateOf(false) }

    W2Screen("Focus", onBack) {
        item { SectionHeader("Minuteur") }
        item {
            val s = state
            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                if (s == null) { Text("Chargement…", color = Glass.tokens.onGlassSecondary); return@GlassCard }
                GlassSegmented(TimerMode.entries.toList(), s.mode, { if (it == TimerMode.POMODORO) "Pomodoro" else "Chronomètre" },
                    { vm.run { switchMode(it) } })
                Spacer(Modifier.height(16.dp))
                TimerDisplay(s, now, settings)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(if (s.running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (s.running) "Mettre en pause" else if (s.isIdle) "Démarrer" else "Reprendre",
                        { if (!notifAllowed && Build.VERSION.SDK_INT >= 33 && s.isIdle) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS); vm.run { toggle() } },
                        filled = Glass.tokens.accent, size = 72.dp)
                    if (s.mode == TimerMode.POMODORO) {
                        GlassIconButton(Icons.Filled.Refresh, "Réinitialiser", { vm.run { reset() } })
                        GlassIconButton(Icons.Filled.SkipNext, "Passer à la phase suivante", { vm.run { skip() } })
                    } else {
                        GlassIconButton(Icons.Filled.Stop, "Terminer et enregistrer", { vm.run { finishStopwatch() } })
                        GlassIconButton(Icons.Filled.Refresh, "Remettre à zéro sans enregistrer", { vm.run { reset() } })
                    }
                }
                if (!notifAllowed) {
                    Spacer(Modifier.height(14.dp))
                    Text("Notifications désactivées : la fin des sessions ne sera pas signalée (le minuteur fonctionne quand même).",
                        style = MaterialTheme.typography.bodySmall, color = Glass.tokens.warning)
                    if (Build.VERSION.SDK_INT >= 33) {
                        Spacer(Modifier.height(8.dp))
                        GlassButton("Autoriser les notifications", { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }, primary = false)
                    }
                }
            }
        }

        item { SectionHeader("Réglages Pomodoro") }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                GlassSlider(settings.focusMin.toFloat(), { vm.run { updateSettings(settings.copy(focusMin = it.roundToInt())) } },
                    "Concentration", valueRange = 5f..90f, step = 5f, valueText = { "${it.roundToInt()} min" })
                Spacer(Modifier.height(10.dp))
                GlassSlider(settings.shortBreakMin.toFloat(), { vm.run { updateSettings(settings.copy(shortBreakMin = it.roundToInt())) } },
                    "Pause courte", valueRange = 1f..30f, step = 1f, valueText = { "${it.roundToInt()} min" })
                Spacer(Modifier.height(10.dp))
                GlassSlider(settings.longBreakMin.toFloat(), { vm.run { updateSettings(settings.copy(longBreakMin = it.roundToInt())) } },
                    "Pause longue", valueRange = 5f..60f, step = 5f, valueText = { "${it.roundToInt()} min" })
                Spacer(Modifier.height(10.dp))
                GlassSlider(settings.cyclesBeforeLong.toFloat(), { vm.run { updateSettings(settings.copy(cyclesBeforeLong = it.roundToInt())) } },
                    "Sessions avant la pause longue", valueRange = 1f..8f, step = 1f, valueText = { "${it.roundToInt()}" })
                Spacer(Modifier.height(10.dp))
                GlassSlider(settings.dailyFocusGoalMin.toFloat(), { vm.run { updateSettings(settings.copy(dailyFocusGoalMin = it.roundToInt())) } },
                    "Objectif quotidien de concentration", valueRange = 0f..480f, step = 15f,
                    valueText = { if (it < 1f) "désactivé" else "${it.roundToInt()} min" })
                Spacer(Modifier.height(6.dp))
                W2Switch("Enchaîner automatiquement les pauses", settings.autoStartBreaks) { vm.run { updateSettings(settings.copy(autoStartBreaks = it)) } }
                W2Switch("Relancer automatiquement la concentration", settings.autoStartFocus) { vm.run { updateSettings(settings.copy(autoStartFocus = it)) } }
            }
        }

        item { SectionHeader("Tâches", action = {
            if (tasks.any { it.done }) GlassButton("Vider les terminées", { confirmDeleteDone = true }, primary = false)
        }) }
        item { TaskComposer { title, prio, due -> vm.run { addTask(title, prio, due) } } }
        if (tasks.isEmpty()) item { Text("Aucune tâche pour l'instant.", color = Glass.tokens.onGlassSecondary) }
        items(tasks, key = { it.id }) { task -> TaskRowUi(task, onToggle = { vm.run { toggleTask(task.id) } }, onDelete = { vm.run { deleteTask(task.id) } }) }

        item { SectionHeader("Objectifs du jour") }
        item { DailyGoalsEditor(goals, vm.repo) }

        item { SectionHeader("Statistiques") }
        item { StatsCard(stats, settings) }

        item { SectionHeader("Widget") }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W2InstancePicker(WidgetType.FOCUS, appWidgetId) { selectedInstance = it }
                val id = selectedInstance
                if (id == null) {
                    Text("Aucun widget Focus posé sur l'écran d'accueil. Les réglages ci-dessus s'appliqueront dès que vous en ajouterez un.",
                        color = Glass.tokens.onGlassSecondary, style = MaterialTheme.typography.bodyMedium)
                } else {
                    W2Label("Contenu affiché")
                    Spacer(Modifier.height(6.dp))
                    GlassSegmented(FocusView.entries.toList(), instanceView ?: FocusView.BOTH, { it.label }, { v ->
                        instanceView = v; vm.setInstanceView(id, v)
                    })
                }
            }
        }
    }
    if (confirmDeleteDone) {
        W2ConfirmDialog("Supprimer les tâches terminées ?", "Les tâches cochées seront définitivement supprimées.", "Supprimer",
            onConfirm = { vm.run { deleteDoneTasks() } }, onDismiss = { confirmDeleteDone = false })
    }
}

@Composable
private fun TimerDisplay(s: TimerState, now: Long, settings: PomodoroSettings) {
    val t = Glass.tokens
    val ms = if (s.mode == TimerMode.POMODORO) s.remaining(now) else s.elapsed(now)
    val total = (ms + if (s.mode == TimerMode.POMODORO) 999 else 0) / 1000
    val txt = if (total >= 3600) "%d:%02d:%02d".format(total / 3600, (total / 60) % 60, total % 60) else "%02d:%02d".format(total / 60, total % 60)
    val label = if (s.mode == TimerMode.POMODORO) s.phase.label else "Chronomètre"
    val status = if (s.running) "en cours" else if (s.isIdle) "prêt" else "en pause"
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { stateDescription = "$label $status, $txt" }) {
        Text("$label · $status", color = t.onGlassSecondary, style = MaterialTheme.typography.labelLarge)
        Text(txt, color = t.onGlass, fontSize = 64.sp, style = MaterialTheme.typography.displayLarge)
        if (s.mode == TimerMode.POMODORO) {
            val c = settings.cyclesBeforeLong
            Text("Session ${s.completedInCycle % c + if (s.phase == Phase.FOCUS) 1 else 0} sur $c avant la pause longue",
                color = t.onGlassSecondary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun W2Switch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val t = Glass.tokens
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = t.minTouch).clickable(role = androidx.compose.ui.semantics.Role.Switch) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = t.onGlass, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, null, colors = SwitchDefaults.colors(checkedTrackColor = t.accent))
    }
}

private enum class DueChoice(val label: String) { NONE("Sans échéance"), TODAY("Aujourd'hui"), TOMORROW("Demain"), WEEK("Dimanche") }

@Composable
private fun TaskComposer(onAdd: (String, Int, Long?) -> Unit) {
    var title by remember { mutableStateOf("") }
    var prio by remember { mutableStateOf(1) }
    var due by remember { mutableStateOf(DueChoice.NONE) }
    GlassCard(Modifier.fillMaxWidth()) {
        W2TextField(title, { title = it }, "Nouvelle tâche")
        Spacer(Modifier.height(10.dp))
        W2Label("Priorité")
        Spacer(Modifier.height(4.dp))
        GlassSegmented(listOf(0, 1, 2), prio, { when (it) { 2 -> "Haute"; 1 -> "Normale"; else -> "Basse" } }, { prio = it })
        Spacer(Modifier.height(10.dp))
        W2Label("Échéance")
        Spacer(Modifier.height(4.dp))
        GlassSegmented(DueChoice.entries.toList(), due, { it.label }, { due = it })
        Spacer(Modifier.height(12.dp))
        GlassButton("Ajouter la tâche", {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val dueMs = when (due) {
                DueChoice.NONE -> null
                DueChoice.TODAY -> today.atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
                DueChoice.TOMORROW -> today.plusDays(1).atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
                DueChoice.WEEK -> today.plusDays((7 - today.dayOfWeek.value).toLong()).atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
            }
            onAdd(title, prio, dueMs); title = ""
        }, icon = Icons.Filled.Add, enabled = title.isNotBlank())
    }
}

@Composable
private fun TaskRowUi(task: TaskEntity, onToggle: () -> Unit, onDelete: () -> Unit) {
    val t = Glass.tokens
    var confirm by remember { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(if (task.done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                if (task.done) "Marquer « ${task.title} » comme à faire" else "Marquer « ${task.title} » comme terminée", onToggle,
                tint = if (task.done) t.success else null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(task.title, color = if (task.done) t.onGlassSecondary else t.onGlass, style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null)
                val prio = when (task.priority) { 2 -> "Priorité haute"; 1 -> "Priorité normale"; else -> "Priorité basse" }
                Text(prio + (task.dueMillis?.let { " · échéance ${TimeFormat.shortDay(it)}" } ?: ""), color = t.onGlassSecondary,
                    style = MaterialTheme.typography.bodySmall)
            }
            GlassIconButton(Icons.Filled.Delete, "Supprimer « ${task.title} »", { confirm = true })
        }
    }
    if (confirm) W2ConfirmDialog("Supprimer la tâche ?", "« ${task.title} » sera définitivement supprimée.", "Supprimer", onDelete) { confirm = false }
}

/** Éditeur d'objectifs quotidiens — partagé avec l'écran Day Progress. */
@Composable
fun DailyGoalsEditor(goals: List<GoalStatus>, repo: FocusRepository) {
    val t = Glass.tokens
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("1") }
    var toDelete by remember { mutableStateOf<GoalStatus?>(null) }
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Remis à zéro chaque jour à minuit. Visibles dans les widgets Focus et Day Progress.",
            color = t.onGlassSecondary, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(10.dp))
        if (goals.isEmpty()) Text("Aucun objectif. Ajoutez-en un ci-dessous.", color = t.onGlassSecondary)
        goals.forEachIndexed { index, g ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(if (g.done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    if (g.isCounter) "Ajouter 1 à « ${g.goal.title} »" else if (g.done) "Décocher « ${g.goal.title} »" else "Cocher « ${g.goal.title} »",
                    { scope.launch { repo.tapGoal(g.goal.id) } }, tint = if (g.done) t.success else null)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.goal.title, color = t.onGlass, style = MaterialTheme.typography.bodyLarge)
                    if (g.isCounter) Text("${g.count} / ${g.goal.target}", color = t.onGlassSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (g.isCounter) GlassIconButton(Icons.Filled.Remove, "Retirer 1 à « ${g.goal.title} »", { scope.launch { repo.adjustGoal(g.goal.id, -1) } }, size = 48.dp)
                if (index > 0) GlassIconButton(Icons.Filled.KeyboardArrowUp, "Monter « ${g.goal.title} »", { scope.launch { repo.moveGoal(g.goal.id, -1) } }, size = 48.dp)
                if (index < goals.lastIndex) GlassIconButton(Icons.Filled.KeyboardArrowDown, "Descendre « ${g.goal.title} »", { scope.launch { repo.moveGoal(g.goal.id, 1) } }, size = 48.dp)
                GlassIconButton(Icons.Filled.Delete, "Supprimer l'objectif « ${g.goal.title} »", { toDelete = g }, size = 48.dp)
            }
        }
        Spacer(Modifier.height(12.dp))
        W2TextField(title, { title = it }, "Nouvel objectif (ex. Boire 8 verres d'eau)")
        Spacer(Modifier.height(8.dp))
        W2TextField(target, { v -> target = v.filter { it.isDigit() }.take(2) }, "Nombre de fois par jour (1 = case à cocher)", number = true)
        Spacer(Modifier.height(10.dp))
        GlassButton("Ajouter l'objectif", {
            scope.launch { repo.addGoal(title, target.toIntOrNull() ?: 1) }; title = ""; target = "1"
        }, icon = Icons.Filled.Add, enabled = title.isNotBlank())
    }
    toDelete?.let { g ->
        W2ConfirmDialog("Supprimer l'objectif ?", "« ${g.goal.title} » et son historique seront supprimés.", "Supprimer",
            onConfirm = { scope.launch { repo.deleteGoal(g.goal.id) } }, onDismiss = { toDelete = null })
    }
}

@Composable
private fun StatsCard(stats: FocusStatsSummary?, settings: PomodoroSettings) {
    val t = Glass.tokens
    GlassCard(Modifier.fillMaxWidth()) {
        if (stats == null) { Text("Chargement…", color = t.onGlassSecondary); return@GlassCard }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatTile("Aujourd'hui", "${stats.todayMinutes} min")
            StatTile("Sessions", "${stats.todaySessions}")
            StatTile("Série", "${stats.streakDays} j")
        }
        Spacer(Modifier.height(6.dp))
        Text("Total : ${stats.totalSessions} sessions, ${stats.totalMinutes / 60} h ${stats.totalMinutes % 60} min",
            color = t.onGlassSecondary, style = MaterialTheme.typography.bodySmall)
        if (settings.dailyFocusGoalMin > 0) Text("Objectif quotidien : ${settings.dailyFocusGoalMin} min", color = t.onGlassSecondary, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(14.dp))
        if (stats.totalSessions == 0) {
            Text("Aucune session enregistrée. Lancez un Pomodoro pour voir vos statistiques.", color = t.onGlassSecondary)
        } else {
            WeekChart(stats.last7Days, settings.dailyFocusGoalMin)
        }
    }
}

@Composable
private fun StatTile(label: String, value: String) {
    val t = Glass.tokens
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(value, color = t.onGlass, style = MaterialTheme.typography.headlineMedium)
        Text(label, color = t.onGlassSecondary, style = MaterialTheme.typography.labelMedium)
    }
}

/** Graphique des 7 derniers jours (minutes de concentration). */
@Composable
private fun WeekChart(days: List<DayFocus>, goal: Int) {
    val t = Glass.tokens
    val max = maxOf(days.maxOf { it.minutes }, goal, 1)
    val desc = days.joinToString { "${it.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.FRENCH)} ${it.minutes} minutes" }
    Column(Modifier.semantics { contentDescription = "Minutes de concentration sur 7 jours : $desc" }) {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val gap = 10.dp.toPx()
            val barW = (size.width - gap * (days.size - 1)) / days.size
            days.forEachIndexed { i, d ->
                val h = size.height * d.minutes / max
                val x = i * (barW + gap)
                drawRoundRect(t.glassFillStrong, Offset(x, 0f), Size(barW, size.height), CornerRadius(8.dp.toPx()))
                if (h > 0) drawRoundRect(if (i == days.lastIndex) t.accent else t.accent.copy(alpha = 0.6f), Offset(x, size.height - h), Size(barW, h), CornerRadius(8.dp.toPx()))
            }
            if (goal > 0) {
                val y = size.height - size.height * goal / max
                drawLine(t.warning, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            days.forEach { d ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.FRENCH).take(3), color = t.onGlassSecondary,
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
