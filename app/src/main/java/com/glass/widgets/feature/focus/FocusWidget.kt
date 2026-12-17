package com.glass.widgets.feature.focus

import android.content.Context
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.unit.ColorProvider
import com.glass.widgets.R
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.focus.common.W2LiveWidget
import com.glass.widgets.feature.focus.common.W2RoundButton

/** Contenu affiché par une instance : minuteur, tâches, ou les deux (format large). */
enum class FocusView(val label: String) { BOTH("Minuteur + tâches"), TIMER("Minuteur"), TASKS("Tâches") }

data class FocusWidgetData(
    val state: TimerState,
    val settings: PomodoroSettings,
    val tasks: List<TaskEntity>,
    val todayMinutes: Int,
    val view: FocusView,
)

class FocusWidget : W2LiveWidget<FocusWidgetData>(WidgetType.FOCUS) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): FocusWidgetData {
        val repo = FocusRepository.get(context)
        val view = runCatching { FocusView.valueOf(config.setting(KEY_VIEW, FocusView.BOTH.name)) }.getOrDefault(FocusView.BOTH)
        return runCatching {
            FocusWidgetData(repo.state(), repo.settings(), repo.openTasks(6), repo.stats().todayMinutes, view)
        }.getOrElse { FocusWidgetData(TimerState(), PomodoroSettings(), emptyList(), 0, view) }
    }

    @Composable
    override fun Content(data: FocusWidgetData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val size = sizeClassFor(LocalSize.current, type.sizes)
        if (size == WidgetSizeClass.S4x2 && data.view == FocusView.BOTH) {
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.defaultWeight().fillMaxHeight()) { TimerPanel(data, palette, large = false) }
                Spacer(GlanceModifier.width(10.dp))
                Box(GlanceModifier.defaultWeight().fillMaxHeight()) { TasksPanel(data, palette, max = 4) }
            }
        } else if (data.view == FocusView.TASKS) {
            TasksPanel(data, palette, max = if (size == WidgetSizeClass.S4x2) 4 else 3)
        } else {
            TimerPanel(data, palette, large = size == WidgetSizeClass.S4x2)
        }
    }

    @Composable
    private fun TimerPanel(data: FocusWidgetData, palette: GlassPalette, large: Boolean) {
        val s = data.state
        val now = System.currentTimeMillis()
        val pomodoro = s.mode == TimerMode.POMODORO
        val header = if (pomodoro) s.phase.label else "Chronomètre"
        val status = when {
            s.running -> "en cours"
            s.isIdle -> "prêt"
            else -> "en pause"
        }
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Text("$header · $status", style = palette.caption(12f), maxLines = 1)
            Spacer(GlanceModifier.height(2.dp))
            ChronoText(s, now, palette, if (large) 44f else 34f)
            if (pomodoro) {
                val cycles = data.settings.cyclesBeforeLong
                val inCycle = s.completedInCycle % cycles
                Text("Cycle ${inCycle + if (s.phase == Phase.FOCUS) 1 else 0}/$cycles · ${data.todayMinutes} min aujourd'hui",
                    style = palette.caption(11f), maxLines = 1)
            } else {
                Text("${data.todayMinutes} min aujourd'hui", style = palette.caption(11f), maxLines = 1)
            }
            Spacer(GlanceModifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                W2RoundButton(
                    if (s.running) R.drawable.w2_ic_pause else R.drawable.w2_ic_play,
                    if (s.running) "Mettre en pause" else if (s.isIdle) "Démarrer" else "Reprendre",
                    actionRunCallback<FocusAction>(actionParametersOf(FocusAction.OP to FocusAction.TOGGLE)),
                    palette, size = 44.dp, filled = true,
                )
                Spacer(GlanceModifier.width(8.dp))
                if (pomodoro) {
                    W2RoundButton(R.drawable.w2_ic_reset, "Réinitialiser",
                        actionRunCallback<FocusAction>(actionParametersOf(FocusAction.OP to FocusAction.RESET)), palette, size = 40.dp)
                    Spacer(GlanceModifier.width(8.dp))
                    W2RoundButton(R.drawable.w2_ic_skip, "Passer à la phase suivante",
                        actionRunCallback<FocusAction>(actionParametersOf(FocusAction.OP to FocusAction.SKIP)), palette, size = 40.dp)
                } else {
                    W2RoundButton(R.drawable.w2_ic_stop, "Terminer et enregistrer",
                        actionRunCallback<FocusAction>(actionParametersOf(FocusAction.OP to FocusAction.FINISH)), palette, size = 40.dp)
                }
            }
            val goal = data.settings.dailyFocusGoalMin
            if (large && goal > 0) {
                Spacer(GlanceModifier.height(6.dp))
                LinearProgressIndicator(
                    progress = (data.todayMinutes.toFloat() / goal).coerceIn(0f, 1f),
                    modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                    color = ColorProvider(palette.accent), backgroundColor = ColorProvider(palette.onGlass.copy(alpha = 0.18f)),
                )
            }
        }
    }

    /** Temps affiché par un Chronometer système (décompte ou chronomètre), figé si en pause. */
    @Composable
    private fun ChronoText(s: TimerState, now: Long, palette: GlassPalette, sizeSp: Float) {
        val context = LocalContext.current
        val rv = RemoteViews(context.packageName, R.layout.w2_focus_chrono)
        val rt = SystemClock.elapsedRealtime()
        if (s.mode == TimerMode.POMODORO) {
            rv.setChronometerCountDown(R.id.w2_chrono, true)
            rv.setChronometer(R.id.w2_chrono, rt + s.remaining(now) + 999, null, s.running)
        } else {
            rv.setChronometerCountDown(R.id.w2_chrono, false)
            rv.setChronometer(R.id.w2_chrono, rt - s.elapsed(now), null, s.running)
        }
        rv.setTextColor(R.id.w2_chrono, palette.onGlass.toArgb())
        rv.setTextViewTextSize(R.id.w2_chrono, TypedValue.COMPLEX_UNIT_SP, sizeSp * palette.style.textScale)
        val label = if (s.mode == TimerMode.POMODORO) "Temps restant ${s.remaining(now) / 60_000} minutes" else "Temps écoulé ${s.elapsed(now) / 60_000} minutes"
        AndroidRemoteViews(rv, GlanceModifier.semantics { contentDescription = label })
    }

    @Composable
    private fun TasksPanel(data: FocusWidgetData, palette: GlassPalette, max: Int) {
        Column(GlanceModifier.fillMaxSize()) {
            Text("Tâches", style = palette.title(14f), maxLines = 1)
            Spacer(GlanceModifier.height(4.dp))
            if (data.tasks.isEmpty()) {
                Text("Aucune tâche. Touchez pour en ajouter.", style = palette.caption(12f), maxLines = 3)
            } else {
                data.tasks.take(max).forEach { task -> TaskRow(task, palette) }
                if (data.tasks.size > max) Text("+ ${data.tasks.size - max} autre(s)", style = palette.caption(11f))
            }
        }
    }

    @Composable
    private fun TaskRow(task: TaskEntity, palette: GlassPalette) {
        val prioColor = when (task.priority) { 2 -> Color(0xFFFF6B6B); 1 -> Color(0xFFFFC857); else -> palette.secondary }
        Row(
            GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)
                .clickable(actionRunCallback<FocusAction>(actionParametersOf(FocusAction.OP to FocusAction.TASK, FocusAction.TASK_ID to task.id)))
                .semantics { contentDescription = "Marquer « ${task.title} » comme terminée" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(GlanceModifier.width(18.dp).height(18.dp).cornerRadius(9.dp).background(ColorProvider(palette.onGlass.copy(alpha = 0.18f))),
                contentAlignment = Alignment.Center) {
                Box(GlanceModifier.width(8.dp).height(8.dp).cornerRadius(4.dp).background(ColorProvider(prioColor))) {}
            }
            Spacer(GlanceModifier.width(8.dp))
            Text(task.title, style = palette.body(12.5f), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            task.dueMillis?.let { Text(com.glass.widgets.core.util.TimeFormat.shortDay(it), style = palette.caption(11f), maxLines = 1) }
        }
    }

    companion object {
        const val KEY_VIEW = "focus.view"
    }
}

/** Actions du widget Focus : démarrer/pause/reprendre, réinitialiser, phase suivante, terminer, cocher une tâche. */
class FocusAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val repo = FocusRepository.get(context)
        when (parameters[OP]) {
            TOGGLE -> repo.toggle()
            RESET -> repo.reset()
            SKIP -> repo.skip()
            FINISH -> repo.finishStopwatch()
            TASK -> parameters[TASK_ID]?.let { repo.setTaskDone(it, true) }
        }
    }

    companion object {
        val OP = ActionParameters.Key<String>("w2.focus.op")
        val TASK_ID = ActionParameters.Key<Long>("w2.focus.task")
        const val TOGGLE = "toggle"
        const val RESET = "reset"
        const val SKIP = "skip"
        const val FINISH = "finish"
        const val TASK = "task"
    }
}

class FocusWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = FocusWidget()
}
