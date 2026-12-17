package com.glass.widgets.feature.concert

import android.content.Context
import android.graphics.Bitmap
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

data class ConcertWidgetData(val concerts: List<ConcertEntity>, val thumb: Bitmap?, val now: Long)

class ConcertRadarWidget : GlassAppWidget<ConcertWidgetData>(WidgetType.CONCERT_RADAR) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): ConcertWidgetData = runCatching {
        val list = ConcertRepository.get(context).upcoming(4)
        ConcertWidgetData(list, list.firstOrNull()?.imagePath?.let { W3Glance.roundedThumb(context, it, 160) }, System.currentTimeMillis())
    }.getOrElse { ConcertWidgetData(emptyList(), null, System.currentTimeMillis()) }

    @Composable
    override fun Content(data: ConcertWidgetData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val context = LocalContext.current
        val open = actionStartActivity(WidgetIntents.openFeature(context, type, config.appWidgetId))
        val first = data.concerts.firstOrNull()
        val size = sizeClassFor(LocalSize.current, type.sizes)
        if (first == null) {
            if (size == WidgetSizeClass.S2x1 || size == WidgetSizeClass.S4x1)
                Row(GlanceModifier.fillMaxSize().clickable(open), verticalAlignment = Alignment.CenterVertically) {
                    Text("🎤", style = palette.title(18f)); Spacer(GlanceModifier.width(8.dp))
                    Text("Aucun concert prévu · Ajouter", style = palette.body(12f), maxLines = 2)
                }
            else W3Glance.Empty("Concert Radar", "Aucun concert ni soirée à venir.", palette, "Ajouter", open)
            return
        }
        val cd = Countdown.of(first.startAt, data.now, first.endAt ?: (first.startAt + 3 * 3_600_000L))
        val whenLabel = "${TimeFormat.shortDay(first.startAt)} · ${TimeFormat.hm(first.startAt)}"
        val ticket = ConcertRepository.ticketIntent(context, first)?.let { actionStartActivity(it) }
        when (size) {
            WidgetSizeClass.S2x1 -> Row(GlanceModifier.fillMaxSize().clickable(open), verticalAlignment = Alignment.CenterVertically) {
                W3Glance.Thumb(data.thumb, 0xFF2B1F3A.toInt(), first.concertType.emoji, first.headline, 36.dp)
                Spacer(GlanceModifier.width(8.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(first.headline, style = palette.title(13f), maxLines = 1)
                    Text(cd.label, style = palette.text(12f, FontWeight.Bold, palette.accent), maxLines = 1)
                }
            }
            WidgetSizeClass.S4x1 -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                W3Glance.Thumb(data.thumb, 0xFF2B1F3A.toInt(), first.concertType.emoji, first.headline, 40.dp)
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight().clickable(open)) {
                    Text(first.headline, style = palette.title(14f), maxLines = 1)
                    Text(listOfNotNull(first.venue.ifBlank { null }, whenLabel).joinToString(" · "), style = palette.caption(11f), maxLines = 1)
                }
                if (ticket != null) { W3Glance.Pill("🎫", ticket, palette, description = "Ouvrir le billet de ${first.headline}"); Spacer(GlanceModifier.width(6.dp)) }
                Text(cd.compact, style = palette.text(16f, FontWeight.Bold, palette.accent))
            }
            WidgetSizeClass.S4x2 -> Row(GlanceModifier.fillMaxSize()) {
                Column(GlanceModifier.defaultWeight()) {
                    Text("CONCERT RADAR", style = palette.caption(11f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        W3Glance.Thumb(data.thumb, 0xFF2B1F3A.toInt(), first.concertType.emoji, first.headline, 52.dp)
                        Spacer(GlanceModifier.width(10.dp))
                        Column {
                            Text(first.headline, style = palette.title(15f), maxLines = 2)
                            Text(listOfNotNull(first.venue.ifBlank { null }, first.concertType.label).joinToString(" · "), style = palette.caption(11f), maxLines = 1)
                        }
                    }
                    Spacer(GlanceModifier.height(4.dp))
                    Text("${cd.label} · $whenLabel", style = palette.text(13f, FontWeight.Bold, palette.accent), maxLines = 1)
                    if (ticket != null) { Spacer(GlanceModifier.height(4.dp)); W3Glance.Pill("🎫 Billet", ticket, palette, description = "Ouvrir le billet de ${first.headline}") }
                }
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    data.concerts.drop(1).take(3).forEach { c ->
                        val d = Countdown.of(c.startAt, data.now, c.endAt)
                        Column(GlanceModifier.fillMaxWidth().clickable(open)) {
                            Text("${c.concertType.emoji} ${c.headline}", style = palette.body(12f), maxLines = 1)
                            Text("${TimeFormat.shortDay(c.startAt)} · ${d.label}", style = palette.caption(11f), maxLines = 1)
                        }
                        Spacer(GlanceModifier.height(6.dp))
                    }
                    if (data.concerts.size == 1) Text("Aucun autre événement prévu", style = palette.caption(11f))
                }
            }
            else -> Column(GlanceModifier.fillMaxSize().clickable(open)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    W3Glance.Thumb(data.thumb, 0xFF2B1F3A.toInt(), first.concertType.emoji, first.headline, 40.dp)
                    Spacer(GlanceModifier.width(8.dp))
                    Text(first.concertType.label, style = palette.caption(11f), maxLines = 1)
                }
                Spacer(GlanceModifier.height(6.dp))
                Text(first.headline, style = palette.title(14f), maxLines = 2)
                Spacer(GlanceModifier.defaultWeight())
                Text(cd.compact, style = palette.text(20f, FontWeight.Bold, palette.accent))
                Text(whenLabel, style = palette.caption(11f), maxLines = 1)
            }
        }
    }
}

class ConcertRadarWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = ConcertRadarWidget()
}
