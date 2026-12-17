package com.glass.widgets.feature.clock

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import com.glass.widgets.R
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.TextAlign as StyleAlign
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.core.weather.WeatherCodes
import com.glass.widgets.core.weather.WeatherRepository
import com.glass.widgets.core.weather.WeatherSnapshot

data class ClockData(val weather: Loadable<WeatherSnapshot>, val options: ClockOptions, val now: Long)

object ClockDataLoader {
    /** Charge la météo (cache si récent, sinon réseau, sinon cache marqué « stale »). Ne lève jamais. */
    suspend fun load(repo: WeatherRepository, config: WidgetInstanceConfig, now: Long): ClockData {
        val weather = runCatching { repo.get() }.getOrElse { Loadable.Error(it.message ?: "Erreur météo") }
        return ClockData(weather, ClockOptions.from(config.settings), now)
    }
}

/**
 * Smart Clock : grande horloge TextClock (zéro réveil), date, météo actuelle et prévisions selon le format.
 */
class SmartClockWidget : StyledGlassWidget<ClockData>(WidgetType.SMART_CLOCK) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): ClockData =
        ClockDataLoader.load(AppContainer.get(context).weather, config, System.currentTimeMillis())

    override fun adjustStyle(context: Context, config: WidgetInstanceConfig, data: ClockData): WidgetStyle =
        if (data.options.dynamicAppearance) DynamicAppearance.applyFor(config.style, data.now, (data.weather as? Loadable.Ready)?.value)
        else config.style

    @Composable
    override fun Content(data: ClockData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val layout = ClockLayout.of(sizeClassFor(LocalSize.current, type.sizes))
        val opts = data.options
        when (layout) {
            ClockLayout.COMPACT -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                ClockTime(layout, opts, palette, GlanceModifier.defaultWeight())
                WeatherShort(data.weather, palette)
            }
            ClockLayout.SQUARE -> Column(GlanceModifier.fillMaxSize()) {
                ClockTime(layout, opts, palette, GlanceModifier.fillMaxWidth())
                Spacer(GlanceModifier.defaultWeight())
                WeatherBlock(data.weather, palette, details = false)
            }
            ClockLayout.WIDE -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                ClockTime(layout, opts, palette, GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(8.dp))
                WeatherBlock(data.weather, palette, details = false, alignEnd = true)
            }
            ClockLayout.WIDE_FORECAST, ClockLayout.FULL -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ClockTime(layout, opts, palette, GlanceModifier.defaultWeight())
                    Spacer(GlanceModifier.width(8.dp))
                    WeatherBlock(data.weather, palette, details = layout == ClockLayout.FULL, alignEnd = true)
                }
                Spacer(GlanceModifier.defaultWeight())
                val snap = (data.weather as? Loadable.Ready)?.value
                if (snap != null) {
                    val hours = layout.hourlyCount(opts)
                    if (hours > 0) HourlyRow(snap, data.now, hours, palette)
                    val days = layout.dailyCount(opts)
                    if (days > 0) {
                        Spacer(GlanceModifier.height(8.dp))
                        DailyList(snap, data.now, days, palette)
                    }
                }
            }
        }
    }
}

@Composable
private fun ClockTime(layout: ClockLayout, options: ClockOptions, palette: GlassPalette, modifier: GlanceModifier) {
    val context = LocalContext.current
    // Largeur réellement disponible pour l'heure (le bloc météo occupe le reste) → taille bornée pour ne jamais couper « 12:00 ».
    val w = LocalSize.current.width.value - 24f
    val avail = when (layout) {
        ClockLayout.COMPACT -> w - 64f
        ClockLayout.SQUARE -> w
        ClockLayout.WIDE -> w - 118f
        else -> w - 138f
    }.coerceAtLeast(40f)
    val rv = clockRemoteViews(context, layout, options, palette.onGlass, palette.secondary, palette.style, maxTimeDp = avail / 2.75f)
    AndroidRemoteViews(rv, modifier)
}

/** Construit le RemoteViews TextClock (couleurs, taille, format 12/24 h, alignement du Studio). */
fun clockRemoteViews(context: Context, layout: ClockLayout, options: ClockOptions, color: Color, secondary: Color, style: WidgetStyle, maxTimeDp: Float = Float.MAX_VALUE): RemoteViews {
    val rv = RemoteViews(context.packageName, R.layout.w1_clock_time)
    val scale = style.normalized().textScale
    rv.setTextColor(R.id.w1_clock_time, color.toArgb())
    // En dp (et non sp) : l'échelle de police système ne doit pas faire déborder la grande horloge.
    rv.setTextViewTextSize(R.id.w1_clock_time, TypedValue.COMPLEX_UNIT_DIP, minOf(layout.timeSp * scale, maxTimeDp))
    rv.setTextColor(R.id.w1_clock_date, secondary.toArgb())
    rv.setTextViewTextSize(R.id.w1_clock_date, TypedValue.COMPLEX_UNIT_SP, (if (layout == ClockLayout.FULL) 16f else 13f) * scale)
    when (options.hourFormat) {
        HourFormat.H24 -> {
            rv.setCharSequence(R.id.w1_clock_time, "setFormat12Hour", "HH:mm")
            rv.setCharSequence(R.id.w1_clock_time, "setFormat24Hour", "HH:mm")
        }
        HourFormat.H12 -> {
            rv.setCharSequence(R.id.w1_clock_time, "setFormat12Hour", "h:mm")
            rv.setCharSequence(R.id.w1_clock_time, "setFormat24Hour", "h:mm")
        }
        HourFormat.SYSTEM -> Unit
    }
    val gravity = when (style.align) {
        StyleAlign.START -> Gravity.START
        StyleAlign.CENTER -> Gravity.CENTER_HORIZONTAL
        StyleAlign.END -> Gravity.END
    }
    rv.setInt(R.id.w1_clock_time, "setGravity", gravity)
    rv.setInt(R.id.w1_clock_date, "setGravity", gravity)
    rv.setViewVisibility(R.id.w1_clock_date, if (layout.showDate) View.VISIBLE else View.GONE)
    return rv
}

