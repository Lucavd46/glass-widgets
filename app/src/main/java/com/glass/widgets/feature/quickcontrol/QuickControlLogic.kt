package com.glass.widgets.feature.quickcontrol

import com.glass.widgets.core.contracts.FavoriteContact
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.util.AppJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.math.roundToInt

/** Types de raccourcis proposés par Quick Control. */
enum class ShortcutKind(val label: String, val emoji: String) {
    TORCH("Lampe torche", "🔦"),
    WIFI("Wi-Fi", "📶"),
    BLUETOOTH("Bluetooth", "🔵"),
    VOLUME_DOWN("Volume −", "🔉"),
    VOLUME_UP("Volume +", "🔊"),
    BRIGHTNESS("Luminosité", "🔆"),
    APP("Application", "📱"),
    CONTACT("Appel favori", "📞"),
}

/**
 * Raccourci d'une instance.
 * - [value] : nom de paquet (APP) ou numéro de téléphone (CONTACT).
 * - [label] : nom affiché (appli ou contact), mémorisé au moment du choix.
 */
@Serializable
data class Shortcut(val kind: ShortcutKind, val value: String? = null, val label: String? = null) {
    /** Un raccourci APP/CONTACT sans cible n'est jamais affiché (pas de bouton mort). */
    val isValid: Boolean get() = when (kind) {
        ShortcutKind.APP, ShortcutKind.CONTACT -> !value.isNullOrBlank()
        else -> true
    }

    val title: String get() = when (kind) {
        ShortcutKind.APP, ShortcutKind.CONTACT -> label?.takeIf { it.isNotBlank() } ?: value ?: kind.label
        else -> kind.label
    }

    companion object {
        fun app(packageName: String, label: String) = Shortcut(ShortcutKind.APP, packageName, label)
        fun contact(c: FavoriteContact) = Shortcut(ShortcutKind.CONTACT, c.phone, c.name)
    }
}

/** Options par instance (stockées dans `WidgetInstanceConfig.settings`). */
data class QuickOptions(
    val shortcuts: List<Shortcut> = QuickControlLogic.DEFAULT_SHORTCUTS,
    /** Appel direct (ACTION_CALL) au lieu d'ouvrir le clavier (ACTION_DIAL). Effectif seulement si CALL_PHONE est accordée. */
    val directCall: Boolean = false,
) {
    fun toSettings(): Map<String, String> = mapOf(
        KEY_SHORTCUTS to AppJson.encodeToString(shortcuts),
        KEY_DIRECT_CALL to directCall.toString(),
    )

    companion object {
        const val KEY_SHORTCUTS = "quick.shortcuts"
        const val KEY_DIRECT_CALL = "quick.directCall"

        fun from(settings: Map<String, String>): QuickOptions {
            val list = settings[KEY_SHORTCUTS]?.let { json ->
                runCatching { AppJson.decodeFromString<List<Shortcut>>(json) }.getOrNull()
            }
            return QuickOptions(
                shortcuts = list?.filter { it.isValid }?.take(QuickControlLogic.MAX_SHORTCUTS) ?: QuickControlLogic.DEFAULT_SHORTCUTS,
                directCall = settings[KEY_DIRECT_CALL]?.toBooleanStrictOrNull() ?: false,
            )
        }
    }
}

/** Grille de tuiles selon le format. */
enum class QuickLayout(val rows: Int, val cols: Int, val showLabels: Boolean) {
    /** 2×1 : 2 grandes tuiles. */
    PAIR(1, 2, true),
    /** 4×1 : 4 tuiles. */
    ROW(1, 4, true),
    /** 2×2 : 2 × 2 tuiles. */
    GRID(2, 2, true),
    /** 4×2 : 2 × 4 tuiles. */
    WIDE_GRID(2, 4, true);

    val capacity get() = rows * cols

    /** Découpe les raccourcis visibles en lignes (les lignes vides ne sont pas créées). */
    fun arrange(shortcuts: List<Shortcut>): List<List<Shortcut>> =
        shortcuts.filter { it.isValid }.take(capacity).chunked(cols)

