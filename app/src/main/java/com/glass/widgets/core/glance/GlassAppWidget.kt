package com.glass.widgets.core.glance

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.glance.currentState
import com.glass.widgets.core.style.WidgetStyle
import androidx.compose.ui.unit.DpSize
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.ImageLoading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Base de tous les widgets GLASS.
 *
 * - Chaque instance (appWidgetId) possède sa propre [WidgetInstanceConfig] (style + paramètres).
 * - [loadData] charge les données réelles (Room, capteurs, cache réseau) — jamais de données fictives.
 * - [Content] dessine le contenu sur le verre via [GlassScaffold].
 * - Le même rendu sert aux aperçus dans l'app ([renderPreview]).
 */
abstract class GlassAppWidget<D>(val type: WidgetType) : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(type.sizes.map { it.dpSize }.toSet())

    /** Charge les données à afficher. Ne doit pas lever d'exception : retourner un état « vide » ou « erreur ». */
    abstract suspend fun loadData(context: Context, config: WidgetInstanceConfig): D

    /** Contenu du widget. [LocalSize] permet d'adapter la mise en page au format. */
    @Composable
    abstract fun Content(data: D, config: WidgetInstanceConfig, palette: GlassPalette)

    /** Action au clic sur le fond du widget. Par défaut : ouvre l'écran de la fonctionnalité dans l'app. */
    open fun backgroundAction(context: Context, config: WidgetInstanceConfig): Action? =
        WidgetIntents.openFeatureAction(context, type, config.appWidgetId)

    open suspend fun loadBackground(context: Context, config: WidgetInstanceConfig): Bitmap? =
        ImageLoading.decodeSampled(context, config.style.backgroundImageUri, GlassRenderer.MAX_SIDE_PX)

    /** Permet d'ajuster le style à partir des données (apparence dynamique, couleurs de pochette…). */
    open fun adjustStyle(context: Context, config: WidgetInstanceConfig, data: D): WidgetStyle = config.style

    private class Snapshot<D>(val config: WidgetInstanceConfig, val data: D, val bg: Bitmap?)

    private suspend fun snapshot(context: Context, base: WidgetInstanceConfig): Snapshot<D> {
        val data = loadData(context, base)
        val config = base.copy(style = runCatching { adjustStyle(context, base, data) }.getOrDefault(base.style))
        return Snapshot(config, data, loadBackground(context, config))
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val repo = AppContainer.get(context).widgetConfigs
        val initialConfig = repo.getOrCreate(appWidgetId, type)
        val initial = snapshot(context, initialConfig)
        provideContent {
            // Rechargement pendant une session ouverte : changement de configuration (Room) ou version (GlassRefresh).
            val version = currentState(GlassRefresh.VERSION) ?: 0L
            val observed by remember(appWidgetId) { repo.observe(appWidgetId) }.collectAsState(initialConfig)
            val cfg = observed ?: initialConfig
            val snap by produceState(initial, version, cfg) {
                if (version != 0L || cfg != initialConfig) value = snapshot(context, cfg)
            }
            GlassScaffold(snap.config.style, snap.bg, backgroundAction(context, snap.config)) { palette ->
                Content(snap.data, snap.config, palette)
            }
        }
    }

    /** Rendu hors écran d'accueil pour les aperçus interactifs de l'app. */
    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    suspend fun renderPreview(context: Context, config: WidgetInstanceConfig, size: DpSize): RemoteViews {
        val snap = snapshot(context, config)
        return GlanceRemoteViews().compose(context, size) {
            GlassScaffold(snap.config.style, snap.bg, null) { palette -> Content(snap.data, snap.config, palette) }
        }.remoteViews
    }
}

/** Récepteur de base : nettoie la configuration lorsqu'une instance est retirée de l'écran d'accueil. */
abstract class GlassWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                AppContainer.get(context).widgetConfigs.deleteInstances(appWidgetIds.toList())
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        fun ids(context: Context, cls: Class<*>): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(android.content.ComponentName(context, cls))
    }
}
