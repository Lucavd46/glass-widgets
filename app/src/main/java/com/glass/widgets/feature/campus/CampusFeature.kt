package com.glass.widgets.feature.campus

import android.content.Context
import com.glass.widgets.core.contracts.CourseSource
import com.glass.widgets.core.contracts.FeatureScreen

/** Point d'entrée Smart Campus pour l'intégration (voir docs/notes/NOTES_W4.md). */
object CampusFeature {
    /** Prochains cours (ICS importés + agendas Android choisis). */
    fun courses(context: Context): CourseSource = CampusRepository.get(context)

    val screen = FeatureScreen { appWidgetId, onBack -> CampusScreen(appWidgetId, onBack) }
}
