package com.glass.widgets.feature.dripr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutfitEngineTest {
    private val now = 1_800_000_000_000L
    private val engine = OutfitEngine(now)
    private val mild = WeatherInput(20.0, rainy = false, manual = true)
    private val cold = WeatherInput(3.0, rainy = false, manual = true)
    private val rain = WeatherInput(14.0, rainy = true, manual = true)
    private val hot = WeatherInput(29.0, rainy = false, manual = true)

    private var nextId = 1L
    private fun g(cat: GarmentCategory, color: Long = 0xFF111111, name: String = "${cat.name}-$nextId", styles: Set<StyleTag> = setOf(StyleTag.STREETWEAR),
                  status: GarmentStatus = GarmentStatus.PROPRE, sens: Set<Sensitivity> = emptySet(), waterproof: Boolean = false, warmth: Int = 3,
                  occasions: Set<Occasion> = emptySet()) =
        Garment(nextId++, name, cat, color.toInt(), styles = styles, status = status, sensitivities = sens, waterproof = waterproof, warmth = warmth, occasions = occasions)

    private fun wardrobe(): List<Garment> = listOf(
        g(GarmentCategory.TSHIRT, 0xFFF5F5F5), g(GarmentCategory.TSHIRT, 0xFF111111), g(GarmentCategory.TSHIRT, 0xFF2A62D4), g(GarmentCategory.TSHIRT, 0xFFD32F2F),
        g(GarmentCategory.BAGGY, 0xFF4A6A93), g(GarmentCategory.BAGGY, 0xFF111111), g(GarmentCategory.JOGGING, 0xFF8A8A8A),
        g(GarmentCategory.SNEAKERS, 0xFFF5F5F5), g(GarmentCategory.SNEAKERS, 0xFF111111), g(GarmentCategory.SNEAKERS, 0xFF6B4226, sens = setOf(Sensitivity.DAIM)),
        g(GarmentCategory.PULL, 0xFF8A8A8A, warmth = 4), g(GarmentCategory.PULL, 0xFF1B2440, warmth = 4),
        g(GarmentCategory.VESTE, 0xFF111111, warmth = 5), g(GarmentCategory.VESTE, 0xFF6B6B3A, waterproof = true, warmth = 4),
    )

    private fun success(r: GenerationResult) = r as GenerationResult.Success

    @Test fun emptyWardrobeGivesClearMessage() {
        val r = engine.generate(emptyList(), Occasion.COURS, mild, 1)
        assertTrue(r is GenerationResult.Incomplete)
        r as GenerationResult.Incomplete
        assertTrue(r.message.contains("vide"))
        assertEquals(setOf(GarmentCategory.TSHIRT, GarmentCategory.BAGGY, GarmentCategory.SNEAKERS), r.missing.toSet())
    }

    @Test fun dirtyAndUnavailablePiecesAreExcluded() {
        val w = wardrobe().map { if (it.category == GarmentCategory.TSHIRT && it.primaryColor != 0xFF111111.toInt()) it.copy(status = GarmentStatus.SALE) else it } +
            g(GarmentCategory.SNEAKERS, 0xFFE0218A, status = GarmentStatus.INDISPONIBLE)
        val excluded = w.filter { !it.isWearable }.map { it.id }.toSet()
        val r = success(engine.generate(w, Occasion.QUOTIDIEN, mild, 3))
        assertTrue(r.outfits.isNotEmpty())
        r.outfits.forEach { o -> assertTrue(o.outfit.ids.none { it in excluded }) }
    }

    @Test fun allTshirtsDirtyIsIncompleteWithExplanation() {
        val w = wardrobe().map { if (it.category == GarmentCategory.TSHIRT) it.copy(status = GarmentStatus.SALE) else it }
        val r = engine.generate(w, Occasion.QUOTIDIEN, mild, 3) as GenerationResult.Incomplete
        assertEquals(listOf(GarmentCategory.TSHIRT), r.missing)
        assertTrue(r.message.contains("sales"))
    }

    @Test fun coldWeatherAddsSweaterAndJacket() {
        val r = success(engine.generate(wardrobe(), Occasion.QUOTIDIEN, cold, 5))
        r.outfits.forEach { o -> assertNotNull(o.outfit.sweater); assertNotNull(o.outfit.jacket) }
    }

    @Test fun hotWeatherHasNoLayers() {
        val r = success(engine.generate(wardrobe(), Occasion.QUOTIDIEN, hot, 5))
        r.outfits.forEach { o -> assertNull(o.outfit.sweater); assertNull(o.outfit.jacket) }
    }

    @Test fun rainPrefersWaterproofJacketAndAvoidsSuede() {
        val r = success(engine.generate(wardrobe(), Occasion.QUOTIDIEN, rain, 5))
        val best = r.outfits.first()
        assertNotNull(best.outfit.jacket)
        assertFalse("pas de daim sous la pluie pour la meilleure tenue", best.outfit.shoes.isSensitive)
        assertTrue(best.outfit.jacket!!.waterproof)
    }

    @Test fun suedeOnlyUnderRainWarns() {
        val w = wardrobe().filterNot { it.category == GarmentCategory.SNEAKERS } + g(GarmentCategory.SNEAKERS, 0xFF6B4226, sens = setOf(Sensitivity.DAIM))
        val r = success(engine.generate(w, Occasion.QUOTIDIEN, rain, 5))
        assertTrue(r.warnings.any { it.contains("fragiles") })
    }

    @Test fun neutralWithOneAccentBeatsClashingColors() {
        val (harmonious, _) = ColorHarmony.score(listOf(0xFF111111.toInt(), 0xFFF5F5F5.toInt(), 0xFF2A62D4.toInt()))
        val (clash, _) = ColorHarmony.score(listOf(0xFFD32F2F.toInt(), 0xFF2E8B3E.toInt(), 0xFF7A3FC2.toInt(), 0xFFF4D03F.toInt(), 0xFFF57C1F.toInt()))
        assertTrue(harmonious > clash)
    }

    @Test fun scoreIsAlwaysWithinZeroAndTen() {
        listOf(mild, cold, rain, hot).forEach { w ->
            Occasion.entries.forEach { occ ->
                success(engine.generate(wardrobe(), occ, w, 9)).outfits.forEach { o ->
                    assertTrue(o.score.total in 0.0..10.0)
                    assertTrue(o.score.reasons.isNotEmpty())
                }
            }
        }
        // Cas extrême : tout est mauvais.
        val bad = Outfit(g(GarmentCategory.TSHIRT, 0xFFD32F2F, styles = setOf(StyleTag.LUXE), warmth = 1), g(GarmentCategory.JOGGING, 0xFF2E8B3E, styles = setOf(StyleTag.TECHWEAR), warmth = 1),
            g(GarmentCategory.SNEAKERS, 0xFFF4D03F, sens = setOf(Sensitivity.DAIM), styles = setOf(StyleTag.VINTAGE)))
        val s = engine.score(bad, Occasion.TECHNO, WeatherInput(-5.0, rainy = true, manual = true))
        assertTrue(s.total in 0.0..10.0)
    }

    @Test fun fiveDistinctOutfits() {
        val r = success(engine.generate(wardrobe(), Occasion.SOIREE_RAP, mild, 11))
        assertEquals(5, r.outfits.size)
        assertEquals(5, r.outfits.map { it.outfit.key }.toSet().size)
        // triées par note décroissante
        assertEquals(r.outfits.map { it.score.total }.sortedDescending(), r.outfits.map { it.score.total })
    }

    @Test fun smallWardrobeReturnsFewerOutfitsWithWarning() {
        val w = listOf(g(GarmentCategory.TSHIRT), g(GarmentCategory.BAGGY), g(GarmentCategory.SNEAKERS))
        val r = success(engine.generate(w, Occasion.COURS, mild, 1))
        assertEquals(1, r.outfits.size)
        assertTrue(r.warnings.any { it.contains("Seulement 1") })
    }

    @Test fun deterministicForSameSeed() {
        val w = wardrobe()
        val a = success(engine.generate(w, Occasion.SHATTA, mild, OutfitEngine.seedFor(20_000, 0))).outfits.map { it.outfit.key }
        val b = success(OutfitEngine(now).generate(w, Occasion.SHATTA, mild, OutfitEngine.seedFor(20_000, 0))).outfits.map { it.outfit.key }
        assertEquals(a, b)
    }

    @Test fun occasionInfluencesScore() {
        val techno = g(GarmentCategory.TSHIRT, 0xFF111111, styles = setOf(StyleTag.TECHWEAR, StyleTag.RAVE), occasions = setOf(Occasion.TECHNO))
        val o = Outfit(techno, g(GarmentCategory.BAGGY, 0xFF111111, styles = setOf(StyleTag.TECHWEAR)), g(GarmentCategory.SNEAKERS, 0xFF111111, styles = setOf(StyleTag.TECHWEAR)))
        assertTrue(engine.score(o, Occasion.TECHNO, mild).occasion > engine.score(o, Occasion.COURS, mild).occasion)
    }

    @Test fun replacePieceSwapsOnlyThatSlot() {
        val w = wardrobe()
        val first = success(engine.generate(w, Occasion.QUOTIDIEN, mild, 2)).outfits.first()
        val replaced = engine.replacePiece(first.outfit, OutfitSlot.SHOES, w, Occasion.QUOTIDIEN, mild)
        assertNotNull(replaced)
        replaced!!
        assertTrue(replaced.outfit.shoes.id != first.outfit.shoes.id)
        assertEquals(GarmentCategory.SNEAKERS, replaced.outfit.shoes.category)
        assertEquals(first.outfit.top.id, replaced.outfit.top.id)
        assertEquals(first.outfit.bottom.id, replaced.outfit.bottom.id)
    }

    @Test fun replaceWithoutAlternativeReturnsNull() {
        val w = listOf(g(GarmentCategory.TSHIRT), g(GarmentCategory.BAGGY), g(GarmentCategory.SNEAKERS), g(GarmentCategory.SNEAKERS, status = GarmentStatus.SALE))
        val o = success(engine.generate(w, Occasion.COURS, mild, 1)).outfits.first().outfit
        assertNull(engine.replacePiece(o, OutfitSlot.SHOES, w, Occasion.COURS, mild))
    }

    @Test fun recentlyWornPiecesLowerFreshness() {
        val top = g(GarmentCategory.TSHIRT); val b = g(GarmentCategory.BAGGY); val s = g(GarmentCategory.SNEAKERS)
        val fresh = engine.score(Outfit(top, b, s), Occasion.COURS, mild)
        val worn = engine.score(Outfit(top.copy(lastWornAt = now - 3_600_000), b, s), Occasion.COURS, mild)
        assertTrue(fresh.freshness > worn.freshness)
    }

    @Test fun exchangeRoundTripKeepsGarments() {
        val w = wardrobe().take(3)
        val json = DriprExchange.encode(DriprExchange.build(w, emptyList(), now))
        val back = DriprExchange.decode(json)
        assertEquals("dripr-wardrobe", back.format)
        assertEquals(1, back.version)
        assertEquals(w.map { DriprExchange.identity(it) }, back.items.map { DriprExchange.identity(DriprExchange.toGarment(it, null)!!) })
    }

    @Test(expected = IllegalArgumentException::class)
    fun exchangeRejectsOtherFormat() { DriprExchange.decode("""{"format":"autre","version":1}""") }

    @Test(expected = IllegalArgumentException::class)
    fun exchangeRejectsFutureVersion() { DriprExchange.decode("""{"format":"dripr-wardrobe","version":9}""") }
}
