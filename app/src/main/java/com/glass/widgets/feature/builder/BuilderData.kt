package com.glass.widgets.feature.builder

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.BatteryManager
import androidx.core.graphics.drawable.toBitmap
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.contracts.UpcomingEvent
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.util.CalendarReader
import com.glass.widgets.core.util.ImageLoading
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.weather.WeatherSnapshot
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Niveau de batterie du téléphone (sticky broadcast, sans permission). */
data class BatteryState(val percent: Int, val charging: Boolean)

/** État d'un raccourci : application résolue (nom + icône) ou lien. */
data class ShortcutState(val label: String, val icon: Bitmap?, val intent: Intent?)

/** État de l'élément « Événement ». */
sealed interface EventState {
    data class Next(val event: UpcomingEvent) : EventState
    data object None : EventState
    data object NoPermission : EventState
}

/** Toutes les données réelles nécessaires au rendu d'une composition. */
data class BuilderRenderData(
    val layoutId: Long?,
    val layout: BuilderLayout?,
    val missingLayout: Boolean,
    val now: Long,
    val weather: Loadable<WeatherSnapshot>? = null,
    val battery: BatteryState? = null,
    val events: Map<String, EventState> = emptyMap(),
    val images: Map<String, Bitmap> = emptyMap(),
    val shortcuts: Map<String, ShortcutState> = emptyMap(),
    val counters: Map<String, Int> = emptyMap(),
)

/** Clé (dans les `settings` de l'instance) d'un compteur manuel. */
fun counterKey(elementId: String) = "builder.counter.$elementId"

/** Clé de `settings` utilisée par l'aperçu en direct pour transmettre une composition non enregistrée. */
const val PREVIEW_LAYOUT_KEY = "builder.previewLayout"

/** Progressions temporelles (pures, testables). */
object BuilderProgress {
    /** Fraction 0..1 de la période, ou null si la période n'est pas définie (compte vers une date sans date). */
    fun fraction(e: BuilderElement, now: Long, zone: ZoneId = ZoneId.systemDefault()): Float? {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        val (start, end) = when (e.progressKind) {
            ProgressKind.DAY -> t.toLocalDate().atStartOfDay(zone).let { it to it.plusDays(1) }
            ProgressKind.WEEK -> t.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).let { it to it.plusWeeks(1) }
            ProgressKind.MONTH -> t.toLocalDate().withDayOfMonth(1).atStartOfDay(zone).let { it to it.plusMonths(1) }
            ProgressKind.YEAR -> t.toLocalDate().withDayOfYear(1).atStartOfDay(zone).let { it to it.plusYears(1) }
            ProgressKind.COUNTDOWN -> {
                val target = e.targetMillis ?: return null
                val s = e.startMillis ?: return null
                if (target <= s) return 1f
                return ((now - s).toFloat() / (target - s)).coerceIn(0f, 1f)
            }
        }
        val s = start.toInstant().toEpochMilli(); val en = end.toInstant().toEpochMilli()
        return ((now - s).toFloat() / (en - s)).coerceIn(0f, 1f)
    }
}

/** Charge les données réelles d'une composition. Ne lève jamais. */
object BuilderDataLoader {

    suspend fun load(context: Context, config: WidgetInstanceConfig, now: Long = System.currentTimeMillis()): BuilderRenderData {
        val preview = config.settings[PREVIEW_LAYOUT_KEY]?.let { BuilderCodec.decode(it) }
        val layoutId = config.builderLayoutId
        val layout = preview ?: layoutId?.let { id ->
            runCatching { BuilderFeature.repository(context).get(id)?.layout }.getOrNull()
        }
        if (layout == null) return BuilderRenderData(layoutId, null, missingLayout = true, now = now)
        return runCatching { loadFor(context, layout, config, now) }
            .getOrElse { BuilderRenderData(layoutId, layout, missingLayout = false, now = now) }
            .copy(layoutId = layoutId)
    }

