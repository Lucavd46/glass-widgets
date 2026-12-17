package com.glass.widgets.feature.dayprogress

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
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
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.ProgressShape
import com.glass.widgets.core.util.CalendarReader
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.focus.FocusRepository
import com.glass.widgets.feature.focus.GoalStatus
import com.glass.widgets.feature.focus.common.W2LiveWidget
import com.glass.widgets.feature.focus.common.W2Refresh
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class CountdownInfo(val label: String, val targetMillis: Long)

data class DayProgressData(
    val nowMillis: Long,
    val periods: List<PeriodProgress>,
    val countdown: CountdownInfo?,
    /** Message explicite si le compte à rebours ne peut être affiché (permission, rien à venir…). */
    val countdownIssue: String?,
    val goals: List<GoalStatus>,
    val settings: DayProgressSettings,
)

class DayProgressWidget : W2LiveWidget<DayProgressData>(WidgetType.DAY_PROGRESS) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): DayProgressData {
        val settings = DayProgressSettings.from(config.settings)
        val now = ZonedDateTime.now()
        val nowMs = now.toInstant().toEpochMilli()
        var issue: String? = null
        val countdown: CountdownInfo? = when (settings.countdown) {
            CountdownSource.NONE -> null
            CountdownSource.CUSTOM -> {
                val t = settings.targetMillis
                when {
                    t == null -> { issue = "Choisir une date"; null }
                    t <= nowMs -> { issue = "${settings.targetLabel.ifBlank { "Événement" }} : c'est passé"; null }
                    else -> CountdownInfo(settings.targetLabel.ifBlank { "Événement" }, t)
                }
            }
            CountdownSource.CALENDAR -> {
                if (!CalendarReader.hasPermission(context)) { issue = "Agenda non autorisé"; null }
                else nextCalendarEvent(context, nowMs).also { if (it == null) issue = "Aucun événement à venir" }
            }
        }
        val goals = if (settings.showGoals) runCatching { FocusRepository.get(context).goalsToday() }.getOrDefault(emptyList()) else emptyList()
        return DayProgressData(nowMs, ProgressCalc.all(settings.periods, now), countdown, issue, goals, settings)
    }

    @Composable
    override fun Content(data: DayProgressData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val size = sizeClassFor(LocalSize.current, type.sizes)
        val circular = config.style.progressShape == ProgressShape.CIRCULAR
        when (size) {
            WidgetSizeClass.S1x1 -> Small(data, palette)
            WidgetSizeClass.S2x1 -> Wide(data, palette, circular)
            WidgetSizeClass.S4x1 -> Strip(data, palette, circular)
            else -> Square(data, palette, circular)
        }
    }

    private fun colorFor(kind: PeriodKind, palette: GlassPalette): Color = when (kind) {
        PeriodKind.DAY -> palette.accent
        PeriodKind.WEEK -> Color(0xFF5AA9FF)
        PeriodKind.MONTH -> Color(0xFFB15CFF)
        PeriodKind.YEAR -> Color(0xFFFF9F5A)
    }

    @Composable
    private fun RingImage(periods: List<PeriodProgress>, palette: GlassPalette, size: Dp) {
        val context = LocalContext.current
        val px = (size.value * context.resources.displayMetrics.density).roundToInt().coerceIn(48, 600)
        val fractions = periods.map { it.fraction }
        val colors = periods.map { colorFor(it.kind, palette).toArgb() }
        val bmp = remember(px, fractions, colors) { RingRenderer.rings(px, fractions, colors, palette.onGlass.copy(alpha = 0.16f).toArgb()) }
        Image(ImageProvider(bmp), contentDescription = periods.joinToString { "${it.kind.label} ${it.percent} %" }, modifier = GlanceModifier.size(size))
    }

    @Composable
    private fun Bar(p: PeriodProgress, palette: GlassPalette) {
        Column(GlanceModifier.fillMaxWidth().semantics { contentDescription = "${p.kind.label} : ${p.percent} %, reste ${ProgressCalc.remainingText(p.remainingMs)}" }) {
            Row(GlanceModifier.fillMaxWidth()) {
                Text(p.kind.label, style = palette.caption(11f), modifier = GlanceModifier.defaultWeight(), maxLines = 1)
                Text("${p.percent} %", style = palette.text(11f, FontWeight.Bold), maxLines = 1)
            }
            Spacer(GlanceModifier.height(2.dp))
            LinearProgressIndicator(
                progress = p.fraction, modifier = GlanceModifier.fillMaxWidth().height(6.dp).cornerRadius(3.dp),
                color = ColorProvider(colorFor(p.kind, palette)), backgroundColor = ColorProvider(palette.onGlass.copy(alpha = 0.16f)),
            )
        }
    }

    @Composable
    private fun Small(data: DayProgressData, palette: GlassPalette) {
        val p = data.periods.first()
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            RingImage(listOf(p), palette, 56.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${p.percent}%", style = palette.text(13f, FontWeight.Bold, align = TextAlign.Center))
                Text(p.kind.short, style = palette.text(11f, color = palette.secondary, align = TextAlign.Center))
            }
        }
    }

    @Composable
    private fun Wide(data: DayProgressData, palette: GlassPalette, circular: Boolean) {
        val main = data.periods.first()
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (circular) {
                Box(contentAlignment = Alignment.Center) {
                    RingImage(data.periods.take(2), palette, 52.dp)
                    Text("${main.percent}%", style = palette.text(12f, FontWeight.Bold, align = TextAlign.Center))
                }
                Spacer(GlanceModifier.width(8.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(main.kind.label, style = palette.title(13f), maxLines = 1)
                    Text(countdownOrRemaining(data, main), style = palette.caption(11f), maxLines = 2)
                }
            } else {
                Column(GlanceModifier.fillMaxWidth()) { data.periods.take(2).forEach { Bar(it, palette); Spacer(GlanceModifier.height(4.dp)) } }
            }
        }
    }

    private fun countdownOrRemaining(data: DayProgressData, main: PeriodProgress): String =
        data.countdown?.let { "${it.label} ${TimeFormat.relative(it.targetMillis, data.nowMillis)}" }
            ?: "Reste ${ProgressCalc.remainingText(main.remainingMs)}"

    @Composable
    private fun CountdownLine(data: DayProgressData, palette: GlassPalette) {
        val c = data.countdown
        when {
            c != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⏳ ", style = palette.body(12f))
                Text("${c.label} · ${TimeFormat.relative(c.targetMillis, data.nowMillis)}", style = palette.body(12f), maxLines = 1)
            }
            data.countdownIssue != null -> Text("⏳ ${data.countdownIssue}", style = palette.caption(11f), maxLines = 1)
        }
    }

    @Composable
    private fun GoalChip(g: GoalStatus, palette: GlassPalette) {
        val label = if (g.isCounter) "${g.goal.title} ${g.count}/${g.goal.target}" else g.goal.title
        Row(
            GlanceModifier.fillMaxWidth().padding(vertical = 2.dp)
                .clickable(actionRunCallback<DayGoalAction>(actionParametersOf(DayGoalAction.GOAL_ID to g.goal.id)))
                .semantics { contentDescription = if (g.isCounter) "Ajouter 1 à ${g.goal.title}" else (if (g.done) "Décocher " else "Cocher ") + g.goal.title },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (g.done) "✅" else if (g.isCounter) "➕" else "⬜", style = palette.body(12f))
            Spacer(GlanceModifier.width(6.dp))
            Text(label, style = palette.body(12f), maxLines = 1)
        }
    }

    @Composable
    private fun Square(data: DayProgressData, palette: GlassPalette, circular: Boolean) {
        Column(GlanceModifier.fillMaxSize()) {
            Text(TimeFormat.dayDate(data.nowMillis), style = palette.caption(11f), maxLines = 1)
            Spacer(GlanceModifier.height(4.dp))
            if (circular) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RingImage(data.periods, palette, 64.dp)
                    Spacer(GlanceModifier.width(8.dp))
                    Column {
                        data.periods.forEach { p ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(ColorProvider(colorFor(p.kind, palette)))) {}
                                Spacer(GlanceModifier.width(4.dp))
                                Text("${p.kind.short} ${p.percent}%", style = palette.text(11f), maxLines = 1)
                            }
                        }
                    }
                }
            } else {
                data.periods.forEach { Bar(it, palette); Spacer(GlanceModifier.height(3.dp)) }
            }
            Spacer(GlanceModifier.height(4.dp))
            CountdownLine(data, palette)
            if (data.settings.showGoals) {
                if (data.goals.isEmpty()) Text("Aucun objectif du jour", style = palette.caption(11f), maxLines = 1)
                else data.goals.take(if (circular) 2 else 1).forEach { GoalChip(it, palette) }
            }
        }
    }

    @Composable
    private fun Strip(data: DayProgressData, palette: GlassPalette, circular: Boolean) {
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            data.periods.forEach { p ->
                if (circular) {
                    Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                        Box(contentAlignment = Alignment.Center) {
                            RingImage(listOf(p), palette, 46.dp)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${p.percent}%", style = palette.text(11f, FontWeight.Bold, align = TextAlign.Center))
                            }
                        }
                    }
                } else {
                    Box(GlanceModifier.defaultWeight().padding(horizontal = 3.dp)) { Bar(p, palette) }
                }
            }
            val done = data.goals.count { it.done }
            if (data.countdown != null || (data.settings.showGoals && data.goals.isNotEmpty())) {
                Column(GlanceModifier.defaultWeight().padding(start = 4.dp)) {
                    data.countdown?.let { Text("${it.label} ${TimeFormat.countdown(it.targetMillis, data.nowMillis)}", style = palette.text(11f), maxLines = 2) }
                    if (data.settings.showGoals && data.goals.isNotEmpty()) Text("✅ $done/${data.goals.size}", style = palette.text(12f, FontWeight.Bold))
                }
            }
        }
    }

    companion object {
        fun nextCalendarEvent(context: Context, nowMs: Long): CountdownInfo? =
            CalendarReader.events(context, nowMs, nowMs + 60L * 24 * 3600 * 1000)
                .firstOrNull { !it.allDay && it.startMillis > nowMs }
                ?.let { CountdownInfo(it.title, it.startMillis) }
    }
}

