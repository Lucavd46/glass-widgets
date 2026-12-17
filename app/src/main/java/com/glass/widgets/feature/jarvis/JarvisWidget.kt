package com.glass.widgets.feature.jarvis

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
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
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.campus.W4RoundButton
import com.glass.widgets.feature.transport.W4WidgetRefreshWorker
import java.time.ZoneId

/** Élément daté affiché par JARVIS (cours, rendez-vous, rappel, événement). */
data class AgendaLine(val millis: Long, val emoji: String, val text: String)

data class JarvisWidgetData(
    val now: Long,
    val greeting: String,
    val weatherLine: String?,
    val items: List<AgendaLine>,
    val suggestions: List<Suggestion>,
    val shortcuts: List<ShortcutEntity>,
)

object JarvisAgenda {
    /** Prochains éléments datés, toutes sources confondues, triés par heure (sans doublon). */
    fun nextItems(i: BriefingInput, limit: Int): List<AgendaLine> {
        val zone = i.zone
        val out = mutableListOf<AgendaLine>()
        i.agenda.forEach { out += AgendaLine(it.startMillis, "📅", "${TimeFormat.hm(it.startMillis, zone)} ${it.title}") }
        i.courses.filter { it.endMillis > i.now }.forEach {
            out += AgendaLine(it.startMillis, "🎓", "${TimeFormat.hm(it.startMillis, zone)} ${it.title}" + (it.room?.let { r -> " · $r" } ?: ""))
        }
        i.reminders.forEach { r ->
            val due = r.dueMillis ?: return@forEach
            if (!r.done && due >= i.now - 3_600_000L) out += AgendaLine(due, "🔔", "${TimeFormat.hm(due, zone)} ${r.text}")
        }
        i.upcoming.filter { it.startMillis >= i.now }.forEach {
            out += AgendaLine(it.startMillis, "🎟️", "${TimeFormat.shortDay(it.startMillis, zone)} ${it.title}")
        }
        val horizon = i.now + 36 * 3_600_000L
        return out.filter { it.millis <= horizon || it.emoji == "🎟️" }
            .distinctBy { it.text }
            .sortedBy { it.millis }
            .take(limit)
    }

    fun weatherLine(i: BriefingInput): String? = i.weather?.let { w ->
        val d = w.daily.firstOrNull()
        "${w.temperature.toInt()}° ${w.description.lowercase()}" + (d?.let { " · ${it.min.toInt()}°/${it.max.toInt()}°" } ?: "")
    } ?: i.weatherNote
}

class JarvisWidget : GlassAppWidget<JarvisWidgetData>(WidgetType.JARVIS) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): JarvisWidgetData = runCatching {
        val input = BriefingCollector.collect(context)
        JarvisWidgetData(
            now = input.now,
            greeting = BriefingFormatter.greeting(input.now, ZoneId.systemDefault()),
            weatherLine = JarvisAgenda.weatherLine(input),
            items = JarvisAgenda.nextItems(input, 5),
            suggestions = input.suggestions.take(2),
            shortcuts = JarvisDatabase.get(context).dao().shortcuts().take(4),
        )
    }.getOrElse {
        val now = System.currentTimeMillis()
        JarvisWidgetData(now, BriefingFormatter.greeting(now, ZoneId.systemDefault()), null, emptyList(), emptyList(), emptyList())
    }

    @Composable
    override fun Content(data: JarvisWidgetData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val context = LocalContext.current
        val sc = sizeClassFor(LocalSize.current, type.sizes)
        val mic = actionStartActivity(JarvisVoiceActivity.intent(context))
        val itemCount = when (sc) { WidgetSizeClass.S2x2 -> 2; WidgetSizeClass.S4x2 -> 3; else -> 5 }
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                    Text(data.greeting, style = palette.title(if (sc == WidgetSizeClass.S2x2) 14f else 16f), maxLines = 1)
                    data.weatherLine?.let { Text(it, style = palette.caption(11.5f), maxLines = 1) }
                }
                Spacer(GlanceModifier.width(6.dp))
                W4RoundButton(palette, "🎙", "Parler à JARVIS", mic, if (sc == WidgetSizeClass.S2x2) 40 else 46)
            }
            Spacer(GlanceModifier.height(6.dp))
            if (data.items.isEmpty()) {
                Text("Rien de prévu prochainement.", style = palette.body(12f), maxLines = 1)
                Text("Touchez pour configurer rappels et briefing.", style = palette.caption(11.5f), maxLines = 2)
            } else data.items.take(itemCount).forEach {
                Text("${it.emoji} ${it.text}", style = palette.body(12.5f), maxLines = 1, modifier = GlanceModifier.fillMaxWidth())
            }
            if (sc == WidgetSizeClass.S4x4) {
                if (data.suggestions.isNotEmpty()) {
                    Spacer(GlanceModifier.height(8.dp))
                    data.suggestions.forEach { Text("${it.emoji} ${it.text}", style = palette.text(12f, FontWeight.Medium, palette.accent), maxLines = 2) }
                }
                val usable = data.shortcuts.mapNotNull { s -> JarvisShortcuts.intent(context, s)?.let { s to it } }
                if (usable.isNotEmpty()) {
                    Spacer(GlanceModifier.defaultWeight())
                    Row(GlanceModifier.fillMaxWidth()) {
                        usable.forEach { (s, intent) ->
                            Box(GlanceModifier.defaultWeight().padding(end = 6.dp)) {
                                Box(
                                    GlanceModifier.fillMaxWidth().height(44.dp).cornerRadius(14.dp)
                                        .background(palette.onGlass.copy(alpha = 0.14f))
                                        .clickable(actionStartActivity(intent))
                                        .semantics { contentDescription = "Raccourci ${s.label}" },
                                    contentAlignment = Alignment.Center,
                                ) { Text("${JarvisShortcuts.emoji(s)} ${s.label}", style = palette.body(11.5f), maxLines = 1) }
                            }
                        }
                    }
                }
            } else if (sc == WidgetSizeClass.S4x2 && data.suggestions.isNotEmpty() && data.items.size < 3) {
                Spacer(GlanceModifier.height(4.dp))
                val s = data.suggestions.first()
                Text("${s.emoji} ${s.text}", style = palette.text(11.5f, FontWeight.Medium, palette.accent), maxLines = 1)
            }
        }
    }
}

class JarvisWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = JarvisWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        W4WidgetRefreshWorker.schedule(context)
    }
}
