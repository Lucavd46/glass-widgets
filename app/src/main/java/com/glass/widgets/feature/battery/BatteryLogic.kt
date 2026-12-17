package com.glass.widgets.feature.battery

import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.style.ProgressShape
import kotlin.math.roundToInt

enum class ChargeSource { NONE, AC, USB, WIRELESS, DOCK }

/** État de la batterie du téléphone (lu depuis l'intent collant ACTION_BATTERY_CHANGED). */
data class PhoneBattery(
    val level: Int,
    val charging: Boolean,
    val full: Boolean,
    val source: ChargeSource,
    val fast: Boolean,
    val temperatureC: Float?,
    val wattage: Float?,
)

/** Accessoire Bluetooth connecté. [level] null = niveau non exposé par l'appareil. */
data class Accessory(val name: String, val address: String, val level: Int?)

sealed interface AccessoriesState {
    data object NoPermission : AccessoriesState
    data object BluetoothOff : AccessoriesState
    data object Unsupported : AccessoriesState
    data class Ready(val devices: List<Accessory>) : AccessoriesState
}

data class BatteryOptions(
    val lowThreshold: Int = 20,
    /** null = suivre `style.progressShape` du Studio. */
    val shapeOverride: ProgressShape? = null,
    val showAccessories: Boolean = true,
) {
    fun shape(styleShape: ProgressShape): ProgressShape = shapeOverride ?: styleShape

    fun toSettings(): Map<String, String> = mapOf(
        KEY_THRESHOLD to lowThreshold.toString(),
        KEY_SHAPE to (shapeOverride?.name ?: "STYLE"),
        KEY_ACCESSORIES to showAccessories.toString(),
    )

    companion object {
        const val KEY_THRESHOLD = "battery.lowThreshold"
        const val KEY_SHAPE = "battery.shape"
        const val KEY_ACCESSORIES = "battery.showAccessories"
        const val MIN_THRESHOLD = 5
        const val MAX_THRESHOLD = 50

        fun from(settings: Map<String, String>) = BatteryOptions(
            lowThreshold = (settings[KEY_THRESHOLD]?.toIntOrNull() ?: 20).coerceIn(MIN_THRESHOLD, MAX_THRESHOLD),
            shapeOverride = settings[KEY_SHAPE]?.let { v -> ProgressShape.entries.firstOrNull { it.name == v } },
            showAccessories = settings[KEY_ACCESSORIES]?.toBooleanStrictOrNull() ?: true,
        )
    }
}

enum class BatteryLayout(val maxAccessories: Int) {
    /** 1×1 : anneau/barre + %. */
    TINY(0),
    /** 2×1 : jauge + % + état. */
    SMALL(0),
    /** 2×2 : téléphone + 2 accessoires. */
    SQUARE(2),
    /** 4×1 : téléphone + accessoires en ligne. */
    ROW(3),
    /** 4×2 : téléphone détaillé + accessoires. */
    WIDE(4);

    companion object {
        fun of(size: WidgetSizeClass) = when (size) {
            WidgetSizeClass.S1x1 -> TINY
            WidgetSizeClass.S2x1 -> SMALL
            WidgetSizeClass.S2x2 -> SQUARE
            WidgetSizeClass.S4x1 -> ROW
            WidgetSizeClass.S4x2, WidgetSizeClass.S4x4 -> WIDE
        }
    }
}

object BatteryLogic {
    // Constantes de BatteryManager (dupliquées pour rester testable en JVM pur).
    const val STATUS_CHARGING = 2
    const val STATUS_FULL = 5
    const val PLUGGED_AC = 1
    const val PLUGGED_USB = 2
    const val PLUGGED_WIRELESS = 4
    const val PLUGGED_DOCK = 8

    /** Seuil « charge rapide » d'AOSP (SettingsLib, config_chargingFastThreshold) : 7,5 W. */
    const val FAST_THRESHOLD_W = 7.5f
    private const val DEFAULT_VOLTAGE_UV = 5_000_000

    fun percent(level: Int, scale: Int): Int =
        if (level < 0 || scale <= 0) 0 else (level * 100f / scale).roundToInt().coerceIn(0, 100)

    /**
     * Puissance max de charge annoncée (W) à partir des extras cachés `max_charging_current` (µA) et
     * `max_charging_voltage` (µV), comme le fait l'écran Batterie d'AOSP. null si inconnue.
     */
    fun wattage(maxCurrentUa: Int, maxVoltageUv: Int): Float? {
        if (maxCurrentUa <= 0) return null
        val v = if (maxVoltageUv > 0) maxVoltageUv else DEFAULT_VOLTAGE_UV
        return (maxCurrentUa / 1000f) * (v / 1000f) / 1_000_000f
    }

    fun parse(level: Int, scale: Int, status: Int, plugged: Int, temperatureTenths: Int, maxCurrentUa: Int, maxVoltageUv: Int): PhoneBattery {
        val pct = percent(level, scale)
        val source = when {
            plugged and PLUGGED_WIRELESS != 0 -> ChargeSource.WIRELESS
            plugged and PLUGGED_AC != 0 -> ChargeSource.AC
            plugged and PLUGGED_USB != 0 -> ChargeSource.USB
            plugged and PLUGGED_DOCK != 0 -> ChargeSource.DOCK
            else -> ChargeSource.NONE
        }
        val full = status == STATUS_FULL || (source != ChargeSource.NONE && pct >= 100)
        val charging = source != ChargeSource.NONE && (status == STATUS_CHARGING || full)
        val w = if (source != ChargeSource.NONE) wattage(maxCurrentUa, maxVoltageUv) else null
        val fast = charging && !full && source != ChargeSource.WIRELESS && w != null && w > FAST_THRESHOLD_W
        val temp = if (temperatureTenths == Int.MIN_VALUE || temperatureTenths <= -500) null else temperatureTenths / 10f
        return PhoneBattery(pct, charging, full, source, fast, temp, w)
    }

    fun isLow(level: Int, threshold: Int, charging: Boolean) = !charging && level <= threshold

    fun statusLabel(b: PhoneBattery): String = when {
        b.full && b.source != ChargeSource.NONE -> "Chargée"
        b.charging && b.fast -> "Charge rapide"
        b.charging && b.source == ChargeSource.WIRELESS -> "Charge sans fil"
        b.charging -> "En charge"
        else -> "Sur batterie"
    }

    fun temperatureLabel(c: Float?): String? = c?.let { "${(it * 10).roundToInt() / 10f} °C".replace('.', ',') }

    fun accessoryLevelLabel(a: Accessory): String = a.level?.let { "$it %" } ?: "niveau non exposé"

    /** Niveau rapporté par `BluetoothDevice.getBatteryLevel()` → % ou null (-1 inconnu, -100 Bluetooth coupé). */
    fun normalizeBluetoothLevel(raw: Int?): Int? = raw?.takeIf { it in 0..100 }

    /** Icône compacte d'accessoire déduite du nom (aucune donnée réseau). */
    fun accessoryIcon(name: String): String {
        val n = name.lowercase()
        return when {
            listOf("buds", "pods", "ear", "écouteur", "headphone", "casque", "wh-", "wf-", "jabra", "beats").any { it in n } -> "🎧"
            listOf("watch", "montre", "band", "fit").any { it in n } -> "⌚"
            listOf("mouse", "souris").any { it in n } -> "🖱️"
            listOf("keyboard", "clavier").any { it in n } -> "⌨️"
            listOf("speaker", "enceinte", "jbl", "boom").any { it in n } -> "🔊"
            listOf("pen", "stylet", "s pen").any { it in n } -> "🖊️"
            else -> "🔵"
        }
    }
}
