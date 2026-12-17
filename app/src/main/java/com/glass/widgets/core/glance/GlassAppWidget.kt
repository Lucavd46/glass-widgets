package com.glass.widgets.core.glance

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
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

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val config = AppContainer.get(context).widgetConfigs.getOrCreate(appWidgetId, type)
        val data = loadData(context, config)
        val bg = loadBackground(context, config)
        val action = backgroundAction(context, config)
        provideContent {
            GlassScaffold(config.style, bg, action) { palette -> Content(data, config, palette) }
        }
    }

    /** Rendu hors écran d'accueil pour les aperçus interactifs de l'app. */
    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    suspend fun renderPreview(context: Context, config: WidgetInstanceConfig, size: DpSize): RemoteViews {
        val data = loadData(context, config)
        val bg = loadBackground(context, config)
        return GlanceRemoteViews().compose(context, size) {
            GlassScaffold(config.style, bg, null) { palette -> Content(data, config, palette) }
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
