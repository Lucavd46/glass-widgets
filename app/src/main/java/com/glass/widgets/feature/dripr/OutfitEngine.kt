package com.glass.widgets.feature.dripr

import kotlin.math.min
import kotlin.random.Random

/**
 * Moteur de génération de tenues DRIPR — Kotlin pur, déterministe et testable.
 *
 * Composition : t-shirt (+ pull si frais, + veste si froid/pluie) + bas (baggy/jogging) + sneakers.
 * Exclut les pièces sales ou indisponibles. Note /10 = couleurs (3) + styles (2) + météo (2,5) + occasion (1,5) + fraîcheur (1).
 */
class OutfitEngine(private val now: Long = System.currentTimeMillis()) {

    companion object {
        const val DEFAULT_COUNT = 5
        private const val MAX_COMBINATIONS = 6000
        private const val DAY_MS = 86_400_000L

        /** Graine déterministe pour un jour (epochDay) et un nombre de régénérations. */
        fun seedFor(epochDay: Long, regenerations: Int): Long = epochDay * 1_000_003L + regenerations * 7919L

        /** Styles attendus par occasion. */
        val occasionStyles: Map<Occasion, Set<StyleTag>> = mapOf(
            Occasion.COURS to setOf(StyleTag.STREETWEAR, StyleTag.MINIMAL, StyleTag.OLD_SCHOOL, StyleTag.SKATE, StyleTag.SPORT, StyleTag.GORPCORE),
            Occasion.SOIREE_RAP to setOf(StyleTag.RAP, StyleTag.STREETWEAR, StyleTag.OLD_SCHOOL, StyleTag.LUXE, StyleTag.Y2K),
            Occasion.SHATTA to setOf(StyleTag.Y2K, StyleTag.STREETWEAR, StyleTag.RAP, StyleTag.SPORT, StyleTag.LUXE),
            Occasion.TECHNO to setOf(StyleTag.TECHWEAR, StyleTag.RAVE, StyleTag.MINIMAL, StyleTag.GORPCORE),
            Occasion.QUOTIDIEN to StyleTag.entries.toSet(),
        )

        /** Familles de styles compatibles entre elles. */
        private val compatible: List<Set<StyleTag>> = listOf(
            setOf(StyleTag.STREETWEAR, StyleTag.RAP, StyleTag.OLD_SCHOOL, StyleTag.Y2K, StyleTag.SKATE, StyleTag.SPORT, StyleTag.LUXE),
            setOf(StyleTag.TECHWEAR, StyleTag.GORPCORE, StyleTag.MINIMAL, StyleTag.RAVE),
            setOf(StyleTag.MINIMAL, StyleTag.STREETWEAR, StyleTag.LUXE, StyleTag.VINTAGE),
            setOf(StyleTag.VINTAGE, StyleTag.OLD_SCHOOL, StyleTag.Y2K, StyleTag.SKATE),
            setOf(StyleTag.RAVE, StyleTag.Y2K, StyleTag.TECHWEAR),
        )
    }

    // ---------------------------------------------------------------- Génération

