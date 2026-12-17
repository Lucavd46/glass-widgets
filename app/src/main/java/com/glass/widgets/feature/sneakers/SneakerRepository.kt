package com.glass.widgets.feature.sneakers

import android.content.Context
import com.glass.widgets.feature.dripr.DriprRepository
import com.glass.widgets.feature.dripr.Garment
import com.glass.widgets.feature.dripr.GarmentCategory
import com.glass.widgets.feature.dripr.WeatherInput
import com.glass.widgets.feature.dripr.WearEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class SneakerToday(val weather: WeatherInput, val result: RotationResult, val outfitShoesId: Long?)

/** Sneaker Rotation : collection = sneakers du dressing DRIPR (même base `dripr.db`). */
class SneakerRepository(private val dripr: DriprRepository, private val clock: () -> Long = System::currentTimeMillis) {

    fun observeCollection(): Flow<List<Garment>> = dripr.observeWardrobe().map { l -> l.filter { it.category == GarmentCategory.SNEAKERS } }
    fun observeHistory(limit: Int = 60): Flow<List<WearEntity>> = dripr.observeWears(GarmentCategory.SNEAKERS, limit)

    suspend fun today(): SneakerToday {
        val daily = runCatching { dripr.daily() }.getOrNull()
        val weather = daily?.weather ?: dripr.resolveWeather()
        val shoesId = daily?.outfits?.firstOrNull()?.outfit?.shoes?.id
        val collection = dripr.wardrobe().filter { it.category == GarmentCategory.SNEAKERS }
        return SneakerToday(weather, SneakerRotation(clock()).suggest(collection, weather, shoesId), shoesId)
    }

    /** « Je les porte » : historise le port de la paire. */
    suspend fun wear(pairId: Long) = dripr.wearSingle(pairId)
    suspend fun setFavorite(pairId: Long, fav: Boolean) = dripr.setFavorite(pairId, fav)

    companion object {
        fun get(context: Context) = SneakerRepository(DriprRepository.get(context))
    }
}
