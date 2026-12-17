package com.glass.widgets.feature.battery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.cornerRadius
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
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
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.ProgressShape
import kotlin.math.min
import kotlin.math.roundToInt

data class BatteryData(
    val phone: PhoneBattery?,
    val accessories: AccessoriesState,
    val options: BatteryOptions,
)

object BatteryColors {
    val LOW = Color(0xFFFF6B6B)
    val CHARGING = Color(0xFF4ADE80)

    fun forLevel(level: Int, charging: Boolean, threshold: Int, accent: Color): Color = when {
        charging -> CHARGING
        BatteryLogic.isLow(level, threshold, charging) -> LOW
        else -> accent
    }
}

/** Anneau de progression dessiné en bitmap (Glance n'a pas de dessin libre). */
object BatteryGraphics {
    fun ring(sizePx: Int, fraction: Float, color: Int, track: Int, strokeRatio: Float = 0.12f): Bitmap {
        val s = sizePx.coerceIn(16, 360)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val stroke = s * strokeRatio
        val rect = RectF(stroke / 2, stroke / 2, s - stroke / 2, s - stroke / 2)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
        p.color = track
        c.drawArc(rect, 0f, 360f, false, p)
        p.color = color
        val sweep = 360f * fraction.coerceIn(0f, 1f)
        if (sweep > 0.5f) c.drawArc(rect, -90f, sweep, false, p)
        return bmp
    }
}

/** Battery Hub : batterie du téléphone et des accessoires Bluetooth connectés. */
class BatteryHubWidget : GlassAppWidget<BatteryData>(WidgetType.BATTERY_HUB) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): BatteryData {
        val options = BatteryOptions.from(config.settings)
        val phone = runCatching { BatteryReader.phone(context) }.getOrNull()
        val acc = if (options.showAccessories) runCatching { BatteryReader.accessories(context) }.getOrDefault(AccessoriesState.Unsupported)
        else AccessoriesState.Ready(emptyList())
        return BatteryData(phone, acc, options)
    }

    @Composable
    override fun Content(data: BatteryData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val layout = BatteryLayout.of(sizeClassFor(LocalSize.current, type.sizes))
        val shape = data.options.shape(config.style.progressShape)
        val phone = data.phone
        if (phone == null) {
            Text("Batterie illisible", style = palette.caption(12f))
            return
        }
        val color = BatteryColors.forLevel(phone.level, phone.charging, data.options.lowThreshold, palette.accent)
        val low = BatteryLogic.isLow(phone.level, data.options.lowThreshold, phone.charging)
        val accessories = (data.accessories as? AccessoriesState.Ready)?.devices.orEmpty().take(layout.maxAccessories)
        when (layout) {
            BatteryLayout.TINY -> Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (shape == ProgressShape.CIRCULAR) {
                    Gauge(phone.level, color, 56.dp, shape, palette, "Téléphone")
                } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${phone.level}%", style = palette.text(18f, FontWeight.Bold, align = TextAlign.Center))
                    Gauge(phone.level, color, 40.dp, shape, palette, "Téléphone")
                }
            }
            BatteryLayout.SMALL -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (shape == ProgressShape.CIRCULAR) { Gauge(phone.level, color, 44.dp, shape, palette, "Téléphone"); Spacer(GlanceModifier.width(10.dp)) }
                Column(GlanceModifier.defaultWeight()) {
                    Text("${phone.level} %", style = palette.text(20f, FontWeight.Bold))
                    Text(if (low) "Batterie faible" else BatteryLogic.statusLabel(phone), style = palette.caption(11f), maxLines = 1)
                    if (shape == ProgressShape.HORIZONTAL) Gauge(phone.level, color, 100.dp, shape, palette, "Téléphone")
                }
            }
            BatteryLayout.SQUARE -> Column(GlanceModifier.fillMaxSize()) {
                PhoneRow(phone, color, low, shape, palette, detailed = false)
                Spacer(GlanceModifier.height(8.dp))
                AccessoryList(data.accessories, accessories, shape, palette, data.options.lowThreshold)
            }
            BatteryLayout.ROW -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Gauge(phone.level, color, 36.dp, shape, palette, "Téléphone")
                    Text("📱 ${phone.level}%", style = palette.text(12f, FontWeight.Medium, align = TextAlign.Center), maxLines = 1)
                }
                accessories.forEach { a ->
                    Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        val lvl = a.level
                        if (lvl != null) Gauge(lvl, BatteryColors.forLevel(lvl, false, data.options.lowThreshold, palette.accent), 36.dp, shape, palette, a.name)
                        else Text("—", style = palette.text(18f, align = TextAlign.Center))
                        Text("${BatteryLogic.accessoryIcon(a.name)} ${lvl?.let { "$it%" } ?: "?"}", style = palette.text(12f, FontWeight.Medium, align = TextAlign.Center), maxLines = 1)
                    }
                }
                if (accessories.isEmpty()) Column(GlanceModifier.defaultWeight()) { AccessoryHint(data.accessories, palette) }
            }
            BatteryLayout.WIDE -> Column(GlanceModifier.fillMaxSize()) {
                PhoneRow(phone, color, low, shape, palette, detailed = true)
                Spacer(GlanceModifier.height(8.dp))
                AccessoryList(data.accessories, accessories, shape, palette, data.options.lowThreshold)
            }
        }
    }
}

