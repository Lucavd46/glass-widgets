package com.glass.widgets.feature.builder

import com.glass.widgets.core.data.BuilderLayoutEntity
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.WidgetStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Composition enregistrée, décodée. */
data class SavedLayout(
    val id: Long,
    val name: String,
    val layout: BuilderLayout,
    val style: WidgetStyle,
    val updatedAt: Long,
)

/**
 * Accès aux compositions du Builder (table `builder_layouts` de la base socle) et à leur affectation
 * aux instances du widget personnalisé.
 */
class BuilderRepository(private val db: CoreDatabase, private val configs: WidgetConfigRepository) {
    private val dao get() = db.builderLayouts()

    private fun BuilderLayoutEntity.decode(): SavedLayout {
        val size = runCatching { WidgetSizeClass.valueOf(sizeClass) }.getOrDefault(WidgetSizeClass.S4x2)
        val layout = BuilderCodec.decode(layoutJson) ?: BuilderLayout(sizeClass = size)
        return SavedLayout(id, name, layout, configs.decodeStyle(styleJson), updatedAt)
    }

    fun observeAll(): Flow<List<SavedLayout>> = dao.observeAll().map { list -> list.map { it.decode() } }

    suspend fun get(id: Long): SavedLayout? = dao.get(id)?.decode()

    /** Crée ([id] null ou ≤ 0) ou met à jour une composition. Retourne son id. */
    suspend fun save(id: Long?, name: String, layout: BuilderLayout, style: WidgetStyle): Long {
        val entity = BuilderLayoutEntity(
            id = if (id != null && id > 0) id else 0,
            name = name.trim().ifBlank { "Ma composition" },
            sizeClass = layout.sizeClass.name,
            layoutJson = BuilderCodec.encode(layout),
            styleJson = configs.encodeStyle(style),
            updatedAt = System.currentTimeMillis(),
        )
        return if (entity.id == 0L) dao.insert(entity) else { dao.upsert(entity); entity.id }
    }

    suspend fun delete(id: Long) = dao.delete(id)

    /** Instances (appWidgetId) du widget personnalisé qui affichent cette composition. */
    suspend fun instancesUsing(layoutId: Long): List<Int> =
        configs.instancesOf(WidgetType.CUSTOM).filter { it.builderLayoutId == layoutId }.map { it.appWidgetId }

    /**
     * Affecte une composition à une instance ; le style global de la composition devient celui de l'instance
     * (il reste modifiable ensuite dans le Widget Studio).
     */
    suspend fun assignToInstance(appWidgetId: Int, layoutId: Long?) {
        val cfg = configs.getOrCreate(appWidgetId, WidgetType.CUSTOM)
        val style = layoutId?.let { get(it)?.style } ?: cfg.style
        configs.save(cfg.copy(builderLayoutId = layoutId, style = style))
    }

    /** Propage le style d'une composition enregistrée aux instances qui l'utilisent. */
    suspend fun propagateStyle(layoutId: Long, style: WidgetStyle): List<Int> {
        val ids = instancesUsing(layoutId)
        ids.forEach { configs.updateStyle(it, WidgetType.CUSTOM, style) }
        return ids
    }
}
