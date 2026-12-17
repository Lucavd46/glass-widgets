package com.glass.widgets.feature.dripr

/*
 * Modèle de domaine DRIPR en Kotlin pur (aucune dépendance Android) : utilisé par le moteur de génération,
 * la rotation des sneakers, le format d'échange et les tests JVM.
 */

enum class GarmentCategory(val label: String, val emoji: String) {
    SNEAKERS("Sneakers", "👟"),
    BAGGY("Baggy", "👖"),
    JOGGING("Jogging", "🩳"),
    VESTE("Veste", "🧥"),
    PULL("Pull / hoodie", "🧶"),
    TSHIRT("T-shirt", "👕");

    val isBottom: Boolean get() = this == BAGGY || this == JOGGING
}

enum class StyleTag(val label: String) {
    STREETWEAR("Streetwear"),
    TECHWEAR("Techwear"),
    Y2K("Y2K"),
    GORPCORE("Gorpcore"),
    MINIMAL("Minimal"),
    OLD_SCHOOL("Old school"),
    RAP("Rap"),
    RAVE("Rave"),
    SKATE("Skate"),
    LUXE("Luxe"),
    VINTAGE("Vintage"),
    SPORT("Sport");
}

enum class Occasion(val label: String, val emoji: String) {
    COURS("Cours", "🎓"),
    SOIREE_RAP("Soirée rap", "🎤"),
    SHATTA("Shatta", "🔥"),
    TECHNO("Techno", "🖤"),
    QUOTIDIEN("Quotidien", "☀️");
}

enum class GarmentStatus(val label: String) { PROPRE("Propre"), SALE("Sale"), INDISPONIBLE("Indisponible") }

/** Matières / finitions à protéger (pluie, boue). */
enum class Sensitivity(val label: String) { DAIM("Daim / nubuck"), BLANC_IMMACULE("Blanc immaculé") }

data class Garment(
    val id: Long,
    val name: String,
    val category: GarmentCategory,
    /** Couleur principale ARGB. */
    val primaryColor: Int,
    val secondaryColors: List<Int> = emptyList(),
    val styles: Set<StyleTag> = emptySet(),
    /** Chaleur 1 (très léger) à 5 (très chaud). */
    val warmth: Int = 3,
    val waterproof: Boolean = false,
    val sensitivities: Set<Sensitivity> = emptySet(),
    /** Occasions adaptées ; vide = polyvalent. */
    val occasions: Set<Occasion> = emptySet(),
    val photoPath: String? = null,
    val status: GarmentStatus = GarmentStatus.PROPRE,
    val wearCount: Int = 0,
    val lastWornAt: Long? = null,
    val favorite: Boolean = false,
    val brand: String? = null,
) {
    val isSensitive: Boolean get() = sensitivities.isNotEmpty()
    val isWearable: Boolean get() = status == GarmentStatus.PROPRE
}

/** Météo utilisée par le moteur : automatique (Open-Meteo) ou saisie manuellement. */
data class WeatherInput(
    val temperatureC: Double,
    val rainy: Boolean,
    val manual: Boolean,
    val emoji: String = if (rainy) "🌧️" else "🌤️",
    val description: String = "",
    /** false : aucune météo disponible, hypothèse mi-saison affichée comme telle. */
    val known: Boolean = true,
) {
    /** Frais : un pull est conseillé. */
    val needsSweater: Boolean get() = temperatureC < 16.0
    /** Froid ou pluie : une veste est conseillée. */
    val needsJacket: Boolean get() = temperatureC < 10.0 || rainy
    val isHot: Boolean get() = temperatureC >= 24.0
    val label: String get() = if (!known) "🌡️ météo ?" else "$emoji ${"%.0f".format(temperatureC)}°" + if (manual) " (manuel)" else ""

    companion object {
        /** Hypothèse mi-saison utilisée quand aucune météo n'est configurée (signalée à l'utilisateur). */
        fun unknown() = WeatherInput(18.0, rainy = false, manual = false, emoji = "🌡️", description = "Météo non configurée (hypothèse mi-saison)", known = false)
    }
}

enum class OutfitSlot(val label: String) { TOP("Haut"), SWEATER("Pull"), JACKET("Veste"), BOTTOM("Bas"), SHOES("Sneakers") }

data class Outfit(
    val top: Garment,
    val bottom: Garment,
    val shoes: Garment,
    val sweater: Garment? = null,
    val jacket: Garment? = null,
) {
    /** Pièces dans l'ordre d'affichage (de l'extérieur vers le bas). */
    val pieces: List<Garment> get() = listOfNotNull(jacket, sweater, top, bottom, shoes)
    val ids: List<Long> get() = pieces.map { it.id }
    val key: String get() = ids.sorted().joinToString("-")

    fun piece(slot: OutfitSlot): Garment? = when (slot) {
        OutfitSlot.TOP -> top; OutfitSlot.SWEATER -> sweater; OutfitSlot.JACKET -> jacket
        OutfitSlot.BOTTOM -> bottom; OutfitSlot.SHOES -> shoes
    }

    fun with(slot: OutfitSlot, g: Garment?): Outfit = when (slot) {
        OutfitSlot.TOP -> copy(top = g ?: top)
        OutfitSlot.SWEATER -> copy(sweater = g)
        OutfitSlot.JACKET -> copy(jacket = g)
        OutfitSlot.BOTTOM -> copy(bottom = g ?: bottom)
        OutfitSlot.SHOES -> copy(shoes = g ?: shoes)
    }

    fun differences(other: Outfit): Int = OutfitSlot.entries.count { piece(it)?.id != other.piece(it)?.id }
}

/** Détail explicable de la note /10. Chaque sous-note est sur son propre barème (somme = total). */
data class ScoreBreakdown(
    val colors: Double,
    val style: Double,
    val weather: Double,
    val occasion: Double,
    val freshness: Double,
    val reasons: List<String>,
) {
    val total: Double get() = (colors + style + weather + occasion + freshness).coerceIn(0.0, 10.0)
    /** Note affichée, arrondie au dixième, toujours dans [0 ; 10]. */
    val display: String get() = "%.1f".format(Math.round(total * 10) / 10.0).replace('.', ',')

    companion object {
        const val MAX_COLORS = 3.0
        const val MAX_STYLE = 2.0
        const val MAX_WEATHER = 2.5
        const val MAX_OCCASION = 1.5
        const val MAX_FRESHNESS = 1.0
    }
}

data class ScoredOutfit(val outfit: Outfit, val score: ScoreBreakdown)

sealed interface GenerationResult {
    data class Success(val outfits: List<ScoredOutfit>, val warnings: List<String>) : GenerationResult
    /** Dressing vide ou incomplet : message clair et catégories manquantes. */
    data class Incomplete(val message: String, val missing: List<GarmentCategory>) : GenerationResult
}
