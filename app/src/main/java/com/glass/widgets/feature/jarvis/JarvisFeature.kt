package com.glass.widgets.feature.jarvis

import android.content.Context
import com.glass.widgets.core.contracts.FeatureScreen

/** Point d'entrée JARVIS pour l'intégration (voir docs/notes/NOTES_W4.md). */
object JarvisFeature {
    val screen = FeatureScreen { appWidgetId, onBack -> JarvisScreen(appWidgetId, onBack) }

    /** À appeler au lancement de l'app : (re)planifie le briefing du matin (alarme inexacte, idempotent). */
    fun init(context: Context) {
        runCatching { JarvisAlarms.scheduleBriefing(context.applicationContext) }
    }
}
