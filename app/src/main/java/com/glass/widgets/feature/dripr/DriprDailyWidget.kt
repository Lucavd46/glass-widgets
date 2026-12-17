package com.glass.widgets.feature.dripr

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
import androidx.glance.appwidget.GlanceAppWidgetManager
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType

sealed interface DriprWidgetData {
    data class Ready(
        val occasion: Occasion,
        val weather: WeatherInput,
        val outfit: ScoredOutfit,
        val index: Int,
        val total: Int,
        val thumbs: List<Bitmap?>,
    ) : DriprWidgetData

    data class Empty(val message: String) : DriprWidgetData
}

class DriprDailyWidget : GlassAppWidget<DriprWidgetData>(WidgetType.DRIPR_DAILY) {

    companion object {
        const val KEY_INDEX = "dripr.index"
        const val KEY_OCCASION = "dripr.occasion"
        val P_WIDGET = ActionParameters.Key<Int>("dripr_widget")
        val P_IDS = ActionParameters.Key<String>("dripr_ids")
    }

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): DriprWidgetData = runCatching {
        val repo = DriprRepository.get(context)
        val occasion = config.settings[KEY_OCCASION]?.let { runCatching { Occasion.valueOf(it) }.getOrNull() } ?: repo.settings.occasion
        val daily = repo.daily(occasion)
        when (val r = daily.result) {
            is GenerationResult.Incomplete -> DriprWidgetData.Empty(r.message)
            is GenerationResult.Success -> {
                if (r.outfits.isEmpty()) return@runCatching DriprWidgetData.Empty("Aucune tenue possible avec les pièces propres.")
                val idx = config.settingInt(KEY_INDEX, 0).mod(r.outfits.size)
                val o = r.outfits[idx]
                DriprWidgetData.Ready(occasion, daily.weather, o, idx, r.outfits.size, o.outfit.pieces.map { W3Glance.roundedThumb(context, it.photoPath, 132) })
            }
        }
    }.getOrElse { DriprWidgetData.Empty("Tenue indisponible pour le moment.") }

    @Composable
    override fun Content(data: DriprWidgetData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val context = LocalContext.current
        when (data) {
            is DriprWidgetData.Empty -> W3Glance.Empty("DRIPR Daily", data.message, palette, "Mon dressing",
                actionStartActivity(WidgetIntents.openFeature(context, type, config.appWidgetId)))
            is DriprWidgetData.Ready -> Ready(data, config, palette)
        }
    }

    @Composable
    private fun ThumbRow(d: DriprWidgetData.Ready, from: Int, count: Int, sizeDp: Int) {
        val pieces = d.outfit.outfit.pieces
        Row(verticalAlignment = Alignment.CenterVertically) {
            pieces.drop(from).take(count).forEachIndexed { i, g ->
                if (i > 0) Spacer(GlanceModifier.width(5.dp))
                W3Glance.Thumb(d.thumbs.getOrNull(from + i), g.primaryColor, g.category.emoji, "${g.category.label} : ${g.name}", sizeDp.dp)
            }
        }
    }

    @Composable
    private fun Ready(d: DriprWidgetData.Ready, config: WidgetInstanceConfig, palette: GlassPalette) {
        val size = sizeClassFor(LocalSize.current, type.sizes)
        val pieces = d.outfit.outfit.pieces
        val next = actionRunCallback<NextOutfitAction>(actionParametersOf(P_WIDGET to config.appWidgetId))
        val regen = actionRunCallback<RegenerateOutfitsAction>()
        val wear = actionRunCallback<WearOutfitAction>(actionParametersOf(P_IDS to d.outfit.outfit.ids.joinToString(",")))
        val scoreLabel = "${d.outfit.score.display}/10"
        val subtitle = "${d.occasion.emoji} ${d.occasion.label} · ${d.weather.label}"
        when (size) {
            WidgetSizeClass.S2x2 -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("DRIPR", style = palette.title(14f), modifier = GlanceModifier.defaultWeight())
                    Text(scoreLabel, style = palette.text(13f, FontWeight.Bold, palette.accent))
                }
                Text(subtitle, style = palette.caption(11f), maxLines = 1)
                Spacer(GlanceModifier.height(6.dp))
                ThumbRow(d, 0, 3, 30)
                if (pieces.size > 3) { Spacer(GlanceModifier.height(4.dp)); ThumbRow(d, 3, 2, 30) }
                Spacer(GlanceModifier.defaultWeight())
                W3Glance.Pill("Suivante ${d.index + 1}/${d.total}", next, palette, description = "Tenue suivante")
            }
            WidgetSizeClass.S4x4 -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        Text("DRIPR Daily", style = palette.title(17f))
                        Text(subtitle, style = palette.caption(12f), maxLines = 1)
                    }
                    Text(scoreLabel, style = palette.text(22f, FontWeight.Bold, palette.accent))
                }
                Spacer(GlanceModifier.height(10.dp))
                ThumbRow(d, 0, 5, 44)
                Spacer(GlanceModifier.height(8.dp))
                pieces.forEach { g -> Text("${g.category.emoji} ${g.name}", style = palette.body(12f), maxLines = 1) }
                Spacer(GlanceModifier.height(6.dp))
                d.outfit.score.reasons.take(2).forEach { Text("• $it", style = palette.caption(11f), maxLines = 1) }
                Spacer(GlanceModifier.defaultWeight())
                Row(GlanceModifier.fillMaxWidth()) {
                    W3Glance.Pill("Suivante ${d.index + 1}/${d.total}", next, palette, GlanceModifier.defaultWeight(), description = "Tenue suivante")
                    Spacer(GlanceModifier.width(6.dp))
                    W3Glance.Pill("Régénérer", regen, palette, GlanceModifier.defaultWeight(), description = "Régénérer les tenues du jour")
                    Spacer(GlanceModifier.width(6.dp))
                    W3Glance.Pill("Je la porte", wear, palette, GlanceModifier.defaultWeight(), strong = true, description = "Je porte cette tenue")
                }
            }
            else -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("DRIPR", style = palette.title(14f))
                        Spacer(GlanceModifier.width(8.dp))
                        Text(scoreLabel, style = palette.text(14f, FontWeight.Bold, palette.accent))
                    }
                    Text(subtitle, style = palette.caption(11f), maxLines = 1)
                    Spacer(GlanceModifier.height(6.dp))
                    ThumbRow(d, 0, 5, 34)
                }
                Spacer(GlanceModifier.width(6.dp))
                Column(horizontalAlignment = Alignment.End) {
                    W3Glance.Pill("▶ ${d.index + 1}/${d.total}", next, palette, description = "Tenue suivante")
                    Spacer(GlanceModifier.height(6.dp))
                    W3Glance.Pill("↻", regen, palette, description = "Régénérer les tenues du jour")
                }
            }
        }
    }
}

class DriprDailyWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = DriprDailyWidget()
}

/** Tenue suivante pour cette instance (index stocké dans les paramètres de l'instance). */
class NextOutfitAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[DriprDailyWidget.P_WIDGET] ?: GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val repo = AppContainer.get(context).widgetConfigs
        val cfg = repo.getOrCreate(id, WidgetType.DRIPR_DAILY)
        repo.updateSettings(id, WidgetType.DRIPR_DAILY, mapOf(DriprDailyWidget.KEY_INDEX to (cfg.settingInt(DriprDailyWidget.KEY_INDEX, 0) + 1).toString()))
        com.glass.widgets.core.glance.GlassRefresh.refresh(context, DriprDailyWidget(), glanceId)
    }
}

/** Nouvelle graine du jour : 5 nouvelles tenues pour toutes les instances. */
class RegenerateOutfitsAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        DriprRepository.get(context).settings.regenerate()
        DriprWidgets.resetIndexesAndRefresh(context)
    }
}

/** « Je porte cette tenue » depuis le widget : met à jour les compteurs de port. */
class WearOutfitAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val ids = parameters[DriprDailyWidget.P_IDS]?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
        if (ids.isEmpty()) return
        val repo = DriprRepository.get(context)
        val gs = ids.mapNotNull { repo.garment(it) }
        val top = gs.firstOrNull { it.category == GarmentCategory.TSHIRT } ?: return
        val bottom = gs.firstOrNull { it.category.isBottom } ?: return
        val shoes = gs.firstOrNull { it.category == GarmentCategory.SNEAKERS } ?: return
        repo.wear(Outfit(top, bottom, shoes, gs.firstOrNull { it.category == GarmentCategory.PULL }, gs.firstOrNull { it.category == GarmentCategory.VESTE }))
        DriprWidgets.refreshAll(context)
    }
}

object DriprWidgets {
    /** Rafraîchit DRIPR Daily et Sneaker Rotation (même dressing). */
    suspend fun refreshAll(context: Context) {
        runCatching { WidgetUpdater.updateTypes(context, WidgetType.DRIPR_DAILY, WidgetType.SNEAKER_ROTATION) }
    }

    suspend fun resetIndexesAndRefresh(context: Context) {
        val configs = AppContainer.get(context).widgetConfigs
        configs.instancesOf(WidgetType.DRIPR_DAILY).forEach {
            configs.updateSettings(it.appWidgetId, WidgetType.DRIPR_DAILY, mapOf(DriprDailyWidget.KEY_INDEX to "0"))
        }
        refreshAll(context)
    }
}
