package com.glass.widgets.feature.dripr

import android.content.Context
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.contracts.OutfitSuggestionSource
import com.glass.widgets.core.contracts.OutfitSummary

/** Point d'entrée de la fonctionnalité DRIPR Daily pour l'intégration (FeatureWiring). */
object DriprFeature {
    val screen: FeatureScreen = FeatureScreen { appWidgetId, onBack -> DriprScreen(appWidgetId, onBack) }

    /** Meilleure tenue du jour (occasion courante, météo réelle ou manuelle) ; null si le dressing est incomplet. */
    fun outfits(context: Context): OutfitSuggestionSource = object : OutfitSuggestionSource {
        override suspend fun bestOutfit(): OutfitSummary? = runCatching {
            val d = DriprRepository.get(context).daily()
            val best = d.outfits.firstOrNull() ?: return@runCatching null
            OutfitSummary(
                title = "${d.occasion.emoji} ${d.occasion.label} · ${d.weather.label}",
                pieces = best.outfit.pieces.map { it.name },
                score = Math.round(best.score.total).toInt().coerceIn(0, 10),
                imagePaths = best.outfit.pieces.mapNotNull { it.photoPath },
            )
        }.getOrNull()
    }
}
