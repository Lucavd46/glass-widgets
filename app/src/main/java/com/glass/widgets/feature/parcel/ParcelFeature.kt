package com.glass.widgets.feature.parcel

import com.glass.widgets.core.contracts.FeatureScreen

/** Point d'entrée Parcel Tracker pour l'intégration. */
object ParcelFeature {
    val screen = FeatureScreen { appWidgetId, onBack -> ParcelScreen(appWidgetId, onBack) }
}
