package com.glass.widgets.feature.dayprogress

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.LiveWidgetPreview
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.ProgressShape
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.ProgressRing
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.CalendarReader
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.focus.DailyGoalsEditor
import com.glass.widgets.feature.focus.FocusRepository
import com.glass.widgets.feature.focus.FocusWidget
import com.glass.widgets.feature.focus.common.W2InstancePicker
import com.glass.widgets.feature.focus.common.W2Label
import com.glass.widgets.feature.focus.common.W2Refresh
import com.glass.widgets.feature.focus.common.W2Screen
import com.glass.widgets.feature.focus.common.W2TextField
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

object DayProgressFeature {
    val screen = FeatureScreen { appWidgetId, onBack -> DayProgressScreen(appWidgetId, onBack) }
}

@Composable
fun DayProgressScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val configs = remember { AppContainer.get(context).widgetConfigs }
    val focus = remember { FocusRepository.get(context) }
    val goals by remember { focus.observeGoalsToday() }.collectAsState(emptyList())
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = ZonedDateTime.now() } }
    var selected by remember { mutableStateOf(appWidgetId) }
    var config by remember { mutableStateOf<WidgetInstanceConfig?>(null) }
    LaunchedEffect(selected) { config = selected?.let { configs.getOrCreate(it, WidgetType.DAY_PROGRESS) } }
    var calendarAllowed by remember { mutableStateOf(CalendarReader.hasPermission(context)) }
    val calLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { calendarAllowed = CalendarReader.hasPermission(context) }
    var nextEvent by remember { mutableStateOf<CountdownInfo?>(null) }
    LaunchedEffect(calendarAllowed) {
        if (calendarAllowed) nextEvent = kotlinx.coroutines.withContext(Dispatchers.IO) { DayProgressWidget.nextCalendarEvent(context, System.currentTimeMillis()) }
    }

    fun save(s: DayProgressSettings) {
        val id = selected ?: return
        config = config?.copy(settings = config!!.settings + s.toMap())
        scope.launch { configs.updateSettings(id, WidgetType.DAY_PROGRESS, s.toMap()) }
    }

    W2Screen("Day Progress", onBack) {
        item { SectionHeader("Maintenant") }
        item {
            GlassCard(Modifier.fillMaxWidth(), strong = true) {
                Text(TimeFormat.dayDate(now.toInstant().toEpochMilli()), color = Glass.tokens.onGlass, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    PeriodKind.entries.forEach { k ->
                        val p = ProgressCalc.progress(k, now)
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.semantics(mergeDescendants = true) { stateDescription = "${k.label} ${p.percent} %, reste ${ProgressCalc.remainingText(p.remainingMs)}" }) {
                            Box(contentAlignment = Alignment.Center) {
                                ProgressRing(p.fraction, Modifier.size(64.dp), color = ringColor(k))
                                Text("${p.percent}%", color = Glass.tokens.onGlass, style = MaterialTheme.typography.labelMedium)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(k.label, color = Glass.tokens.onGlassSecondary, style = MaterialTheme.typography.labelSmall)
                            Text(ProgressCalc.remainingText(p.remainingMs), color = Glass.tokens.onGlassSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        item { SectionHeader("Objectifs du jour") }
        item { DailyGoalsEditor(goals, focus) }

        item { SectionHeader("Widget") }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W2InstancePicker(WidgetType.DAY_PROGRESS, appWidgetId) { selected = it }
                val cfg = config
                if (selected == null || cfg == null) {
                    Text("Aucun widget Day Progress posé. Ajoutez-le depuis l'écran d'accueil pour régler son affichage.",
                        color = Glass.tokens.onGlassSecondary)
                    return@GlassCard
                }
                val s = DayProgressSettings.from(cfg.settings)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(WidgetSizeClass.S1x1, WidgetSizeClass.S2x2, WidgetSizeClass.S4x1).forEach { sc ->
                        LiveWidgetPreview(WidgetType.DAY_PROGRESS, cfg.style, sc, settings = cfg.settings, refreshKey = goals to now)
                    }
                }
                Spacer(Modifier.height(12.dp))
                W2Label("Périodes affichées")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PeriodKind.entries.forEach { k ->
                        val on = k in s.periods
                        GlassChip(k.label, on, onClick = {
                            val next = if (on) s.periods - k else s.periods + k
                            if (next.isNotEmpty()) save(s.copy(periods = next.sortedBy { it.ordinal }))
                        })
                    }
                }
                Spacer(Modifier.height(12.dp))
                W2Label("Affichage")
                GlassSegmented(listOf(ProgressShape.CIRCULAR, ProgressShape.HORIZONTAL), cfg.style.progressShape,
                    { if (it == ProgressShape.CIRCULAR) "Anneaux" else "Barres" }, { shape ->
                        val id = selected ?: return@GlassSegmented
                        val newStyle = cfg.style.copy(progressShape = shape)
                        config = cfg.copy(style = newStyle)
                        scope.launch { configs.updateStyle(id, WidgetType.DAY_PROGRESS, newStyle) }
                    })
                Spacer(Modifier.height(12.dp))
                W2Label("Compte à rebours")
                GlassSegmented(CountdownSource.entries.toList(), s.countdown, { it.label }, { save(s.copy(countdown = it)) })
                Spacer(Modifier.height(8.dp))
                when (s.countdown) {
                    CountdownSource.NONE -> {}
                    CountdownSource.CALENDAR -> if (!calendarAllowed) {
                        Text("L'accès à l'agenda est nécessaire pour afficher le prochain événement.", color = Glass.tokens.warning)
                        Spacer(Modifier.height(6.dp))
                        GlassButton("Autoriser l'agenda", { calLauncher.launch(Manifest.permission.READ_CALENDAR) })
                    } else {
                        Text(nextEvent?.let { "Prochain : ${it.label}, ${TimeFormat.shortDay(it.targetMillis)} à ${TimeFormat.hm(it.targetMillis)}" }
                            ?: "Aucun événement dans les 60 prochains jours.", color = Glass.tokens.onGlassSecondary)
                    }
                    CountdownSource.CUSTOM -> CustomTargetEditor(s) { save(it) }
                }
                Spacer(Modifier.height(12.dp))
                GlassSegmented(listOf(true, false), s.showGoals, { if (it) "Objectifs affichés" else "Objectifs masqués" }, { save(s.copy(showGoals = it)) })
            }
        }
    }
}

private fun ringColor(k: PeriodKind): Color = when (k) {
    PeriodKind.DAY -> Color(0xFF8B5CFF); PeriodKind.WEEK -> Color(0xFF5AA9FF); PeriodKind.MONTH -> Color(0xFFB15CFF); PeriodKind.YEAR -> Color(0xFFFF9F5A)
}

@Composable
private fun CustomTargetEditor(s: DayProgressSettings, onChange: (DayProgressSettings) -> Unit) {
    val context = LocalContext.current
    var label by remember(s.targetLabel) { mutableStateOf(s.targetLabel) }
    val zone = ZoneId.systemDefault()
    val current = s.targetMillis?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone) } ?: LocalDateTime.now(zone).plusDays(1).withHour(9).withMinute(0)
    W2TextField(label, { label = it; onChange(s.copy(targetLabel = it.take(40))) }, "Nom de l'événement")
    Spacer(Modifier.height(8.dp))
    Text(s.targetMillis?.let { "${TimeFormat.dayDate(it)} à ${TimeFormat.hm(it)}" } ?: "Aucune date choisie", color = Glass.tokens.onGlass)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassButton("Choisir la date", {
            DatePickerDialog(context, { _, y, m, d ->
                val dt = current.withYear(y).withMonth(m + 1).withDayOfMonth(d)
                onChange(s.copy(targetMillis = dt.atZone(zone).toInstant().toEpochMilli()))
            }, current.year, current.monthValue - 1, current.dayOfMonth).show()
        }, primary = false)
        GlassButton("Heure", {
            TimePickerDialog(context, { _, h, min ->
                onChange(s.copy(targetMillis = current.withHour(h).withMinute(min).atZone(zone).toInstant().toEpochMilli()))
            }, current.hour, current.minute, true).show()
        }, primary = false)
    }
}

/** Changement d'heure / de fuseau : les pourcentages et les chronomètres sont recalculés immédiatement. */
class W2TimeChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                W2Refresh.refresh(context, DayProgressWidget())
                W2Refresh.refresh(context, FocusWidget())
            } finally { pending.finish() }
        }
    }
}
