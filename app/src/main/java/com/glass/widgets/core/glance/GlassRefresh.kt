package com.glass.widgets.core.glance

import android.content.Context
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState

/**
 * Rafraîchissement fiable des widgets.
 *
 * Dans Glance 1.1, `update()` sur une session déjà ouverte (ex. juste après un clic sur un bouton du widget)
 * ne rappelle pas `provideGlance` : les données chargées restaient figées. [GlassAppWidget] observe donc une
 * clé de version stockée dans l'état Glance ; l'incrémenter force le rechargement des données.
 * Toujours rafraîchir via cet objet (ou [com.glass.widgets.app.WidgetUpdater]) plutôt que `widget.update()`.
 */
object GlassRefresh {
    val VERSION = longPreferencesKey("glass.refresh.version")

    suspend fun refresh(context: Context, widget: GlanceAppWidget, glanceId: GlanceId) {
        runCatching {
            updateAppWidgetState(context, glanceId) { it[VERSION] = System.nanoTime() }
            widget.update(context, glanceId)
        }
    }

    suspend fun refreshAll(context: Context, widget: GlanceAppWidget) {
        val ids = runCatching { GlanceAppWidgetManager(context).getGlanceIds(widget.javaClass) }.getOrDefault(emptyList())
        ids.forEach { refresh(context, widget, it) }
    }
}
