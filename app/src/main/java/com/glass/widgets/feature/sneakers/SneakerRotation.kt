package com.glass.widgets.feature.sneakers

import com.glass.widgets.feature.dripr.Garment
import com.glass.widgets.feature.dripr.GarmentCategory
import com.glass.widgets.feature.dripr.GarmentStatus
import com.glass.widgets.feature.dripr.WeatherInput

/** Suggestion de la paire du jour, avec ses raisons. */
data class SneakerPick(val pair: Garment, val score: Double, val reasons: List<String>)

sealed interface RotationResult {
    data class Pick(val best: SneakerPick, val ranking: List<SneakerPick>, val warnings: List<String>) : RotationResult
    data class Empty(val message: String) : RotationResult
}

/**
 * Rotation des sneakers — Kotlin pur.
 * Priorité aux paires les moins portées récemment ; pas de daim / blanc immaculé sous la pluie (sauf s'il n'y a rien d'autre) ;
 * bonus si la paire est celle de la meilleure tenue DRIPR du jour ; bonus favoris.
 */
class SneakerRotation(private val now: Long = System.currentTimeMillis()) {

    companion object { private const val DAY = 86_400_000L }

    fun suggest(collection: List<Garment>, weather: WeatherInput?, outfitShoesId: Long? = null): RotationResult {
        val sneakers = collection.filter { it.category == GarmentCategory.SNEAKERS }
        if (sneakers.isEmpty()) return RotationResult.Empty("Aucune paire dans votre collection. Ajoutez vos sneakers dans le dressing DRIPR.")
        val available = sneakers.filter { it.status == GarmentStatus.PROPRE }
        if (available.isEmpty()) return RotationResult.Empty("Toutes vos paires sont sales ou indisponibles.")

        val warnings = mutableListOf<String>()
        val rainy = weather?.rainy == true
        var pool = available
        if (rainy) {
            val safe = available.filterNot { it.isSensitive }
            if (safe.isNotEmpty()) pool = safe
            else warnings += "Il pleut et toutes vos paires disponibles sont fragiles (daim / blanc) : prudence."
        }
        val ranking = pool.map { score(it, weather, outfitShoesId) }
            .sortedWith(compareByDescending<SneakerPick> { it.score }.thenBy { it.pair.id })
        return RotationResult.Pick(ranking.first(), ranking, warnings)
    }

    fun score(g: Garment, weather: WeatherInput?, outfitShoesId: Long?): SneakerPick {
        val reasons = mutableListOf<String>()
        val days = g.lastWornAt?.let { ((now - it).coerceAtLeast(0) / DAY).toInt() }
        // Repos : 0 → 5 points (plafonné à 10 jours de repos).
        var s = if (days == null) 5.0 else (days.coerceAtMost(10) / 2.0)
        reasons += when {
            days == null -> "Jamais portée : à sortir !"
            days == 0 -> "Déjà portée aujourd'hui"
            days == 1 -> "Portée hier"
            else -> "Au repos depuis $days jours"
        }
        // Équilibre de la rotation : les moins portées au total sont légèrement favorisées.
        s -= (g.wearCount.coerceAtMost(50)) * 0.02
        if (g.id == outfitShoesId) { s += 2.0; reasons += "Assortie à la tenue DRIPR du jour" }
        if (g.favorite) { s += 0.8; reasons += "Favorite" }
        if (weather != null) {
            if (weather.rainy && g.isSensitive) { s -= 4.0; reasons += "Fragile sous la pluie" }
            if (weather.rainy && g.waterproof) { s += 1.0; reasons += "Imperméable : idéale sous la pluie" }
            if (weather.temperatureC < 5 && g.warmth >= 4) { s += 0.5; reasons += "Chaude pour le froid" }
        }
        return SneakerPick(g, s, reasons)
    }
}