@Composable
private fun WeatherShort(weather: Loadable<WeatherSnapshot>, palette: GlassPalette) {
    when (weather) {
        is Loadable.Ready -> Column(horizontalAlignment = Alignment.End) {
            Text("${WeatherCodes.emoji(weather.value.code, weather.value.isDay)} ${ClockFormat.temperature(weather.value.temperature)}",
                style = palette.text(18f, FontWeight.Medium, align = TextAlign.End))
            if (weather.stale) Text("Hors ligne", style = palette.caption(11f).copy(textAlign = TextAlign.End))
        }
        else -> Text(if (weather == Loadable.NotConfigured) "📍 Ville" else "Météo ?", style = palette.caption(12f))
    }
}

@Composable
private fun WeatherBlock(weather: Loadable<WeatherSnapshot>, palette: GlassPalette, details: Boolean, alignEnd: Boolean = false) {
    val align = if (alignEnd) TextAlign.End else palette.textAlign
    val hAlign = if (alignEnd) Alignment.End else Alignment.Start
    when (weather) {
        Loadable.NotConfigured -> Column(horizontalAlignment = hAlign) {
            Text("📍 Choisir une ville", style = palette.text(13f, FontWeight.Medium, align = align))
            Text("pour la météo", style = palette.caption(11f).copy(textAlign = align))
        }
        is Loadable.Error -> Column(horizontalAlignment = hAlign) {
            Text("Météo indisponible", style = palette.text(13f, FontWeight.Medium, align = align))
            Text(weather.message.take(40), style = palette.caption(11f).copy(textAlign = align), maxLines = 1)
        }
        is Loadable.Ready -> {
            val s = weather.value
            Column(horizontalAlignment = hAlign) {
                Text("${WeatherCodes.emoji(s.code, s.isDay)} ${ClockFormat.temperature(s.temperature)}",
                    style = palette.text(if (details) 26f else 20f, FontWeight.Bold, align = align))
                Text(s.city, style = palette.text(12f, FontWeight.Medium, align = align), maxLines = 1)
                Text(s.description, style = palette.caption(11f).copy(textAlign = align), maxLines = 1)
                if (details) {
                    val extra = listOfNotNull(
                        s.apparent?.let { "Ressenti ${ClockFormat.temperature(it)}" },
                        s.wind?.let { "Vent ${it.toInt()} km/h" },
                    ).joinToString(" · ")
                    if (extra.isNotEmpty()) Text(extra, style = palette.caption(11f).copy(textAlign = align), maxLines = 1)
                }
                if (weather.stale) Text(ClockFormat.staleLabel(weather.fetchedAt), style = palette.caption(11f).copy(textAlign = align), maxLines = 1)
            }
        }
    }
}

@Composable
private fun HourlyRow(s: WeatherSnapshot, now: Long, count: Int, palette: GlassPalette) {
    val hours = s.hourly.filter { it.epochMillis >= now - 30 * 60_000L }.take(count)
    if (hours.isEmpty()) return
    Row(GlanceModifier.fillMaxWidth()) {
        hours.forEach { h ->
            Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(ClockFormat.hourLabel(h.epochMillis), style = palette.caption(11f).copy(textAlign = TextAlign.Center))
                Text(WeatherCodes.emoji(h.code), style = palette.text(15f, align = TextAlign.Center))
                Text(ClockFormat.temperature(h.temperature), style = palette.text(13f, FontWeight.Medium, align = TextAlign.Center))
            }
        }
    }
}

@Composable
private fun DailyList(s: WeatherSnapshot, now: Long, count: Int, palette: GlassPalette) {
    val today = TimeFormat.dayName(now)
    val days = s.daily.filter { it.epochMillis >= now - 24 * 3_600_000L }.take(count)
    Column(GlanceModifier.fillMaxWidth()) {
        days.forEach { d ->
            Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                val name = TimeFormat.dayName(d.epochMillis).let { if (it == today) "Auj." else it }
                Text(name, style = palette.text(13f, FontWeight.Medium), modifier = GlanceModifier.defaultWeight())
                Text(WeatherCodes.emoji(d.code), style = palette.text(14f), modifier = GlanceModifier.width(32.dp))
                d.precipitationProbability?.takeIf { it >= 20 }?.let {
                    Text("$it %", style = palette.caption(11f), modifier = GlanceModifier.width(44.dp))
                }
                Text(ClockFormat.minMax(d.min, d.max), style = palette.text(13f, align = TextAlign.End))
            }
        }
    }
}

class SmartClockWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = SmartClockWidget()
}
