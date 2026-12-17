package com.glass.widgets.feature.builder

import com.glass.widgets.core.model.WidgetSizeClass
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/*
 * Modèle sérialisable d'une composition du Widget Builder.
 * Stocké en JSON dans `builder_layouts.layoutJson` (base socle).
 *
 * Compatibilité :
 * - `version` permet des migrations futures ([BuilderCodec.decode] migre les anciennes versions) ;
 * - les champs inconnus sont ignorés, les valeurs d'énumération inconnues retombent sur leur valeur par défaut
 *   (un élément d'un type inconnu devient [ElementKind.UNKNOWN] et n'est pas affiché).
 */

/** Types de composants proposés par le Builder. */
@Serializable
enum class ElementKind(val label: String, val emoji: String, val description: String) {
    TEXT("Texte", "🔤", "Un texte libre"),
    CLOCK("Horloge", "🕒", "Heure et/ou date, mise à jour par le système"),
    IMAGE("Image", "🖼️", "Une photo de votre galerie"),
    WEATHER("Météo", "⛅", "Température et conditions actuelles"),
    BATTERY("Batterie", "🔋", "Niveau de batterie du téléphone"),
    EVENT("Événement", "📅", "Prochain événement de l'agenda ou concert"),
    SHORTCUT("Raccourci", "🚀", "Ouvre une application ou un lien"),
    PROGRESS("Progression", "📊", "Jour, semaine, mois, année ou compte vers une date"),
    COUNTER("Compteur", "🔢", "Compte à rebours ou compteur avec boutons + / −"),
    ICON("Icône", "⭐", "Un émoji ou un symbole"),
    UNKNOWN("Inconnu", "❔", "Élément d'une version plus récente");

    /** Éléments dont le contenu change sans action de l'utilisateur (rafraîchissement périodique nécessaire). */
    val isDynamic: Boolean get() = this == WEATHER || this == BATTERY || this == EVENT || this == PROGRESS

    companion object {
        val addable: List<ElementKind> get() = entries.filter { it != UNKNOWN }
    }
}

@Serializable enum class ElementAlign { START, CENTER, END }
@Serializable enum class ClockFormat(val label: String, val pattern: String) {
    TIME("Heure", "HH:mm"),
    TIME_SECONDS("Heure + secondes", "HH:mm:ss"),
    DATE("Date", "EEEE d MMMM"),
    TIME_DATE("Heure et date", "HH:mm · EEE d MMM"),
    DAY("Jour", "EEEE"),
}
@Serializable enum class EventSourceKind(val label: String) { CALENDAR("Agenda du téléphone"), CONCERTS("Concert Radar") }
@Serializable enum class ShortcutKind(val label: String) { APP("Application"), URL("Lien web") }
@Serializable enum class ProgressKind(val label: String) { DAY("Jour"), WEEK("Semaine"), MONTH("Mois"), YEAR("Année"), COUNTDOWN("Vers une date") }
@Serializable enum class CounterMode(val label: String) { COUNTDOWN("Compte à rebours"), MANUAL("Compteur manuel") }
@Serializable enum class ProgressStyle(val label: String) { RING("Anneau"), BAR("Barre") }

/**
 * Élément placé sur la grille : position ([x], [y]) et taille ([w], [h]) en cellules.
 * L'ordre dans [BuilderLayout.elements] est l'ordre des calques (le dernier est au-dessus).
 */
@Serializable
data class BuilderElement(
    val id: String = newId(),
    val kind: ElementKind = ElementKind.UNKNOWN,
    val x: Int = 0,
    val y: Int = 0,
    val w: Int = 2,
    val h: Int = 1,
    /** Texte (Texte), libellé (Raccourci, Compteur, Progression…). */
    val text: String = "",
    val textSizeSp: Float = 14f,
    /** Couleur ARGB ; null = couleur du texte du style (lisible sur le verre). */
    val color: Long? = null,
    val bold: Boolean = false,
    val align: ElementAlign = ElementAlign.START,
    val clockFormat: ClockFormat = ClockFormat.TIME,
    /** Chemin privé de l'image importée (Image). */
    val imagePath: String? = null,
    val imageCornerDp: Float = 16f,
    val weatherShowDetails: Boolean = true,
    val batteryShowBar: Boolean = true,
    val eventSource: EventSourceKind = EventSourceKind.CALENDAR,
    val shortcutKind: ShortcutKind = ShortcutKind.APP,
    val packageName: String? = null,
    val url: String? = null,
    val progressKind: ProgressKind = ProgressKind.DAY,
    val progressStyle: ProgressStyle = ProgressStyle.RING,
    /** Date cible (compte à rebours, progression « vers une date »). */
    val targetMillis: Long? = null,
    /** Début de la période (progression « vers une date »). */
    val startMillis: Long? = null,
    val counterMode: CounterMode = CounterMode.COUNTDOWN,
    val counterStep: Int = 1,
    val emoji: String = "⭐",
) {
    companion object {
        fun newId(): String = UUID.randomUUID().toString().take(8)
    }
}

/** Dimensions de la grille d'édition pour un format. */
data class GridSpec(val columns: Int, val rows: Int)

@Serializable
data class BuilderLayout(
    val version: Int = BuilderCodec.CURRENT_VERSION,
    val sizeClass: WidgetSizeClass = WidgetSizeClass.S4x2,
    val elements: List<BuilderElement> = emptyList(),
) {
    val grid: GridSpec get() = BuilderGrid.gridFor(sizeClass)
    val hasDynamicContent: Boolean get() = elements.any { it.kind.isDynamic || (it.kind == ElementKind.COUNTER && it.counterMode == CounterMode.COUNTDOWN) }
    fun element(id: String?): BuilderElement? = elements.firstOrNull { it.id == id }
}

object BuilderGrid {
    /** Cellules à peu près carrées (≈ 15–22 dp) pour chaque format. */
    fun gridFor(size: WidgetSizeClass): GridSpec = when (size) {
        WidgetSizeClass.S1x1 -> GridSpec(4, 4)
        WidgetSizeClass.S2x1 -> GridSpec(8, 4)
        WidgetSizeClass.S2x2 -> GridSpec(8, 8)
        WidgetSizeClass.S4x1 -> GridSpec(12, 3)
        WidgetSizeClass.S4x2 -> GridSpec(12, 6)
        WidgetSizeClass.S4x4 -> GridSpec(12, 12)
    }
}

/** Encodage / décodage tolérant du modèle. */
object BuilderCodec {
    const val CURRENT_VERSION = 1

    val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = true
    }

    fun encode(layout: BuilderLayout): String = json.encodeToString(BuilderLayout.serializer(), layout.copy(version = CURRENT_VERSION))

    /** Décode un JSON ; null si illisible. Les éléments inconnus sont retirés et tout est borné à la grille. */
    fun decode(text: String?): BuilderLayout? {
        if (text.isNullOrBlank()) return null
        val raw = runCatching { json.decodeFromString(BuilderLayout.serializer(), text) }.getOrNull() ?: return null
        return migrate(raw)
    }

    private fun migrate(layout: BuilderLayout): BuilderLayout {
        // Version 1 = format actuel. Une version future inconnue est lue au mieux (champs inconnus ignorés).
        val cleaned = layout.elements.filter { it.kind != ElementKind.UNKNOWN }.distinctBy { it.id }
        return BuilderEditor.clampAll(layout.copy(version = CURRENT_VERSION, elements = cleaned))
    }
}