    private suspend fun loadFor(context: Context, layout: BuilderLayout, config: WidgetInstanceConfig, now: Long): BuilderRenderData {
        val kinds = layout.elements.map { it.kind }.toSet()
        val weather = if (ElementKind.WEATHER in kinds) runCatching { AppContainer.get(context).weather.get() }.getOrElse { Loadable.Error("Météo indisponible") } else null
        val battery = if (ElementKind.BATTERY in kinds) battery(context) else null
        val events = mutableMapOf<String, EventState>()
        val images = mutableMapOf<String, Bitmap>()
        val shortcuts = mutableMapOf<String, ShortcutState>()
        val counters = mutableMapOf<String, Int>()
        val density = context.resources.displayMetrics.density
        layout.elements.forEach { e ->
            when (e.kind) {
                ElementKind.EVENT -> events[e.id] = nextEvent(context, e, now)
                ElementKind.IMAGE -> e.imagePath?.let { path ->
                    // Taille bornée : ~ taille de l'élément sur un widget 4×4, ≤ 480 px (limite RemoteViews).
                    val maxSide = (maxOf(e.w, e.h) * 24 * density).toInt().coerceIn(96, 480)
                    ImageLoading.decodeSampled(context, path, maxSide)?.let { images[e.id] = it }
                }
                ElementKind.SHORTCUT -> shortcuts[e.id] = shortcut(context, e)
                ElementKind.COUNTER -> if (e.counterMode == CounterMode.MANUAL) counters[e.id] = config.settingInt(counterKey(e.id), 0)
                else -> Unit
            }
        }
        return BuilderRenderData(config.builderLayoutId, layout, false, now, weather, battery, events, images, shortcuts, counters)
    }

    fun battery(context: Context): BatteryState? = runCatching {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        BatteryState((level * 100 / scale), status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
    }.getOrNull()

    private suspend fun nextEvent(context: Context, e: BuilderElement, now: Long): EventState = when (e.eventSource) {
        EventSourceKind.CALENDAR -> {
            if (!CalendarReader.hasPermission(context)) EventState.NoPermission
            else CalendarReader.events(context, now, now + 30L * 24 * 3600_000)
                .firstOrNull { it.endMillis > now }
                ?.let { EventState.Next(UpcomingEvent(it.title, it.startMillis, it.endMillis, it.location, "Agenda")) }
                ?: EventState.None
        }
        EventSourceKind.CONCERTS -> runCatching { FeatureRegistry.concerts.upcoming(1, 24 * 120) }.getOrDefault(emptyList())
            .firstOrNull()?.let { EventState.Next(it) } ?: EventState.None
    }

    fun shortcut(context: Context, e: BuilderElement): ShortcutState = when (e.shortcutKind) {
        ShortcutKind.APP -> {
            val pm = context.packageManager
            val pkg = e.packageName
            val launch = pkg?.let { runCatching { pm.getLaunchIntentForPackage(it) }.getOrNull() }
            if (pkg == null || launch == null) ShortcutState(e.text.ifBlank { "À configurer" }, null, null)
            else {
                val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                val label = e.text.ifBlank { info?.let { pm.getApplicationLabel(it).toString() } ?: pkg }
                val icon = runCatching { pm.getApplicationIcon(pkg).toBitmap(96, 96) }.getOrNull()
                ShortcutState(label, icon, launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        ShortcutKind.URL -> {
            val url = normalizeUrl(e.url)
            if (url == null) ShortcutState(e.text.ifBlank { "À configurer" }, null, null)
            else ShortcutState(e.text.ifBlank { android.net.Uri.parse(url).host ?: url }, null,
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Ajoute https:// si besoin ; null si l'adresse n'est pas exploitable. */
    fun normalizeUrl(raw: String?): String? {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty() || t.contains(' ')) return null
        val withScheme = if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
        val host = runCatching { java.net.URI(withScheme).host }.getOrNull()
        return if (host.isNullOrBlank() || !host.contains('.')) null else withScheme
    }
}

/** Dessins bitmap (anneaux de progression) pour Glance, qui n'a pas de dessin libre. */
object BuilderBitmaps {
    fun ring(sizePx: Int, fraction: Float, color: Int, track: Int): Bitmap {
        val s = sizePx.coerceIn(24, 400)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val stroke = s * 0.12f
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE; strokeWidth = stroke; strokeCap = android.graphics.Paint.Cap.ROUND
        }
        val r = android.graphics.RectF(stroke / 2, stroke / 2, s - stroke / 2, s - stroke / 2)
        p.color = track; c.drawArc(r, 0f, 360f, false, p)
        p.color = color; c.drawArc(r, -90f, 360f * fraction.coerceIn(0f, 1f), false, p)
        return bmp
    }
}

/** Style par défaut d'une nouvelle composition. */
val DefaultBuilderStyle: WidgetStyle = WidgetStyle.Default
