package com.glass.widgets.feature.builder

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import com.glass.widgets.R
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.core.weather.WeatherCodes
import kotlin.math.roundToInt

/**
 * Widget personnalisé : affiche une composition du Widget Builder.
 * Chaque élément est placé en absolu (Box + padding de décalage + taille calculée depuis [LocalSize]).
 */
class CustomWidget : GlassAppWidget<BuilderRenderData>(WidgetType.CUSTOM) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): BuilderRenderData =
        runCatching { BuilderDataLoader.load(context, config) }
            .getOrElse { BuilderRenderData(config.builderLayoutId, null, missingLayout = true, now = System.currentTimeMillis()) }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        runCatching { BuilderRefresh.sync(context) }
        super.provideGlance(context, id)
    }

    @Composable
    override fun Content(data: BuilderRenderData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val layout = data.layout
        if (layout == null || data.missingLayout) {
            MissingLayout(palette)
            return
        }
        val size = LocalSize.current
        val s = palette.style
        val inner = s.spacingDp + s.shadow * 6f
        val contentW = (size.width.value - 2 * inner).coerceAtLeast(8f)
        val contentH = (size.height.value - 2 * inner).coerceAtLeast(8f)
        Box(GlanceModifier.fillMaxSize()) {
            layout.elements.forEach { e ->
                val r = BuilderGeometry.place(e, layout.grid, contentW, contentH)
                Box(GlanceModifier.padding(start = r.left.dp, top = r.top.dp)) {
                    Box(GlanceModifier.size(r.width.dp, r.height.dp), contentAlignment = boxAlign(e.align)) {
                        ElementView(e, r, data, palette)
                    }
                }
            }
        }
    }

    @Composable
    private fun MissingLayout(palette: GlassPalette) {
        val sz = LocalSize.current
        val compact = sz.height.value < 100f || sz.width.value < 100f
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
            if (compact) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("✨", style = palette.text(16f, align = TextAlign.Center))
                    if (sz.width.value >= 100f) Text(" Choisir une composition", style = palette.text(12f, FontWeight.Bold), maxLines = 1)
                }
                return@Column
            }
            Text("✨", style = palette.text(18f, align = TextAlign.Center))
            Text("Choisir une composition", style = palette.text(12f, FontWeight.Bold, align = TextAlign.Center), maxLines = 2)
        }
    }

    @Composable
    private fun ElementView(e: BuilderElement, r: DpRect, data: BuilderRenderData, palette: GlassPalette) {
        val color = elementColor(e, palette)
        val align = textAlign(e.align)
        val scale = palette.style.textScale
        // Taille de texte bornée par la hauteur de l'élément (lisibilité ≥ 11 sp).
        val fit: (Float, Int) -> Float = { sp, lines -> (sp * scale).coerceAtMost(r.height / lines * 0.78f).coerceAtLeast(11f) / scale }
        val weight: (Boolean) -> FontWeight = { if (it) FontWeight.Bold else FontWeight.Normal }
        when (e.kind) {
            ElementKind.TEXT -> {
                val lines = (r.height / (e.textSizeSp * scale * 1.3f)).toInt().coerceAtLeast(1)
                Text(e.text, style = palette.text(fit(e.textSizeSp, 1), weight(e.bold), color, align), maxLines = lines)
            }
            ElementKind.ICON -> Text(e.emoji.ifBlank { "⭐" }, style = palette.text(fit(e.textSizeSp, 1), color = color, align = align), maxLines = 1)
            ElementKind.CLOCK -> Clock(e, r, palette, color)
            ElementKind.IMAGE -> {
                val bmp = data.images[e.id]
                if (bmp != null) Image(ImageProvider(bmp), contentDescription = e.text.ifBlank { "Image" }, contentScale = ContentScale.Crop,
                    modifier = GlanceModifier.size(r.width.dp, r.height.dp).cornerRadius(e.imageCornerDp.dp))
                else Text("Image à choisir", style = palette.caption(), maxLines = 2)
            }
            ElementKind.WEATHER -> Weather(e, r, data, palette, color, align, fit)
            ElementKind.BATTERY -> {
                val b = data.battery
                if (b == null) Text("Batterie indisponible", style = palette.caption(), maxLines = 2)
                else Column(horizontalAlignment = hAlign(e.align)) {
                    Text((if (b.charging) "⚡ " else "🔋 ") + "${b.percent} %", style = palette.text(fit(e.textSizeSp, 1), weight(e.bold), color, align), maxLines = 1)
                    if (e.batteryShowBar && r.height >= 30f) {
                        Spacer(GlanceModifier.height(4.dp))
                        LinearProgressIndicator(b.percent / 100f, GlanceModifier.width(r.width.dp).height(6.dp),
                            color = ColorProvider(if (b.percent <= 15 && !b.charging) Color(0xFFFF6B6B) else palette.accent),
                            backgroundColor = ColorProvider(palette.onGlass.copy(alpha = 0.2f)))
                    }
                }
            }
            ElementKind.EVENT -> when (val ev = data.events[e.id]) {
                is EventState.Next -> Column(horizontalAlignment = hAlign(e.align)) {
                    Text(ev.event.title, style = palette.text(fit(e.textSizeSp, 2), FontWeight.Bold, color, align), maxLines = if (r.height > 44f) 2 else 1)
                    if (r.height >= 34f) Text(
                        TimeFormat.relative(ev.event.startMillis, data.now) + " · " + TimeFormat.shortDay(ev.event.startMillis) + " " + TimeFormat.hm(ev.event.startMillis),
                        style = palette.text(11f, color = palette.secondary, align = align), maxLines = 1,
                    )
                }
                EventState.NoPermission -> Text("Autoriser l'accès à l'agenda", style = palette.caption(), maxLines = 2)
                EventState.None, null -> Text(
                    if (e.eventSource == EventSourceKind.CONCERTS) "Aucun concert à venir" else "Aucun événement à venir",
                    style = palette.caption(), maxLines = 2,
                )
            }
            ElementKind.SHORTCUT -> Shortcut(e, r, data, palette, color)
            ElementKind.PROGRESS -> Progress(e, r, data, palette, color)
            ElementKind.COUNTER -> Counter(e, r, data, palette, color, align, fit)
            ElementKind.UNKNOWN -> Unit
        }
    }

    @Composable
    private fun Clock(e: BuilderElement, r: DpRect, palette: GlassPalette, color: Color) {
        val context = LocalContext.current
        val rv = RemoteViews(context.packageName, if (e.bold) R.layout.studio_builder_clock_bold else R.layout.studio_builder_clock)
        val id = R.id.studio_builder_clock
        val sp = (e.textSizeSp * palette.style.textScale).coerceAtMost(r.height * 0.78f).coerceAtLeast(11f)
        rv.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp)
        rv.setTextColor(id, color.toArgb())
        rv.setCharSequence(id, "setFormat24Hour", e.clockFormat.pattern)
        rv.setCharSequence(id, "setFormat12Hour", e.clockFormat.pattern)
        rv.setInt(id, "setGravity", Gravity.CENTER_VERTICAL or when (e.align) {
            ElementAlign.START -> Gravity.START; ElementAlign.CENTER -> Gravity.CENTER_HORIZONTAL; ElementAlign.END -> Gravity.END
        })
        AndroidRemoteViews(rv, GlanceModifier.size(r.width.dp, r.height.dp))
    }

    @Composable
    private fun Weather(e: BuilderElement, r: DpRect, data: BuilderRenderData, palette: GlassPalette, color: Color, align: TextAlign, fit: (Float, Int) -> Float) {
        when (val w = data.weather) {
            is Loadable.Ready -> Column(horizontalAlignment = hAlign(e.align)) {
                val snap = w.value
                val showDetails = e.weatherShowDetails && r.height >= 50f
                Text("${WeatherCodes.emoji(snap.code, snap.isDay)} ${snap.temperature.roundToInt()}°",
                    style = palette.text(fit(e.textSizeSp, if (showDetails) 2 else 1), if (e.bold) FontWeight.Bold else FontWeight.Medium, color, align), maxLines = 1)
                if (showDetails) {
                    Text(snap.description, style = palette.text(11f, color = palette.secondary, align = align), maxLines = 1)
                    Text(snap.city + if (w.stale) " · hors ligne" else "", style = palette.text(11f, color = palette.secondary, align = align), maxLines = 1)
                }
            }
            Loadable.NotConfigured -> Text("Météo : choisissez une ville dans l'app", style = palette.caption(), maxLines = 3)
            is Loadable.Error -> Text("Météo indisponible", style = palette.caption(), maxLines = 2)
            null -> Unit
        }
    }

    @Composable
    private fun Shortcut(e: BuilderElement, r: DpRect, data: BuilderRenderData, palette: GlassPalette, color: Color) {
        val sc = data.shortcuts[e.id] ?: return
        var m = GlanceModifier.size(r.width.dp, r.height.dp)
        if (sc.intent != null) m = m.clickable(actionStartActivity(sc.intent))
        val showLabel = r.height >= 44f
        val iconDp = (minOf(r.width, r.height) * if (showLabel) 0.6f else 0.8f).coerceAtLeast(16f)
        Column(m, verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
            if (sc.icon != null) Image(ImageProvider(sc.icon), contentDescription = sc.label, modifier = GlanceModifier.size(iconDp.dp))
            else Text(e.emoji.ifBlank { "🚀" }, style = palette.text((iconDp * 0.7f).coerceAtLeast(11f), align = TextAlign.Center), maxLines = 1)
            if (showLabel) Text(sc.label, style = palette.text(11f, color = color, align = TextAlign.Center), maxLines = 1)
        }
    }

    @Composable
    private fun Progress(e: BuilderElement, r: DpRect, data: BuilderRenderData, palette: GlassPalette, color: Color) {
        val f = BuilderProgress.fraction(e, data.now)
        if (f == null) { Text("Choisir les dates", style = palette.caption(), maxLines = 2); return }
        val pct = "${(f * 100).roundToInt()} %"
        val label = e.text.ifBlank { e.progressKind.label }
        val accent = e.color?.let { Color(it.toInt()) } ?: palette.accent
        if (e.progressStyle == ProgressStyle.RING) {
            val density = LocalContext.current.resources.displayMetrics.density
            val showLabel = r.height >= 70f || r.height - r.width >= 14f
            val ringDp = minOf(r.width, r.height - if (showLabel) 16f else 0f).coerceAtLeast(20f)
            val bmp = BuilderBitmaps.ring((ringDp * density).roundToInt(), f, accent.toArgb(), palette.onGlass.copy(alpha = 0.2f).toArgb())
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(GlanceModifier.size(ringDp.dp), contentAlignment = Alignment.Center) {
                    Image(ImageProvider(bmp), contentDescription = "$label : $pct", modifier = GlanceModifier.size(ringDp.dp))
                    Text(pct, style = palette.text((ringDp * 0.2f).coerceIn(11f, 22f), FontWeight.Bold, color, TextAlign.Center), maxLines = 1)
                }
                if (showLabel) Text(label, style = palette.text(11f, color = palette.secondary, align = TextAlign.Center), maxLines = 1)
            }
        } else {
            Column(GlanceModifier.width(r.width.dp)) {
                Row(GlanceModifier.fillMaxWidth()) {
                    Text(label, style = palette.text(11f, FontWeight.Medium, color), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                    Text(pct, style = palette.text(11f, FontWeight.Bold, color, TextAlign.End), maxLines = 1)
                }
                Spacer(GlanceModifier.height(3.dp))
                LinearProgressIndicator(f, GlanceModifier.fillMaxWidth().height(6.dp),
                    color = ColorProvider(accent), backgroundColor = ColorProvider(palette.onGlass.copy(alpha = 0.2f)))
            }
        }
    }

    @Composable
    private fun Counter(e: BuilderElement, r: DpRect, data: BuilderRenderData, palette: GlassPalette, color: Color, align: TextAlign, fit: (Float, Int) -> Float) {
        val bold = if (e.bold) FontWeight.Bold else FontWeight.Medium
        when (e.counterMode) {
            CounterMode.COUNTDOWN -> {
                val target = e.targetMillis
                Column(horizontalAlignment = hAlign(e.align)) {
                    val showLabel = e.text.isNotBlank() && r.height >= 36f
                    val main = when {
                        target == null -> "Choisir une date"
                        target <= data.now -> "C'est le jour J !"
                        else -> TimeFormat.countdown(target, data.now)
                    }
                    Text(main, style = palette.text(if (target == null) 12f else fit(e.textSizeSp, if (showLabel) 2 else 1), bold, color, align), maxLines = 1)
                    if (showLabel) Text(e.text, style = palette.text(11f, color = palette.secondary, align = align), maxLines = 1)
                }
            }
            CounterMode.MANUAL -> {
                val value = data.counters[e.id] ?: 0
                val btn = minOf(r.height, r.width / 3f).coerceIn(20f, 48f)
                // Les boutons n'agissent que sur une vraie instance (pas dans un aperçu de l'app).
                val interactive = data.layoutId != null
                Row(verticalAlignment = Alignment.CenterVertically, horizontalAlignment = hAlign(e.align)) {
                    CounterButton("−", -e.counterStep, e, btn, palette, interactive)
                    Column(GlanceModifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$value", style = palette.text(fit(e.textSizeSp, 1).coerceAtMost(btn), bold, color, TextAlign.Center), maxLines = 1)
                        if (e.text.isNotBlank() && r.height >= 40f) Text(e.text, style = palette.text(11f, color = palette.secondary, align = TextAlign.Center), maxLines = 1)
                    }
                    CounterButton("+", e.counterStep, e, btn, palette, interactive)
                }
            }
        }
    }

    @Composable
    private fun CounterButton(label: String, delta: Int, e: BuilderElement, sizeDp: Float, palette: GlassPalette, enabled: Boolean) {
        var m = GlanceModifier.size(sizeDp.dp).cornerRadius((sizeDp / 2).dp)
            .background(palette.onGlass.copy(alpha = 0.16f))
        if (enabled) m = m.clickable(actionRunCallback<CounterActionCallback>(
            actionParametersOf(CounterActionCallback.ElementKey to e.id, CounterActionCallback.DeltaKey to delta)))
        Box(m, contentAlignment = Alignment.Center) {
            Text(label, style = palette.text((sizeDp * 0.5f).coerceAtLeast(11f), FontWeight.Bold, align = TextAlign.Center), maxLines = 1)
        }
    }

    private fun elementColor(e: BuilderElement, palette: GlassPalette): Color =
        e.color?.let { Color(it.toInt()).copy(alpha = palette.style.opacity) } ?: palette.onGlass

    private fun textAlign(a: ElementAlign) = when (a) { ElementAlign.START -> TextAlign.Start; ElementAlign.CENTER -> TextAlign.Center; ElementAlign.END -> TextAlign.End }
    private fun hAlign(a: ElementAlign) = when (a) {
        ElementAlign.START -> Alignment.Horizontal.Start; ElementAlign.CENTER -> Alignment.Horizontal.CenterHorizontally; ElementAlign.END -> Alignment.Horizontal.End
    }
    private fun boxAlign(a: ElementAlign) = when (a) {
        ElementAlign.START -> Alignment.CenterStart; ElementAlign.CENTER -> Alignment.Center; ElementAlign.END -> Alignment.CenterEnd
    }
}

