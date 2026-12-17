package com.glass.widgets.studio

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.glass.widgets.core.model.WidgetType

/** Cible du Widget Studio. */
sealed interface StudioTarget {
    /** Instance posée sur l'écran d'accueil. */
    data class Instance(val appWidgetId: Int) : StudioTarget
    /** Configuration enregistrée (« Mes widgets »). */
    data class Saved(val savedConfigId: Long) : StudioTarget
    /** Nouvelle configuration pour un type. */
    data class New(val type: WidgetType) : StudioTarget
}

// STUB — signature figée, implémentée par l'agent Studio & Builder.
@Composable
fun WidgetStudioScreen(target: StudioTarget, onBack: () -> Unit) {
    Text("Widget Studio")
}
