package com.glass.widgets.feature.transport

import android.content.Context
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.contracts.TransportSource

/** Point d'entrée Smart Transport pour l'intégration. */
object TransportFeature {
    fun source(context: Context): TransportSource = TransportRepository.get(context)
    val screen = FeatureScreen { appWidgetId, onBack -> TransportScreen(appWidgetId, onBack) }
}
