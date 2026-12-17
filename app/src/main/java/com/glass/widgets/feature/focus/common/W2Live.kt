package com.glass.widgets.feature.focus.common

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassScaffold
import com.glass.widgets.core.model.WidgetType

/**
 * Widgets « du quotidien » (agent W2) : même base [GlassAppWidget], mais les données sont rechargées
 * pendant une session Glance active.
 *
 * Contournement documenté (NOTES_W2) : dans Glance 1.1, `update()` sur une session déjà ouverte ne rappelle pas
 * `provideGlance` ; les données chargées avant `provideContent` restaient donc figées jusqu'à la fin de session.
 * Ici, la configuration de l'instance est observée (Room Flow) et une clé de version (état Glance) est incrémentée
 * par [W2Refresh.refresh] après chaque modification de nos données → rechargement via `produceState`.
 */
abstract class W2LiveWidget<D>(type: WidgetType) : GlassAppWidget<D>(type) {

    private class Snapshot<D>(val config: WidgetInstanceConfig, val data: D, val bg: Bitmap?)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val repo = AppContainer.get(context).widgetConfigs
        val initialConfig = repo.getOrCreate(appWidgetId, type)
        val initial = Snapshot(initialConfig, loadData(context, initialConfig), loadBackground(context, initialConfig))
        provideContent {
            val version = currentState(W2Refresh.VERSION) ?: 0L
            val observed by remember(appWidgetId) { repo.observe(appWidgetId) }.collectAsState(initialConfig)
            val cfg = observed ?: initialConfig
            val snap by produceState(initial, version, cfg) {
                if (version != 0L || cfg != initialConfig) {
                    value = Snapshot(cfg, loadData(context, cfg), loadBackground(context, cfg))
                }
            }
            GlassScaffold(snap.config.style, snap.bg, backgroundAction(context, snap.config)) { palette ->
                Content(snap.data, snap.config, palette)
            }
        }
    }
}

object W2Refresh {
    val VERSION = longPreferencesKey("w2.version")

    /** Rafraîchit toutes les instances posées de [widget] (même si une session est déjà ouverte). */
    suspend fun refresh(context: Context, widget: GlanceAppWidget) {
        val ids = runCatching { GlanceAppWidgetManager(context).getGlanceIds(widget.javaClass) }.getOrDefault(emptyList())
        ids.forEach { id ->
            runCatching {
                updateAppWidgetState(context, id) { it[VERSION] = System.nanoTime() }
                widget.update(context, id)
            }
        }
    }

    /** Rafraîchit une seule instance. */
    suspend fun refresh(context: Context, widget: GlanceAppWidget, glanceId: GlanceId) {
        runCatching {
            updateAppWidgetState(context, glanceId) { it[VERSION] = System.nanoTime() }
            widget.update(context, glanceId)
        }
    }
}

/** Enregistre des réglages d'instance puis rafraîchit le widget (session ouverte ou non). */
object W2Settings {
    suspend fun update(context: Context, appWidgetId: Int, type: WidgetType, values: Map<String, String>, widget: GlanceAppWidget) {
        AppContainer.get(context).widgetConfigs.updateSettings(appWidgetId, type, values)
        runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull()?.let { W2Refresh.refresh(context, widget, it) }
    }
}
