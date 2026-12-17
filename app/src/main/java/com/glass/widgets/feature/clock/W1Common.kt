package com.glass.widgets.feature.clock

import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.provideContent
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassScaffold
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.WidgetStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Utilitaires partagés par les widgets de l'agent W1 (horloge, musique, batterie, activité, commandes rapides).
 */

/**
 * Widget GLASS dont le style peut être ajusté à partir des données (apparence dynamique de l'horloge,
 * couleurs extraites de la pochette pour Music Glass). Reprend exactement le flux de [GlassAppWidget.provideGlance]
 * mais remplace les couleurs du style avant le rendu du verre.
 *
 * Limite : [GlassAppWidget.renderPreview] (aperçu dans l'app) n'est pas surchargeable et utilise le style de base.
 */
abstract class StyledGlassWidget<D>(type: WidgetType) : GlassAppWidget<D>(type) {
    /** Style effectivement utilisé pour le verre. Par défaut : style de l'instance. */
    open fun adjustStyle(context: Context, config: WidgetInstanceConfig, data: D): WidgetStyle = config.style

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val base = AppContainer.get(context).widgetConfigs.getOrCreate(appWidgetId, type)
        val data = loadData(context, base)
        val config = base.copy(style = runCatching { adjustStyle(context, base, data) }.getOrDefault(base.style))
        val bg = loadBackground(context, config)
        val action = backgroundAction(context, config)
        provideContent {
            GlassScaffold(config.style, bg, action) { palette -> Content(data, config, palette) }
        }
    }
}

/** Application lançable installée. */
data class AppEntry(val packageName: String, val label: String)

object InstalledApps {
    /** Applications visibles dans le lanceur (requête `<queries>` MAIN/LAUNCHER du manifeste). */
    suspend fun launchable(context: Context): List<AppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)
            .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun label(context: Context, packageName: String): String? = runCatching {
        val pm = context.packageManager
        @Suppress("DEPRECATION") pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrNull()

    fun launchIntent(context: Context, packageName: String?): Intent? =
        packageName?.takeIf { it.isNotBlank() }?.let { context.packageManager.getLaunchIntentForPackage(it) }
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** Opérations sur des couleurs ARGB (Long), sans dépendance Android : testables en JVM pur. */
object ArgbColors {
    fun a(c: Long) = ((c shr 24) and 0xFF).toInt()
    fun r(c: Long) = ((c shr 16) and 0xFF).toInt()
    fun g(c: Long) = ((c shr 8) and 0xFF).toInt()
    fun b(c: Long) = (c and 0xFF).toInt()
    fun argb(a: Int, r: Int, g: Int, b: Int): Long =
        ((a.coerceIn(0, 255).toLong() shl 24) or (r.coerceIn(0, 255).toLong() shl 16) or
            (g.coerceIn(0, 255).toLong() shl 8) or b.coerceIn(0, 255).toLong())

    /** Mélange linéaire : t = 0 → [x], t = 1 → [y]. */
    fun mix(x: Long, y: Long, t: Float): Long {
        val k = t.coerceIn(0f, 1f)
        fun m(p: Int, q: Int) = (p + (q - p) * k).toInt()
        return argb(m(a(x), a(y)), m(r(x), r(y)), m(g(x), g(y)), m(b(x), b(y)))
    }

    fun fromInt(c: Int): Long = c.toLong() and 0xFFFFFFFFL
    fun luminance(c: Long): Float = (0.2126f * r(c) + 0.7152f * g(c) + 0.0722f * b(c)) / 255f
    fun darken(c: Long, factor: Float): Long = mix(c, 0xFF000000, factor)
    fun lighten(c: Long, factor: Float): Long = mix(c, 0xFFFFFFFF, factor)
}