@Composable
private fun Gauge(level: Int, color: Color, size: Dp, shape: ProgressShape, palette: GlassPalette, who: String) {
    val track = palette.onGlass.copy(alpha = 0.18f)
    if (shape == ProgressShape.CIRCULAR) {
        val context = LocalContext.current
        val px = (size.value * context.resources.displayMetrics.density).roundToInt()
        val bmp = BatteryGraphics.ring(min(px, 360), level / 100f, color.toArgb(), track.toArgb())
        Box(GlanceModifier.size(size), contentAlignment = Alignment.Center) {
            Image(ImageProvider(bmp), contentDescription = "$who : $level %", modifier = GlanceModifier.size(size))
            if (size >= 44.dp) Text("$level", style = palette.text(if (size >= 56.dp) 16f else 13f, FontWeight.Bold, align = TextAlign.Center))
        }
    } else {
        LinearProgressIndicator(
            progress = level / 100f,
            modifier = GlanceModifier.width(size).height(8.dp).cornerRadius(4.dp),
            color = ColorProvider(color),
            backgroundColor = ColorProvider(track),
        )
    }
}

@Composable
private fun PhoneRow(phone: PhoneBattery, color: Color, low: Boolean, shape: ProgressShape, palette: GlassPalette, detailed: Boolean) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (shape == ProgressShape.CIRCULAR) {
            Gauge(phone.level, color, if (detailed) 56.dp else 48.dp, shape, palette, "Téléphone")
            Spacer(GlanceModifier.width(10.dp))
        }
        Column(GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📱 ${phone.level} %", style = palette.text(if (detailed) 20f else 17f, FontWeight.Bold))
                if (low) Text("  ⚠ faible", style = palette.text(12f, FontWeight.Bold, color = BatteryColors.LOW))
            }
            val parts = listOfNotNull(
                BatteryLogic.statusLabel(phone),
                if (detailed) BatteryLogic.temperatureLabel(phone.temperatureC) else null,
                if (detailed && phone.charging) phone.wattage?.let { "${it.roundToInt()} W max" } else null,
            )
            Text(parts.joinToString(" · "), style = palette.caption(11f), maxLines = 1)
            if (shape == ProgressShape.HORIZONTAL) {
                Spacer(GlanceModifier.height(4.dp))
                LinearProgressIndicator(
                    progress = phone.level / 100f,
                    modifier = GlanceModifier.fillMaxWidth().height(8.dp).cornerRadius(4.dp),
                    color = ColorProvider(color),
                    backgroundColor = ColorProvider(palette.onGlass.copy(alpha = 0.18f)),
                )
            }
        }
    }
}

@Composable
private fun AccessoryList(state: AccessoriesState, devices: List<Accessory>, shape: ProgressShape, palette: GlassPalette, threshold: Int) {
    if (devices.isEmpty()) { AccessoryHint(state, palette); return }
    Column(GlanceModifier.fillMaxWidth()) {
        devices.forEach { a ->
            Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(BatteryLogic.accessoryIcon(a.name), style = palette.text(14f))
                Spacer(GlanceModifier.width(6.dp))
                Text(a.name, style = palette.text(12f, FontWeight.Medium), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                val lvl = a.level
                if (lvl != null && shape == ProgressShape.HORIZONTAL) {
                    LinearProgressIndicator(
                        progress = lvl / 100f, modifier = GlanceModifier.width(48.dp).height(6.dp).cornerRadius(3.dp),
                        color = ColorProvider(BatteryColors.forLevel(lvl, false, threshold, palette.accent)),
                        backgroundColor = ColorProvider(palette.onGlass.copy(alpha = 0.18f)),
                    )
                    Spacer(GlanceModifier.width(6.dp))
                }
                Text(lvl?.let { "$it %" } ?: "n/d", style = palette.text(12f, FontWeight.Bold,
                    color = if (lvl != null && BatteryLogic.isLow(lvl, threshold, false)) BatteryColors.LOW else palette.onGlass))
            }
        }
    }
}

@Composable
private fun AccessoryHint(state: AccessoriesState, palette: GlassPalette) {
    val text = when (state) {
        AccessoriesState.NoPermission -> "🔵 Autoriser le Bluetooth pour les accessoires"
        AccessoriesState.BluetoothOff -> "🔵 Bluetooth désactivé"
        AccessoriesState.Unsupported -> "🔵 Bluetooth indisponible"
        is AccessoriesState.Ready -> "🔵 Aucun accessoire connecté"
    }
    Text(text, style = palette.caption(11f), maxLines = 2)
}

class BatteryHubWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = BatteryHubWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        BatteryEvents.syncPeriodicWork(context, hasInstances = true)
    }

    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        BatteryEvents.syncPeriodicWork(context, hasInstances = true)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        BatteryEvents.syncPeriodicWork(context, hasInstances = false)
    }
}