    fun generate(
        wardrobe: List<Garment>,
        occasion: Occasion,
        weather: WeatherInput,
        seed: Long,
        count: Int = DEFAULT_COUNT,
    ): GenerationResult {
        val clean = wardrobe.filter { it.isWearable }
        val tops = clean.filter { it.category == GarmentCategory.TSHIRT }
        val bottoms = clean.filter { it.category.isBottom }
        val shoes = clean.filter { it.category == GarmentCategory.SNEAKERS }
        val missing = buildList {
            if (tops.isEmpty()) add(GarmentCategory.TSHIRT)
            if (bottoms.isEmpty()) add(GarmentCategory.BAGGY)
            if (shoes.isEmpty()) add(GarmentCategory.SNEAKERS)
        }
        if (missing.isNotEmpty()) return GenerationResult.Incomplete(incompleteMessage(wardrobe, missing), missing)

        val warnings = mutableListOf<String>()
        val sweaters = clean.filter { it.category == GarmentCategory.PULL }
        val jackets = clean.filter { it.category == GarmentCategory.VESTE }
        val sweaterOptions: List<Garment?> = when {
            weather.isHot -> listOf(null)
            weather.needsSweater && sweaters.isNotEmpty() -> sweaters
            weather.needsSweater -> { warnings += "Il fait frais mais aucun pull propre n'est disponible."; listOf(null) }
            weather.temperatureC < 20 -> listOf<Garment?>(null) + sweaters
            else -> listOf(null)
        }
        val jacketOptions: List<Garment?> = when {
            weather.isHot && !weather.rainy -> listOf(null)
            weather.needsJacket && jackets.isNotEmpty() -> jackets
            weather.needsJacket -> {
                warnings += if (weather.rainy) "Il pleut mais aucune veste propre n'est disponible." else "Il fait froid mais aucune veste propre n'est disponible."
                listOf(null)
            }
            weather.temperatureC < 18 -> listOf<Garment?>(null) + jackets
            else -> listOf(null)
        }

        // Réduction de l'espace de recherche si le dressing est très grand (meilleures pièces individuelles).
        fun trimOptional(opts: List<Garment?>, k: Int): List<Garment?> =
            (if (null in opts) listOf<Garment?>(null) else emptyList()) + trimList(opts.filterNotNull(), k, occasion, weather)
        fun trim(list: List<Garment>, k: Int) = trimList(list, k, occasion, weather)
        var t = tops; var b = bottoms; var s = shoes; var sw = sweaterOptions; var j = jacketOptions
        var k = 12
        while (t.size.toLong() * b.size * s.size * sw.size * j.size > MAX_COMBINATIONS && k > 2) {
            t = trim(tops, k); b = trim(bottoms, k); s = trim(shoes, k)
            sw = trimOptional(sweaterOptions, k); j = trimOptional(jacketOptions, k)
            k--
        }

        val rnd = Random(seed)
        val scored = buildList {
            for (top in t) for (bottom in b) for (shoe in s) for (sweater in sw) for (jacket in j) {
                val o = Outfit(top, bottom, shoe, sweater, jacket)
                add(Triple(ScoredOutfit(o, score(o, occasion, weather)), rnd.nextDouble(), o.key))
            }
        }
        // Ordre de sélection : note + petit aléa déterministe (la graine change les choix à note proche).
        val ordered = scored.sortedWith(compareByDescending<Triple<ScoredOutfit, Double, String>> { it.first.score.total + it.second * 0.9 }.thenBy { it.third })
            .map { it.first }

        val picked = mutableListOf<ScoredOutfit>()
        for (minDiff in listOf(3, 2, 1)) {
            for (c in ordered) {
                if (picked.size >= count) break
                if (picked.any { it.outfit.key == c.outfit.key }) continue
                if (picked.all { it.outfit.differences(c.outfit) >= minDiff }) picked += c
            }
            if (picked.size >= count) break
        }
        if (picked.size < count) warnings += "Seulement ${picked.size} tenue${if (picked.size > 1) "s" else ""} différente${if (picked.size > 1) "s" else ""} possible${if (picked.size > 1) "s" else ""} avec les pièces propres."
        if (weather.rainy && picked.firstOrNull()?.outfit?.shoes?.isSensitive == true) warnings += "Seules des sneakers fragiles sont disponibles : attention à la pluie."
        return GenerationResult.Success(picked.sortedByDescending { it.score.total }, warnings)
    }

    private fun trimList(list: List<Garment>, k: Int, occasion: Occasion, weather: WeatherInput) =
        if (list.size <= k) list else list.sortedByDescending { individualScore(it, occasion, weather) }.take(k)

    private fun incompleteMessage(wardrobe: List<Garment>, missing: List<GarmentCategory>): String {
        if (wardrobe.isEmpty()) return "Votre dressing est vide. Ajoutez au moins un t-shirt, un bas (baggy ou jogging) et une paire de sneakers."
        val parts = missing.map { cat ->
            val hasAny = wardrobe.any { if (cat.isBottom) it.category.isBottom else it.category == cat }
            val label = when (cat) { GarmentCategory.TSHIRT -> "t-shirt"; GarmentCategory.SNEAKERS -> "paire de sneakers"; else -> "bas (baggy ou jogging)" }
            if (hasAny) "aucun $label propre (tous sales ou indisponibles)" else "aucun $label dans le dressing"
        }
        return "Impossible de composer une tenue : " + parts.joinToString(" ; ") + "."
    }

