package com.glass.widgets.feature.parcel

import android.content.Context
import androidx.compose.runtime.Composable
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
import com.glass.widgets.feature.campus.W4EmptyWidget
import com.glass.widgets.feature.campus.W4RoundButton

data class ParcelWidgetData(val parcels: List<ParcelEntity>, val now: Long)

class ParcelTrackerWidget : GlassAppWidget<ParcelWidgetData>(WidgetType.PARCEL_TRACKER) {
    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): ParcelWidgetData = runCatching {
        val all = ParcelRepository.get(context).dao.all().filter { !it.archived }
        // actifs d'abord, puis les livrés récents (7 jours)
        val now = System.currentTimeMillis()
        val shown = all.filter { it.active } + all.filter { !it.active && (it.statusMillis ?: 0) > now - 7 * 86_400_000L }
        ParcelWidgetData(shown, now)
    }.getOrElse { ParcelWidgetData(emptyList(), System.currentTimeMillis()) }

    @Composable
    override fun Content(data: ParcelWidgetData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val sc = sizeClassFor(LocalSize.current, type.sizes)
        if (data.parcels.isEmpty()) {
            W4EmptyWidget(palette, "📦", "Parcel Tracker", "Aucun colis suivi. Touchez pour ajouter un numéro de suivi.", sc == WidgetSizeClass.S4x1)
            return
        }
        if (sc == WidgetSizeClass.S4x1) {
            val p = data.parcels.first()
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Text(p.parcelStatus.emoji, style = palette.title(20f))
                Spacer(GlanceModifier.width(8.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(p.label, style = palette.title(14f), maxLines = 1)
                    Text(line(p), style = palette.caption(11.5f), maxLines = 1)
                }
                if (data.parcels.size > 1) Text("+${data.parcels.size - 1}", style = palette.text(12f, FontWeight.Bold, palette.accent))
            }
            return
        }
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("📦 Colis (${data.parcels.count { it.active }} en cours)", style = palette.title(14f), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                if (data.parcels.any { it.active && it.carrierEnum.laPosteApi }) {
                    W4RoundButton(palette, "↻", "Actualiser les colis", actionRunCallback<ParcelRefreshAction>(), 36)
                }
            }
            Spacer(GlanceModifier.height(4.dp))
            data.parcels.take(if (sc == WidgetSizeClass.S2x2) 2 else 3).forEach { p ->
                Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    Text("${p.parcelStatus.emoji} ${p.label}", style = palette.text(13f, FontWeight.Medium), maxLines = 1)
                    Text(line(p), style = palette.caption(11.5f), maxLines = 1)
                }
            }
        }
    }

    private fun line(p: ParcelEntity): String = buildString {
        append(p.statusLabel ?: p.parcelStatus.label)
        p.estimatedDelivery?.takeIf { p.active }?.let { append(" · prévu ${TimeFormat.shortDay(it)}") }
        if (p.statusLabel == null) append(" · ${p.carrierEnum.label}")
    }
}

class ParcelRefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val repo = ParcelRepository.get(context)
        repo.dao.all().filter { it.active && it.carrierEnum.laPosteApi }.forEach { repo.refresh(it.id) }
        WidgetUpdater.updateType(context, WidgetType.PARCEL_TRACKER)
    }
}

class ParcelTrackerWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = ParcelTrackerWidget()
}
