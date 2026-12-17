package com.glass.widgets.core.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Configuration propre à une instance de widget posée sur l'écran d'accueil. */
@Entity(tableName = "widget_instances")
data class WidgetInstanceEntity(
    @PrimaryKey val appWidgetId: Int,
    val typeId: String,
    val styleJson: String,
    /** Paramètres spécifiques au widget (clé → valeur), JSON. */
    val settingsJson: String = "{}",
    /** Pour les widgets personnalisés : id du layout Builder affiché. */
    val builderLayoutId: Long? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Configuration enregistrée (« Mes widgets »), duplicable et applicable à une instance. */
@Entity(tableName = "saved_configs")
data class SavedConfigEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val typeId: String,
    val name: String,
    val styleJson: String,
    val settingsJson: String = "{}",
    val builderLayoutId: Long? = null,
    val favorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Composition du Widget Builder. */
@Entity(tableName = "builder_layouts")
data class BuilderLayoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Nom de [com.glass.widgets.core.model.WidgetSizeClass]. */
    val sizeClass: String,
    val layoutJson: String,
    val styleJson: String,
    val updatedAt: Long = System.currentTimeMillis(),
)