/** Boutons +/− d'un compteur manuel : valeur stockée par instance (`settings`), puis mise à jour du widget. */
class CounterActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val elementId = parameters[ElementKey] ?: return
        val delta = parameters[DeltaKey] ?: return
        val appWidgetId = runCatching { GlanceAppWidgetManager(context).getAppWidgetId(glanceId) }.getOrNull() ?: return
        val repo = AppContainer.get(context).widgetConfigs
        val cfg = repo.getOrCreate(appWidgetId, WidgetType.CUSTOM)
        val next = BuilderCounters.apply(cfg.settingInt(counterKey(elementId), 0), delta)
        repo.updateSettings(appWidgetId, WidgetType.CUSTOM, mapOf(counterKey(elementId) to next.toString()))
        com.glass.widgets.core.glance.GlassRefresh.refresh(context, CustomWidget(), glanceId)
    }

    companion object {
        val ElementKey = ActionParameters.Key<String>("builder_element")
        val DeltaKey = ActionParameters.Key<Int>("builder_delta")
    }
}

object BuilderCounters {
    const val MIN = -999_999
    const val MAX = 999_999
    fun apply(current: Int, delta: Int): Int = (current.toLong() + delta).coerceIn(MIN.toLong(), MAX.toLong()).toInt()
}

class CustomWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = CustomWidget()
}
