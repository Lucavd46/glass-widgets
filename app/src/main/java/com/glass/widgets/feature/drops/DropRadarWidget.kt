package com.glass.widgets.feature.drops

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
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

data class DropWidgetData(val drops: List<DropEntity>, val thumb: Bitmap?, val now: Long, val favoritesOnly: Boolean)

class DropRadarWidget : GlassAppWidget<DropWidgetData>(WidgetType.DROP_RADAR) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): DropWidgetData = runCatching {
        val repo = DropRepository.get(context)
        val list = repo.upcoming(4)
        DropWidgetData(list, list.firstOrNull()?.imagePath?.let { W3Glance.roundedThumb(context, it, 160) }, System.currentTimeMillis(), repo.favoritesOnly)
    }.getOrElse { DropWidgetData(emptyList(), null, System.currentTimeMillis(), false) }

    @Composable
    override fun Content(data: DropWidgetData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val context = LocalContext.current
        val open = actionStartActivity(WidgetIntents.openFeature(context, type, config.appWidgetId))
        val first = data.drops.firstOrNull()
        if (first == null) {
            W3Glance.Empty("Drop Radar", if (data.favoritesOnly) "Aucune sortie à venir pour vos marques favorites." else "Aucune sortie à venir.", palette, "Ajouter", open)
            return
        }
        val size = sizeClassFor(LocalSize.current, type.sizes)
        val cd = Countdown.of(first.releaseAt, data.now, pastLabel = "Sorti")
        val linkAction = first.url?.let { actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        when (size) {
            WidgetSizeClass.S4x1 -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                W3Glance.Thumb(data.thumb, 0xFF2A2A35.toInt(), first.dropType.emoji, first.name, 40.dp)
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(first.name, style = palette.title(14f), maxLines = 1)
                    Text(listOfNotNull(first.brand.ifBlank { null }, "${TimeFormat.shortDay(first.releaseAt)} ${TimeFormat.hm(first.releaseAt)}", first.priceLabel).joinToString(" · "),
                        style = palette.caption(11f), maxLines = 1)
                }
                Text(cd.compact, style = palette.text(16f, FontWeight.Bold, palette.accent))
            }
            WidgetSizeClass.S4x2 -> Row(GlanceModifier.fillMaxSize()) {
                Column(GlanceModifier.defaultWeight()) {
                    Text("DROP RADAR", style = palette.caption(11f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        W3Glance.Thumb(data.thumb, 0xFF2A2A35.toInt(), first.dropType.emoji, first.name, 52.dp)
                        Spacer(GlanceModifier.width(10.dp))
                        Column {
                            Text(first.name, style = palette.title(15f), maxLines = 2)
                            Text(listOfNotNull(first.brand.ifBlank { null }, first.priceLabel).joinToString(" · "), style = palette.caption(11f), maxLines = 1)
                        }
                    }
                    Spacer(GlanceModifier.height(4.dp))
                    Text("${cd.label} · ${cd.compact}", style = palette.text(13f, FontWeight.Bold, palette.accent), maxLines = 1)
                    if (linkAction != null) { Spacer(GlanceModifier.height(4.dp)); W3Glance.Pill("Ouvrir le lien", linkAction, palette, description = "Ouvrir la page de ${first.name}") }
                }
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    data.drops.drop(1).take(3).forEach { d ->
                        val c = Countdown.of(d.releaseAt, data.now, pastLabel = "Sorti")
                        Column(GlanceModifier.fillMaxWidth().clickable(open)) {
                            Text(d.name, style = palette.body(12f), maxLines = 1)
                            Text("${d.brand.ifBlank { d.dropType.label }} · ${c.label}", style = palette.caption(11f), maxLines = 1)
                        }
                        Spacer(GlanceModifier.height(6.dp))
                    }
                    if (data.drops.size == 1) Text("Aucune autre sortie prévue", style = palette.caption(11f))
                }
            }
            else -> Column(GlanceModifier.fillMaxSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    W3Glance.Thumb(data.thumb, 0xFF2A2A35.toInt(), first.dropType.emoji, first.name, 40.dp)
                    Spacer(GlanceModifier.width(8.dp))
                    Text(first.brand.ifBlank { first.dropType.label }, style = palette.caption(11f), maxLines = 1)
                }
                Spacer(GlanceModifier.height(6.dp))
                Text(first.name, style = palette.title(14f), maxLines = 2)
                Spacer(GlanceModifier.defaultWeight())
                Text(cd.compact, style = palette.text(20f, FontWeight.Bold, palette.accent))
                Text("${TimeFormat.shortDay(first.releaseAt)} · ${TimeFormat.hm(first.releaseAt)}", style = palette.caption(11f), maxLines = 1)
            }
        }
    }
}

class DropRadarWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = DropRadarWidget()
}
