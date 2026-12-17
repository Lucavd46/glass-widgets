package com.glass.widgets.studio

import android.net.Uri
import com.glass.widgets.core.model.WidgetType

/** Environnement factice du Studio : enregistre les appels au lieu de toucher au launcher. */
class FakeStudioEnv(
    private val placed: Map<Int, WidgetType> = emptyMap(),
    var pinSupported: Boolean = true,
) : StudioEnvironment {
    val updatedInstances = mutableListOf<Int>()
    val pinRequests = mutableListOf<Pair<WidgetType, Long>>()
    val deleted = mutableListOf<String>()
    var importResult: String? = "/data/studio_backgrounds/img1.jpg"
    var palette: List<Long> = listOf(0xFF112233, 0xFFAABBCC)

    override suspend fun typeOfInstance(appWidgetId: Int): WidgetType? = placed[appWidgetId]
    override suspend fun updateInstance(appWidgetId: Int) { updatedInstances += appWidgetId }
    override fun isPinSupported(): Boolean = pinSupported
    override fun requestPin(type: WidgetType, savedConfigId: Long): Boolean { pinRequests += type to savedConfigId; return true }
    override suspend fun importImage(uri: Uri): String? = importResult
    override suspend fun paletteColors(path: String): List<Long> = palette
    override fun deleteImage(path: String) { deleted += path }
}
