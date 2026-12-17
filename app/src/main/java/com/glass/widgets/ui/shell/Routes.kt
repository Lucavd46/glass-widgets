package com.glass.widgets.ui.shell

import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.model.WidgetType

/** Onglets de la barre basse. */
enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Accueil", Icons.Filled.Home),
    EXPLORE("explore", "Explorer", Icons.Filled.Explore),
    CREATE("create", "Créer", Icons.Filled.AddCircle),
    MINE("mine", "Mes widgets", Icons.Filled.Dashboard),
    SETTINGS("settings", "Paramètres", Icons.Filled.Settings),
}

/** Routes de navigation (onglets + écrans secondaires plein écran). */
object Routes {
    const val STUDIO_NEW = "studio/new/{type}"
    const val STUDIO_INSTANCE = "studio/instance/{id}"
    const val STUDIO_SAVED = "studio/saved/{id}"
    const val BUILDER = "builder/{id}"
    const val FEATURE = "feature/{type}/{widgetId}"
    const val PERMISSIONS = "permissions"
    const val WEATHER = "weather"
    const val PRIVACY = "privacy"

    fun studioNew(type: WidgetType) = "studio/new/${type.id}"
    fun studioInstance(appWidgetId: Int) = "studio/instance/$appWidgetId"
    fun studioSaved(id: Long) = "studio/saved/$id"
    /** [id] null → nouvelle composition. */
    fun builder(id: Long?) = "builder/${id ?: -1L}"
    /** [appWidgetId] null → écran ouvert depuis l'app (pas depuis une instance). */
    fun feature(type: WidgetType, appWidgetId: Int? = null) = "feature/${type.id}/${appWidgetId ?: -1}"

    val tabRoutes: Set<String> = Tab.entries.map { it.route }.toSet()
}

/** Lien profond reçu par l'activité (clic sur un widget). */
sealed interface DeepLink {
    data class Feature(val type: WidgetType, val appWidgetId: Int?) : DeepLink
    data class Studio(val appWidgetId: Int) : DeepLink

    val route: String
        get() = when (this) {
            is Feature -> Routes.feature(type, appWidgetId)
            is Studio -> Routes.studioInstance(appWidgetId)
        }

    companion object {
        /** Analyse les extras de [WidgetIntents]. Retourne null si l'intent ne demande rien de particulier. */
        fun from(intent: Intent?): DeepLink? {
            if (intent == null) return null
            val widgetId = intent.getIntExtra(WidgetIntents.EXTRA_APP_WIDGET_ID, -1).takeIf { it > 0 }
            if (intent.getBooleanExtra(WidgetIntents.EXTRA_OPEN_STUDIO, false)) {
                return widgetId?.let { Studio(it) }
            }
            val typeId = intent.getStringExtra(WidgetIntents.EXTRA_OPEN_FEATURE) ?: return null
            val type = WidgetType.fromId(typeId) ?: return null
            return Feature(type, widgetId)
        }
    }
}