    /** Remplace une pièce par la meilleure alternative pour cet emplacement (null si aucune). */
    fun replacePiece(current: Outfit, slot: OutfitSlot, wardrobe: List<Garment>, occasion: Occasion, weather: WeatherInput): ScoredOutfit? {
        val currentId = current.piece(slot)?.id
        val candidates = wardrobe.filter { it.isWearable && it.id != currentId && fitsSlot(it, slot) }
        return candidates.map { g -> current.with(slot, g) }
            .map { ScoredOutfit(it, score(it, occasion, weather)) }
            .maxWithOrNull(compareBy<ScoredOutfit> { it.score.total }.thenBy { -(it.outfit.piece(slot)?.id ?: 0L) })
    }

    fun fitsSlot(g: Garment, slot: OutfitSlot): Boolean = when (slot) {
        OutfitSlot.TOP -> g.category == GarmentCategory.TSHIRT
        OutfitSlot.SWEATER -> g.category == GarmentCategory.PULL
        OutfitSlot.JACKET -> g.category == GarmentCategory.VESTE
        OutfitSlot.BOTTOM -> g.category.isBottom
        OutfitSlot.SHOES -> g.category == GarmentCategory.SNEAKERS
    }

    // ---------------------------------------------------------------- Notation

    fun score(o: Outfit, occasion: Occasion, weather: WeatherInput): ScoreBreakdown {
        val reasons = mutableListOf<String>()
        val (colorScore, colorReasons) = ColorHarmony.score(o.pieces.map { it.primaryColor })
        reasons += colorReasons
        val style = styleScore(o.pieces, reasons)
        val weatherS = weatherScore(o, weather, reasons)
        val occ = occasionScore(o.pieces, occasion, reasons)
        val fresh = freshnessScore(o.pieces, reasons)
        return ScoreBreakdown(
            colors = colorScore * ScoreBreakdown.MAX_COLORS,
            style = style * ScoreBreakdown.MAX_STYLE,
            weather = weatherS * ScoreBreakdown.MAX_WEATHER,
            occasion = occ * ScoreBreakdown.MAX_OCCASION,
            freshness = fresh * ScoreBreakdown.MAX_FRESHNESS,
            reasons = reasons,
        )
    }

    private fun stylePair(a: Set<StyleTag>, b: Set<StyleTag>): Double = when {
        a.isEmpty() || b.isEmpty() -> 0.65
        a.intersect(b).isNotEmpty() -> 1.0
        compatible.any { fam -> a.any { it in fam } && b.any { it in fam } } -> 0.75
        else -> 0.3
    }

    private fun styleScore(pieces: List<Garment>, reasons: MutableList<String>): Double {
        val pairs = pieces.indices.flatMap { i -> (i + 1 until pieces.size).map { j -> stylePair(pieces[i].styles, pieces[j].styles) } }
        val s = if (pairs.isEmpty()) 0.65 else pairs.average()
        val common = pieces.map { it.styles }.filter { it.isNotEmpty() }.reduceOrNull { acc, set -> acc intersect set }.orEmpty()
        reasons += when {
            common.isNotEmpty() -> "Style cohérent : " + common.joinToString(", ") { it.label.lowercase() }
            s >= 0.7 -> "Styles compatibles"
            pieces.all { it.styles.isEmpty() } -> "Styles non renseignés"
            else -> "Mélange de styles peu cohérent"
        }
        return s.coerceIn(0.0, 1.0)
    }