    companion object {
        fun of(size: WidgetSizeClass): QuickLayout = when (size) {
            WidgetSizeClass.S1x1, WidgetSizeClass.S2x1 -> PAIR
            WidgetSizeClass.S4x1 -> ROW
            WidgetSizeClass.S2x2 -> GRID
            WidgetSizeClass.S4x2, WidgetSizeClass.S4x4 -> WIDE_GRID
        }
    }
}

enum class TorchStatus { ON, OFF, UNAVAILABLE, NO_FLASH }

object QuickControlLogic {
    const val MAX_SHORTCUTS = 8
    val DEFAULT_SHORTCUTS = listOf(
        Shortcut(ShortcutKind.TORCH), Shortcut(ShortcutKind.WIFI), Shortcut(ShortcutKind.BLUETOOTH),
        Shortcut(ShortcutKind.VOLUME_DOWN), Shortcut(ShortcutKind.VOLUME_UP), Shortcut(ShortcutKind.BRIGHTNESS),
    )

    /** Paliers de luminosité (%), parcourus en boucle. */
    val BRIGHTNESS_STEPS = listOf(10, 35, 65, 100)

    fun moveUp(list: List<Shortcut>, index: Int): List<Shortcut> {
        if (index <= 0 || index >= list.size) return list
        return list.toMutableList().apply { add(index - 1, removeAt(index)) }
    }

    fun moveDown(list: List<Shortcut>, index: Int): List<Shortcut> {
        if (index < 0 || index >= list.size - 1) return list
        return list.toMutableList().apply { add(index + 1, removeAt(index)) }
    }

    fun remove(list: List<Shortcut>, index: Int): List<Shortcut> =
        if (index in list.indices) list.toMutableList().apply { removeAt(index) } else list

    /** Ajoute un raccourci (ignoré si invalide, déjà présent ou si la limite est atteinte). */
    fun add(list: List<Shortcut>, s: Shortcut): List<Shortcut> {
        if (!s.isValid || list.size >= MAX_SHORTCUTS) return list
        if (list.any { it.kind == s.kind && it.value == s.value }) return list
        return list + s
    }

    /** Types encore ajoutables (les commandes système ne figurent qu'une fois ; APP et CONTACT plusieurs fois). */
    fun addableKinds(list: List<Shortcut>): List<ShortcutKind> = ShortcutKind.entries.filter { k ->
        k == ShortcutKind.APP || k == ShortcutKind.CONTACT || list.none { it.kind == k }
    }

    fun rawToPercent(raw: Int): Int = (raw.coerceIn(0, 255) * 100f / 255f).roundToInt()
    fun percentToRaw(percent: Int): Int = (percent.coerceIn(1, 100) * 255f / 100f).roundToInt().coerceIn(1, 255)

    /** Palier suivant (le premier strictement au-dessus du niveau actuel, sinon retour au plus bas). */
    fun nextBrightnessPercent(currentPercent: Int): Int =
        BRIGHTNESS_STEPS.firstOrNull { it > currentPercent + 2 } ?: BRIGHTNESS_STEPS.first()

    fun torchLabel(s: TorchStatus): String = when (s) {
        TorchStatus.ON -> "Allumée"
        TorchStatus.OFF -> "Éteinte"
        TorchStatus.UNAVAILABLE -> "Occupée"
        TorchStatus.NO_FLASH -> "Pas de flash"
    }

    /** Numéro réduit aux caractères composables (chiffres, +, *, #). */
    fun sanitizePhone(raw: String?): String? =
        raw?.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }?.takeIf { it.count(Char::isDigit) >= 2 }

    /** ACTION_CALL uniquement si l'option est activée ET la permission accordée ; sinon le clavier (ACTION_DIAL). */
    fun useDirectCall(optionEnabled: Boolean, permissionGranted: Boolean) = optionEnabled && permissionGranted
}
