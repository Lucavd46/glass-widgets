package com.glass.widgets.feature.sneakers

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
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
import com.glass.widgets.feature.dripr.DriprWidgets
import com.glass.widgets.feature.dripr.W3Glance
import com.glass.widgets.feature.dripr.WeatherInput

sealed interface SneakerWidgetData {
    data class Ready(val pick: SneakerPick, val weather: WeatherInput, val thumb: Bitmap?, val wornToday: Boolean, val warning: String?) : SneakerWidgetData
    data class Empty(val message: String) : SneakerWidgetData
}

class SneakerRotationWidget : GlassAppWidget<SneakerWidgetData>(WidgetType.SNEAKER_ROTATION) {

    companion object { val P_PAIR = ActionParameters.Key<Long>("sneaker_pair") }

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): SneakerWidgetData = runCatching {
        val t = SneakerRepository.get(context).today()
        when (val r = t.result) {
            is RotationResult.Empty -> SneakerWidgetData.Empty(r.message)
            is RotationResult.Pick -> {
                val p = r.best.pair
                val wornToday = p.lastWornAt?.let { TimeFormat.dayDate(it) == TimeFormat.dayDate(System.currentTimeMillis()) } == true
                SneakerWidgetData.Ready(r.best, t.weather, W3Glance.roundedThumb(context, p.photoPath, 220), wornToday, r.warnings.firstOrNull())
            }
        }
    }.getOrElse { SneakerWidgetData.Empty("Suggestion indisponible pour le moment.") }

    @Composable
    override fun Content(data: SneakerWidgetData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val context = LocalContext.current
        when (data) {
            is SneakerWidgetData.Empty -> W3Glance.Empty("Sneaker Rotation", data.message, palette, "Ma collection",
                actionStartActivity(WidgetIntents.openFeature(context, type, config.appWidgetId)))
            is SneakerWidgetData.Ready -> {
                val p = data.pick.pair
                val wear = actionRunCallback<WearSneakersAction>(actionParametersOf(P_PAIR to p.id))
                val big = sizeClassFor(LocalSize.current, type.sizes) == WidgetSizeClass.S4x2
                val button = if (data.wornToday) "✓ Portées aujourd'hui" else "Je les porte"
                if (big) Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    W3Glance.Thumb(data.thumb, p.primaryColor, "👟", "Paire du jour : ${p.name}", 96.dp)
                    Spacer(GlanceModifier.width(12.dp))
                    Column(GlanceModifier.defaultWeight()) {
                        Text("Paire du jour · ${data.weather.label}", style = palette.caption(11f), maxLines = 1)
                        Text(p.name, style = palette.title(16f), maxLines = 2)
                        data.pick.reasons.take(2).forEach { Text(it, style = palette.caption(11f), maxLines = 1) }
                        data.warning?.let { Text("⚠️ $it", style = palette.caption(11f), maxLines = 1) }
                        Spacer(GlanceModifier.height(6.dp))
                        W3Glance.Pill(button, wear, palette, strong = !data.wornToday, description = "Je porte ${p.name}")
                    }
                } else Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Paire du jour", style = palette.caption(11f), maxLines = 1)
                    Spacer(GlanceModifier.height(4.dp))
                    W3Glance.Thumb(data.thumb, p.primaryColor, "👟", "Paire du jour : ${p.name}", 56.dp)
                    Spacer(GlanceModifier.height(4.dp))
                    Text(p.name, style = palette.title(13f), maxLines = 1)
                    Spacer(GlanceModifier.defaultWeight())
                    W3Glance.Pill(button, wear, palette, GlanceModifier.fillMaxWidth(), strong = !data.wornToday, description = "Je porte ${p.name}")
                }
            }
        }
    }
}

class SneakerRotationWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = SneakerRotationWidget()
}

/** « Je les porte » depuis le widget. */
class WearSneakersAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[SneakerRotationWidget.P_PAIR] ?: return
        val repo = SneakerRepository.get(context)
        // Évite le double comptage si on appuie deux fois le même jour.
        val pair = com.glass.widgets.feature.dripr.DriprRepository.get(context).garment(id) ?: return
        val today = TimeFormat.dayDate(System.currentTimeMillis())
        if (pair.lastWornAt?.let { TimeFormat.dayDate(it) } != today) repo.wear(id)
        DriprWidgets.refreshAll(context)
    }
}