    private fun weatherScore(o: Outfit, w: WeatherInput, reasons: MutableList<String>): Double {
        var s = 1.0
        if (w.needsSweater && o.sweater == null && !w.isHot) { s -= 0.3; reasons += "Pas de pull alors qu'il fait ${"%.0f".format(w.temperatureC)}°" }
        if (w.needsJacket && o.jacket == null) { s -= 0.35; reasons += if (w.rainy) "Pas de veste sous la pluie" else "Pas de veste par ce froid" }
        if (w.isHot && (o.sweater != null || o.jacket != null)) { s -= 0.3; reasons += "Trop de couches pour la chaleur" }
        if (w.rainy) {
            val jacket = o.jacket
            if (jacket != null && jacket.waterproof) reasons += "Veste imperméable : parfait sous la pluie"
            else if (jacket != null) s -= 0.15
            if (o.shoes.isSensitive) { s -= 0.4; reasons += "Sneakers fragiles (${o.shoes.sensitivities.joinToString { it.label.lowercase() }}) sous la pluie" }
            if (o.bottom.isSensitive) s -= 0.1
        }
        // Chaleur totale vs température : cible approximative.
        val warmth = o.pieces.sumOf { it.warmth.coerceIn(1, 5) }
        val target = when {
            w.temperatureC >= 24 -> 7.0
            w.temperatureC >= 16 -> 9.0
            w.temperatureC >= 10 -> 12.0
            w.temperatureC >= 3 -> 15.0
            else -> 18.0
        }
        val gap = (warmth - target)
        if (gap < -3) { s -= min(0.3, (-gap - 3) * 0.06); reasons += "Tenue un peu légère pour ${"%.0f".format(w.temperatureC)}°" }
        if (gap > 4) { s -= min(0.3, (gap - 4) * 0.06); reasons += "Tenue un peu chaude pour ${"%.0f".format(w.temperatureC)}°" }
        if (s >= 0.95) reasons += "Adaptée à la météo (${"%.0f".format(w.temperatureC)}°${if (w.rainy) ", pluie" else ""})"
        return s.coerceIn(0.0, 1.0)
    }

    private fun occasionScore(pieces: List<Garment>, occasion: Occasion, reasons: MutableList<String>): Double {
        val wanted = occasionStyles.getValue(occasion)
        val per = pieces.map { g ->
            val declared = when { g.occasions.isEmpty() -> 0.7; occasion in g.occasions -> 1.0; else -> 0.3 }
            val styleFit = when { g.styles.isEmpty() -> 0.6; g.styles.any { it in wanted } -> 1.0; else -> 0.4 }
            (declared + styleFit) / 2.0
        }
        val s = per.average()
        reasons += when {
            s >= 0.85 -> "Idéale pour : ${occasion.label.lowercase()}"
            s >= 0.6 -> "Convient pour : ${occasion.label.lowercase()}"
            else -> "Peu adaptée à : ${occasion.label.lowercase()}"
        }
        return s.coerceIn(0.0, 1.0)
    }

    private fun freshnessScore(pieces: List<Garment>, reasons: MutableList<String>): Double {
        val per = pieces.map { g ->
            val last = g.lastWornAt ?: return@map 1.0
            val days = ((now - last).coerceAtLeast(0L) / DAY_MS).toDouble()
            (days / 7.0).coerceIn(0.0, 1.0)
        }
        val s = per.average()
        val recent = pieces.filter { g -> g.lastWornAt?.let { now - it < 2 * DAY_MS } == true }
        if (recent.isNotEmpty()) reasons += "Déjà portée récemment : " + recent.joinToString(", ") { it.name }
        else if (s >= 0.9) reasons += "Pièces pas portées récemment"
        return s.coerceIn(0.0, 1.0)
    }

    /** Note individuelle d'une pièce (pré-sélection dans les grands dressings). */
    fun individualScore(g: Garment, occasion: Occasion, weather: WeatherInput): Double {
        var s = 0.0
        if (g.occasions.isEmpty() || occasion in g.occasions) s += 1.0
        if (g.styles.any { it in occasionStyles.getValue(occasion) }) s += 1.0
        if (weather.rainy && g.isSensitive) s -= 1.5
        s += ((g.lastWornAt?.let { (now - it) / DAY_MS.toDouble() } ?: 14.0) / 14.0).coerceAtMost(1.0)
        return s
    }
}