/** Anneaux concentriques dessinés en Bitmap (Glance n'a pas de dessin libre). Côté ≤ 600 px. */
object RingRenderer {
    fun rings(sidePx: Int, fractions: List<Float>, colors: List<Int>, trackColor: Int): Bitmap {
        val side = sidePx.coerceIn(16, 600)
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val n = fractions.size.coerceAtLeast(1)
        val stroke = side * (if (n == 1) 0.12f else 0.32f / n)
        val gap = stroke * 0.35f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
        fractions.forEachIndexed { i, f ->
            val inset = stroke / 2 + i * (stroke + gap)
            if (inset * 2 >= side) return@forEachIndexed
            val r = RectF(inset, inset, side - inset, side - inset)
            paint.color = trackColor
            c.drawArc(r, 0f, 360f, false, paint)
            paint.color = colors.getOrElse(i) { colors.lastOrNull() ?: android.graphics.Color.WHITE }
            val sweep = 360f * f.coerceIn(0f, 1f)
            if (sweep > 0.5f) c.drawArc(r, -90f, sweep, false, paint)
        }
        return bmp
    }
}

/** Coche / incrémente un objectif depuis le widget. */
class DayGoalAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        parameters[GOAL_ID]?.let { FocusRepository.get(context).tapGoal(it) }
    }

    companion object { val GOAL_ID = ActionParameters.Key<Long>("w2.day.goal") }
}

/** Rafraîchissement économe : toutes les 30 min, uniquement s'il existe au moins une instance posée. */
class DayProgressWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (WidgetUpdater.instanceIds(applicationContext, WidgetType.DAY_PROGRESS).isEmpty()) {
            DayProgressScheduler.cancel(applicationContext)
            return Result.success()
        }
        W2Refresh.refresh(applicationContext, DayProgressWidget())
        return Result.success()
    }
}

object DayProgressScheduler {
    const val WORK = "w2_day_progress_refresh"

    fun sync(context: Context) {
        if (WidgetUpdater.instanceIds(context, WidgetType.DAY_PROGRESS).isEmpty()) cancel(context)
        else WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<DayProgressWorker>(30, TimeUnit.MINUTES).build(),
        )
    }

    fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(WORK) }
}

class DayProgressWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = DayProgressWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        DayProgressScheduler.sync(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        DayProgressScheduler.sync(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        DayProgressScheduler.cancel(context)
    }
}
