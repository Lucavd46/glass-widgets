package com.glass.widgets.feature.sneakers

import com.glass.widgets.feature.dripr.Garment
import com.glass.widgets.feature.dripr.GarmentCategory
import com.glass.widgets.feature.dripr.GarmentStatus
import com.glass.widgets.feature.dripr.Sensitivity
import com.glass.widgets.feature.dripr.WeatherInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SneakerRotationTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private val rotation = SneakerRotation(now)
    private val dry = WeatherInput(18.0, rainy = false, manual = true)
    private val rain = WeatherInput(12.0, rainy = true, manual = true)

    private fun pair(id: Long, lastWorn: Long? = null, sens: Set<Sensitivity> = emptySet(), fav: Boolean = false, status: GarmentStatus = GarmentStatus.PROPRE, waterproof: Boolean = false) =
        Garment(id, "Paire $id", GarmentCategory.SNEAKERS, 0xFF111111.toInt(), lastWornAt = lastWorn, sensitivities = sens, favorite = fav, status = status, waterproof = waterproof)

    private fun best(r: RotationResult) = (r as RotationResult.Pick).best.pair.id

    @Test fun emptyCollection() {
        val r = rotation.suggest(listOf(Garment(1, "Tee", GarmentCategory.TSHIRT, 0)), dry)
        assertTrue(r is RotationResult.Empty)
    }

    @Test fun allDirtyIsExplained() {
        val r = rotation.suggest(listOf(pair(1, status = GarmentStatus.SALE), pair(2, status = GarmentStatus.INDISPONIBLE)), dry)
        assertTrue((r as RotationResult.Empty).message.contains("sales"))
    }

    @Test fun leastRecentlyWornWins() {
        val r = rotation.suggest(listOf(pair(1, now - day), pair(2, now - 8 * day), pair(3, now - 3 * day)), dry)
        assertEquals(2L, best(r))
    }

    @Test fun rainExcludesSuedeWhenAlternativeExists() {
        val r = rotation.suggest(listOf(pair(1, now - 10 * day, sens = setOf(Sensitivity.DAIM)), pair(2, now - day)), rain)
        assertEquals(2L, best(r))
        assertTrue((r as RotationResult.Pick).ranking.none { it.pair.id == 1L })
    }

    @Test fun rainWithOnlyFragilePairsWarns() {
        val r = rotation.suggest(listOf(pair(1, sens = setOf(Sensitivity.BLANC_IMMACULE))), rain) as RotationResult.Pick
        assertEquals(1L, r.best.pair.id)
        assertTrue(r.warnings.isNotEmpty())
    }

    @Test fun outfitCoherenceBonus() {
        val r = rotation.suggest(listOf(pair(1, now - 4 * day), pair(2, now - 4 * day)), dry, outfitShoesId = 2L) as RotationResult.Pick
        assertEquals(2L, r.best.pair.id)
        assertTrue(r.best.reasons.any { it.contains("tenue") })
    }

    @Test fun deterministicTieBreakById() {
        val a = rotation.suggest(listOf(pair(5), pair(3)), dry)
        val b = rotation.suggest(listOf(pair(3), pair(5)), dry)
        assertEquals(best(a), best(b))
    }

    @Test fun wornTodayIsFlagged() {
        val r = rotation.score(pair(1, now - 1000), dry, null)
        assertTrue(r.reasons.first().contains("aujourd'hui"))
    }
}
