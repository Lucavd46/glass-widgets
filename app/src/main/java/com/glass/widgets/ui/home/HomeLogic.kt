package com.glass.widgets.ui.home

import com.glass.widgets.core.model.WidgetType

/** Action déclenchée par une recommandation de l'accueil. */
sealed interface RecAction {
    data object WeatherSetup : RecAction
    data object Permissions : RecAction
    data object Explore : RecAction
    data class Pin(val type: WidgetType) : RecAction
}

data class Recommendation(val id: String, val title: String, val message: String, val actionLabel: String, val action: RecAction)

/** Entrées réelles utilisées pour construire les recommandations. */
data class HomeInputs(
    val hour: Int,
    val weatherConfigured: Boolean,
    val missingPermissions: Int,
    val favorites: Set<String>,
    val placedTypes: Set<WidgetType>,
)

/** Logique pure de l'accueil (testée). */
object HomeLogic {
    fun greeting(hour: Int): String = when (hour) {
        in 5..11 -> "Bonjour"
        in 12..17 -> "Bon après-midi"
        in 18..22 -> "Bonsoir"
        else -> "Bonne nuit"
    }

    /** Widget conseillé selon le moment de la journée. */
    fun timeSuggestion(hour: Int): Pair<WidgetType, String> = when (hour) {
        in 5..10 -> WidgetType.DAY_PROGRESS to "Bien démarrer la journée : suivez votre progression d'un coup d'œil."
        in 11..17 -> WidgetType.FOCUS to "Besoin de vous concentrer ? Lancez un Pomodoro depuis l'écran d'accueil."
        else -> WidgetType.NIGHT_MODE to "Pour la soirée : musique, événements et retour réunis dans un seul widget."
    }

    fun recommendations(i: HomeInputs): List<Recommendation> = buildList {
        if (!i.weatherConfigured) add(
            Recommendation("weather", "Météo non configurée", "Choisissez votre ville pour afficher la météo dans Smart Clock, JARVIS et DRIPR.",
                "Choisir ma ville", RecAction.WeatherSetup)
        )
        if (i.placedTypes.isEmpty()) add(
            Recommendation("first", "Posez votre premier widget", "Parcourez le catalogue et ajoutez un widget à votre écran d'accueil en un geste.",
                "Explorer", RecAction.Explore)
        )
        if (i.missingPermissions > 0) add(
            Recommendation("perms",
                if (i.missingPermissions == 1) "1 autorisation utile manquante" else "${i.missingPermissions} autorisations utiles manquantes",
                "Certains widgets fonctionnent en mode réduit. Chaque autorisation est expliquée et reste facultative.",
                "Voir les autorisations", RecAction.Permissions)
        )
        val favNotPlaced = WidgetType.catalog.filter { it.id in i.favorites && it !in i.placedTypes }
        favNotPlaced.take(3).forEach { t ->
            add(Recommendation("fav_${t.id}", "${t.title} est dans vos favoris", "Il n'est pas encore sur votre écran d'accueil.", "Ajouter", RecAction.Pin(t)))
        }
        val (suggested, why) = timeSuggestion(i.hour)
        if (suggested !in i.placedTypes && favNotPlaced.none { it == suggested }) {
            add(Recommendation("time_${suggested.id}", suggested.title, why, "Ajouter", RecAction.Pin(suggested)))
        }
    }
}
