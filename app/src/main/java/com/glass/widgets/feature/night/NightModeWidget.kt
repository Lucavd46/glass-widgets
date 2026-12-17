package com.glass.widgets.feature.night

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.dripr.W3Glance
import com.glass.widgets.feature.drops.Countdown

class NightModeWidget : GlassAppWidget<NightState?>(WidgetType.NIGHT_MODE) {
    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): NightState? =
        runCatching { NightRepository.get(context).load() }.getOrNull()

    @Composable
    override fun Content(data: NightState?, config: WidgetInstanceConfig, palette: GlassPalette) {
        val context = LocalContext.current
        val open = actionStartActivity(WidgetIntents.openFeature(context, type, config.appWidgetId))
        if (data == null || data.isEmpty) {
            W3Glance.Empty("🌙 Night Mode", "Ajoutez votre adresse et vos contacts pour préparer votre soirée.", palette, "Configurer", open)
            return
        }
        val big = sizeClassFor(LocalSize.current, type.sizes) == WidgetSizeClass.S4x4
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth().clickable(open), verticalAlignment = Alignment.CenterVertically) {
                Text("🌙 CE SOIR", style = palette.caption(11f))
                Spacer(GlanceModifier.defaultWeight())
                Text(TimeFormat.hm(data.now), style = palette.caption(11f))
            }
            val event = data.events.firstOrNull()
            if (event != null) {
                val cd = Countdown.of(event.startMillis, data.now, event.endMillis ?: (event.startMillis + 3 * 3_600_000L))
                Text(event.title, style = palette.title(14f), maxLines = 1, modifier = GlanceModifier.clickable(open))
                Text(listOfNotNull("${TimeFormat.hm(event.startMillis)} · ${cd.label}", event.location).joinToString(" · "), style = palette.text(11f, FontWeight.Bold, palette.accent), maxLines = 1)
                if (big) data.events.drop(1).take(2).forEach { e -> Text("${TimeFormat.hm(e.startMillis)} · ${e.title}", style = palette.caption(11f), maxLines = 1) }
            } else if (big) Text("Aucun événement ce soir", style = palette.caption(11f))
            Spacer(GlanceModifier.height(6.dp))
            if (data.musicApps.isNotEmpty()) {
                Row(GlanceModifier.fillMaxWidth()) {
                    data.musicApps.take(if (big) 4 else 3).forEach { m ->
                        NightRepository.launchIntent(context, m.packageName)?.let { i ->
                            W3Glance.Pill("${m.emoji} ${m.label}", actionStartActivity(i), palette, description = "Ouvrir ${m.label}")
                            Spacer(GlanceModifier.width(6.dp))
                        }
                    }
                }
                Spacer(GlanceModifier.height(6.dp))
            }
            Row(GlanceModifier.fillMaxWidth()) {
                data.routes.firstOrNull()?.let { r ->
                    W3Glance.Pill("🏠 Rentrer", actionStartActivity(NightRepository.routeIntent(r)), palette, strong = true, description = "Itinéraire de retour (${r.label})")
                    Spacer(GlanceModifier.width(6.dp))
                }
                data.contacts.take(if (big) 3 else 2).forEach { c ->
                    W3Glance.Pill("📞 ${c.name.substringBefore(' ')}", actionStartActivity(NightRepository.dialIntent(c.phone)), palette, description = "Appeler ${c.name}")
                    Spacer(GlanceModifier.width(6.dp))
                }
            }
            if (data.departures.isNotEmpty()) {
                Spacer(GlanceModifier.height(6.dp))
                data.departures.take(if (big) 3 else 1).forEach { d ->
                    Text("🚋 ${d.line} → ${d.direction} · ${TimeFormat.hm(d.departureMillis)} (${NightLogic.departureLabel(d)})", style = palette.caption(11f), maxLines = 1)
                }
            }
            if (big && data.setupHints.isNotEmpty()) {
                Spacer(GlanceModifier.defaultWeight())
                Text(data.setupHints.first(), style = palette.caption(11f), maxLines = 2, modifier = GlanceModifier.clickable(open))
            }
        }
    }
}

class NightModeWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = NightModeWidget()
}
