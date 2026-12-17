package com.glass.widgets.core.contracts

import androidx.compose.runtime.Composable
import com.glass.widgets.core.model.WidgetType

/*
 * Contrats inter-fonctionnalités. Une fonctionnalité (ex. JARVIS) consomme les données d'une autre
 * (tenues DRIPR, cours, tâches…) uniquement via ces interfaces, branchées dans app/FeatureWiring.kt.
 * Les implémentations par défaut renvoient des listes vides : jamais de données fictives.
 */

data class OutfitSummary(val title: String, val pieces: List<String>, val score: Int, val imagePaths: List<String> = emptyList())
data class UpcomingEvent(val title: String, val startMillis: Long, val endMillis: Long?, val location: String?, val source: String, val url: String? = null)
data class TaskItem(val id: Long, val title: String, val dueMillis: Long?, val priority: Int, val done: Boolean)
data class CourseItem(val title: String, val room: String?, val startMillis: Long, val endMillis: Long, val teacher: String? = null)
data class DepartureItem(val line: String, val stopName: String, val direction: String, val departureMillis: Long, val realtime: Boolean)
data class FavoriteContact(val name: String, val phone: String)

interface OutfitSuggestionSource { suspend fun bestOutfit(): OutfitSummary? }
interface SneakerSource { suspend fun todaysPair(): String? }
interface EventSource { suspend fun upcoming(limit: Int, withinHours: Int): List<UpcomingEvent> }
interface TaskSource { suspend fun priorityTasks(limit: Int): List<TaskItem> }
interface CourseSource { suspend fun nextCourses(limit: Int): List<CourseItem> }
interface TransportSource { suspend fun nextDepartures(limit: Int): List<DepartureItem> }
interface ContactSource { suspend fun favorites(): List<FavoriteContact> }

/** Écran de gestion d'une fonctionnalité (ouvert depuis l'Explorer ou par un clic sur le widget). */
fun interface FeatureScreen {
    @Composable
    fun Screen(appWidgetId: Int?, onBack: () -> Unit)
}

object FeatureRegistry {
    var outfits: OutfitSuggestionSource = object : OutfitSuggestionSource { override suspend fun bestOutfit(): OutfitSummary? = null }
    var sneakers: SneakerSource = object : SneakerSource { override suspend fun todaysPair(): String? = null }
    /** Concerts / soirées (Concert Radar). */
    var concerts: EventSource = object : EventSource { override suspend fun upcoming(limit: Int, withinHours: Int) = emptyList<UpcomingEvent>() }
    /** Sorties (Drop Radar). */
    var drops: EventSource = object : EventSource { override suspend fun upcoming(limit: Int, withinHours: Int) = emptyList<UpcomingEvent>() }
    var tasks: TaskSource = object : TaskSource { override suspend fun priorityTasks(limit: Int) = emptyList<TaskItem>() }
    var courses: CourseSource = object : CourseSource { override suspend fun nextCourses(limit: Int) = emptyList<CourseItem>() }
    var transport: TransportSource = object : TransportSource { override suspend fun nextDepartures(limit: Int) = emptyList<DepartureItem>() }
    var contacts: ContactSource = object : ContactSource { override suspend fun favorites() = emptyList<FavoriteContact>() }

    /** Écrans de gestion par type de widget. */
    val screens: MutableMap<WidgetType, FeatureScreen> = mutableMapOf()
}
