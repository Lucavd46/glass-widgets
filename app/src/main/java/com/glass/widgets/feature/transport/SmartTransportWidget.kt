package com.glass.widgets.feature.transport

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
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
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.campus.W4Badge
import com.glass.widgets.feature.campus.W4EmptyWidget
import com.glass.widgets.feature.campus.W4RoundButton

data class TransportWidgetData(
    val imported: Boolean,
    val hasFavorites: Boolean,
    val result: DeparturesResult?,
    val now: Long,
)

object TransportText {
    fun lineColor(hex: String?, fallback: Color): Color =
        hex?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) } ?: fallback

    /** « 12:34 » + « ⏱ +2 min » (temps réel) ou « théorique ». */
    fun kind(d: Departure): String = if (d.realtime) {
        val delayMin = (d.delaySeconds ?: 0) / 60
        "⏱ temps réel" + if (delayMin != 0) " (${if (delayMin > 0) "+" else ""}$delayMin min)" else ""
    } else "théorique"
}

class SmartTransportWidget : GlassAppWidget<TransportWidgetData>(WidgetType.SMART_TRANSPORT) {
    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): TransportWidgetData = runCatching {
        val repo = TransportRepository.get(context)
        val st = repo.status()
        val favs = repo.dao.favorites()
        TransportWidgetData(st.importedAt != null, favs.isNotEmpty(), if (favs.isEmpty()) null else repo.departures(4), System.currentTimeMillis())
    }.getOrElse { TransportWidgetData(false, false, null, System.currentTimeMillis()) }

    @Composable
    override fun Content(data: TransportWidgetData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val sc = sizeClassFor(LocalSize.current, type.sizes)
        val compact = sc == WidgetSizeClass.S4x1
        when {
            !data.imported -> { W4EmptyWidget(palette, "🚋", "Smart Transport", "Aucun horaire importé. Touchez pour importer le GTFS Stan.", compact); return }
            !data.hasFavorites -> { W4EmptyWidget(palette, "🚋", "Smart Transport", "Touchez pour choisir vos arrêts favoris.", compact); return }
        }
        val deps = data.result?.departures.orEmpty()
        if (deps.isEmpty()) {
            W4EmptyWidget(palette, "🚋", "Aucun passage", "Pas de passage prévu dans les 12 prochaines heures.", compact); return
        }
        if (compact) {
            val d = deps.first()
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                W4Badge(palette, d.line, TransportText.lineColor(d.color, palette.accent), TransportText.lineColor(d.textColor, Color.White))
                Spacer(GlanceModifier.width(8.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text("→ ${d.headsign}", style = palette.text(13f, FontWeight.Medium), maxLines = 1)
                    Text("${d.stopName} · ${TransportText.kind(d)}", style = palette.caption(11f), maxLines = 1)
                }
                Text(TimeFormat.hm(d.millis), style = palette.title(18f))
            }
            return
        }
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                    Text("🚋 Prochains passages", style = palette.title(13.5f), maxLines = 1)
                    Text(if (data.result?.realtimeUsed == true) "Temps réel + théorique · ${TimeFormat.hm(data.now)}" else "Horaires théoriques · ${TimeFormat.hm(data.now)}",
                        style = palette.caption(11f), maxLines = 1)
                }
                W4RoundButton(palette, "↻", "Actualiser les passages", actionRunCallback<TransportRefreshAction>(), 36)
            }
            Spacer(GlanceModifier.height(4.dp))
            deps.take(if (sc == WidgetSizeClass.S2x2) 3 else 4).forEach { d ->
                Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    W4Badge(palette, d.line, TransportText.lineColor(d.color, palette.accent), TransportText.lineColor(d.textColor, Color.White))
                    Spacer(GlanceModifier.width(6.dp))
                    Text(if (sc == WidgetSizeClass.S2x2) d.headsign else "${d.headsign} · ${d.stopName}", style = palette.body(12f), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                    Text(TimeFormat.hm(d.millis) + if (d.realtime) " ⏱" else "", style = palette.text(13f, FontWeight.Bold, if (d.realtime) palette.accent else palette.onGlass))
                }
            }
        }
    }
}

class TransportRefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WidgetUpdater.updateType(context, WidgetType.SMART_TRANSPORT)
    }
}

class SmartTransportWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = SmartTransportWidget()
    override fun onEnabled(context: Context) { super.onEnabled(context); W4WidgetRefreshWorker.schedule(context) }
}
