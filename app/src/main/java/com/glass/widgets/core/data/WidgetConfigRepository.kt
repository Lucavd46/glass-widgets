package com.glass.widgets.core.data

import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.util.AppJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Configuration résolue d'une instance de widget. */
data class WidgetInstanceConfig(
    val appWidgetId: Int,
    val type: WidgetType,
    val style: WidgetStyle,
    val settings: Map<String, String>,
    val builderLayoutId: Long?,
) {
    fun setting(key: String, default: String): String = settings[key] ?: default
    fun settingInt(key: String, default: Int): Int = settings[key]?.toIntOrNull() ?: default
    fun settingBool(key: String, default: Boolean): Boolean = settings[key]?.toBooleanStrictOrNull() ?: default
}

/** Format d'échange pour l'export / import des thèmes. */
@Serializable
data class ThemeExport(
    val format: String = "glass-widgets-theme",
    val version: Int = 1,
    val themes: List<ThemeEntry>,
)

@Serializable
data class ThemeEntry(val name: String, val typeId: String, val style: WidgetStyle, val settings: Map<String, String> = emptyMap())

class WidgetConfigRepository(private val db: CoreDatabase) {
    private val instances get() = db.instances()
    private val saved get() = db.savedConfigs()

    fun encodeStyle(style: WidgetStyle): String = AppJson.encodeToString(style.normalized())
    fun decodeStyle(json: String?): WidgetStyle =
        json?.let { runCatching { AppJson.decodeFromString<WidgetStyle>(it) }.getOrNull() }?.normalized() ?: WidgetStyle.Default
    fun encodeSettings(map: Map<String, String>): String = AppJson.encodeToString(map)
    fun decodeSettings(json: String?): Map<String, String> =
        json?.let { runCatching { AppJson.decodeFromString<Map<String, String>>(it) }.getOrNull() } ?: emptyMap()

    private fun WidgetInstanceEntity.toConfig(fallback: WidgetType): WidgetInstanceConfig = WidgetInstanceConfig(
        appWidgetId = appWidgetId,
        type = WidgetType.fromId(typeId) ?: fallback,
        style = decodeStyle(styleJson),
        settings = decodeSettings(settingsJson),
        builderLayoutId = builderLayoutId,
    )

    /** Retourne la configuration de l'instance ; la crée avec le style par défaut si absente. */
    suspend fun getOrCreate(appWidgetId: Int, type: WidgetType): WidgetInstanceConfig {
        val existing = instances.get(appWidgetId)
        if (existing != null) return existing.toConfig(type)
        val entity = WidgetInstanceEntity(appWidgetId, type.id, encodeStyle(WidgetStyle.Default))
        instances.upsert(entity)
        return entity.toConfig(type)
    }

    suspend fun get(appWidgetId: Int): WidgetInstanceConfig? =
        instances.get(appWidgetId)?.let { e -> WidgetType.fromId(e.typeId)?.let { e.toConfig(it) } }

    fun observe(appWidgetId: Int): Flow<WidgetInstanceConfig?> = instances.observe(appWidgetId).map { e ->
        e?.let { WidgetType.fromId(it.typeId)?.let { t -> it.toConfig(t) } }
    }

    fun observeAll(): Flow<List<WidgetInstanceConfig>> = instances.observeAll().map { list ->
        list.mapNotNull { e -> WidgetType.fromId(e.typeId)?.let { e.toConfig(it) } }
    }

    suspend fun instancesOf(type: WidgetType): List<WidgetInstanceConfig> = instances.byType(type.id).map { it.toConfig(type) }

    suspend fun save(config: WidgetInstanceConfig) {
        instances.upsert(
            WidgetInstanceEntity(
                appWidgetId = config.appWidgetId,
                typeId = config.type.id,
                styleJson = encodeStyle(config.style),
                settingsJson = encodeSettings(config.settings),
                builderLayoutId = config.builderLayoutId,
            )
        )
    }

    suspend fun updateStyle(appWidgetId: Int, type: WidgetType, style: WidgetStyle) {
        val c = getOrCreate(appWidgetId, type)
        save(c.copy(style = style))
    }

    suspend fun updateSettings(appWidgetId: Int, type: WidgetType, settings: Map<String, String>) {
        val c = getOrCreate(appWidgetId, type)
        save(c.copy(settings = c.settings + settings))
    }

    suspend fun deleteInstances(ids: List<Int>) = instances.delete(ids)

    // ---- Configurations enregistrées ----
    fun observeSaved(): Flow<List<SavedConfigEntity>> = saved.observeAll()

    suspend fun saveConfig(name: String, type: WidgetType, style: WidgetStyle, settings: Map<String, String> = emptyMap(), builderLayoutId: Long? = null): Long =
        saved.insert(SavedConfigEntity(typeId = type.id, name = name, styleJson = encodeStyle(style), settingsJson = encodeSettings(settings), builderLayoutId = builderLayoutId))

    suspend fun getSaved(id: Long): SavedConfigEntity? = saved.get(id)

    suspend fun updateSaved(entity: SavedConfigEntity) = saved.upsert(entity.copy(updatedAt = System.currentTimeMillis()))

    suspend fun duplicateSaved(id: Long): Long? {
        val src = saved.get(id) ?: return null
        return saved.insert(src.copy(id = 0, name = src.name + " (copie)", favorite = false, createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteSaved(id: Long) = saved.delete(id)

    /** Applique une configuration enregistrée à une instance posée. */
    suspend fun applySavedToInstance(savedId: Long, appWidgetId: Int): WidgetInstanceConfig? {
        val s = saved.get(savedId) ?: return null
        val type = WidgetType.fromId(s.typeId) ?: return null
        val cfg = WidgetInstanceConfig(appWidgetId, type, decodeStyle(s.styleJson), decodeSettings(s.settingsJson), s.builderLayoutId)
        save(cfg)
        return cfg
    }

    // ---- Export / import des thèmes ----
    fun exportThemes(entries: List<SavedConfigEntity>): String = AppJson.encodeToString(
        ThemeExport(themes = entries.map { ThemeEntry(it.name, it.typeId, decodeStyle(it.styleJson), decodeSettings(it.settingsJson)) })
    )

    /** Importe un fichier de thèmes ; retourne le nombre de thèmes ajoutés. Lève IllegalArgumentException si invalide. */
    suspend fun importThemes(json: String): Int {
        val export = runCatching { AppJson.decodeFromString<ThemeExport>(json) }
            .getOrElse { throw IllegalArgumentException("Fichier de thème invalide", it) }
        require(export.format == "glass-widgets-theme") { "Format non reconnu : ${export.format}" }
        var count = 0
        export.themes.forEach { t ->
            val type = WidgetType.fromId(t.typeId) ?: WidgetType.CUSTOM
            saveConfig(t.name, type, t.style, t.settings)
            count++
        }
        return count
    }
}
