package com.glass.widgets.core.model

/** Formats de widgets pris en charge (colonnes × lignes). */
enum class WidgetSizeClass(val cols: Int, val rows: Int, val label: String) {
    S1x1(1, 1, "1 × 1"),
    S2x1(2, 1, "2 × 1"),
    S2x2(2, 2, "2 × 2"),
    S4x1(4, 1, "4 × 1"),
    S4x2(4, 2, "4 × 2"),
    S4x4(4, 4, "4 × 4");
}

enum class WidgetCategory(val label: String) {
    ESSENTIELS("Essentiels"),
    MEDIA("Multimédia"),
    STYLE("Style & DRIPR"),
    ORGANISATION("Organisation"),
    SORTIES("Sorties"),
    CONTROLES("Contrôles"),
    PERSO("Personnalisé"),
}

/**
 * Catalogue de tous les widgets de l'application.
 * [id] est stable : il est stocké en base pour chaque instance — ne jamais le renommer.
 */
enum class WidgetType(
    val id: String,
    val title: String,
    val description: String,
    val category: WidgetCategory,
    val sizes: Set<WidgetSizeClass>,
    val keywords: List<String> = emptyList(),
) {
    SMART_CLOCK("smart_clock", "Smart Clock", "Grande horloge, date, météo et prévisions", WidgetCategory.ESSENTIELS,
        setOf(WidgetSizeClass.S2x1, WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S4x2, WidgetSizeClass.S4x4), listOf("heure", "météo")),
    MUSIC_GLASS("music_glass", "Music Glass", "Pochette, titre et contrôles du lecteur en cours", WidgetCategory.MEDIA,
        setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S4x2), listOf("musique", "spotify", "lecture")),
    MEMORIES("memories", "Memories", "Vos photos en rotation automatique", WidgetCategory.MEDIA,
        setOf(WidgetSizeClass.S1x1, WidgetSizeClass.S2x2, WidgetSizeClass.S4x2, WidgetSizeClass.S4x4), listOf("photos", "album")),
    BATTERY_HUB("battery_hub", "Battery Hub", "Batterie du téléphone et des accessoires Bluetooth", WidgetCategory.ESSENTIELS,
        setOf(WidgetSizeClass.S1x1, WidgetSizeClass.S2x1, WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S4x2), listOf("batterie", "bluetooth")),
    DRIPR_DAILY("dripr_daily", "DRIPR Daily", "Générateur de tenues streetwear du jour", WidgetCategory.STYLE,
        setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x2, WidgetSizeClass.S4x4), listOf("tenue", "outfit", "dressing")),
    CONCERT_RADAR("concert_radar", "Concert Radar", "Concerts et soirées avec compte à rebours", WidgetCategory.SORTIES,
        setOf(WidgetSizeClass.S2x1, WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S4x2), listOf("concert", "soirée")),
    PARCEL_TRACKER("parcel_tracker", "Parcel Tracker", "Suivi de vos colis", WidgetCategory.ORGANISATION,
        setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S4x2), listOf("colis", "livraison")),
    JARVIS("jarvis", "JARVIS", "Assistant personnel et briefing du jour", WidgetCategory.ORGANISATION,
        setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x2, WidgetSizeClass.S4x4), listOf("assistant", "agenda")),
    SMART_CAMPUS("smart_campus", "Smart Campus", "Prochain cours, salle et devoirs", WidgetCategory.ORGANISATION,
        setOf(WidgetSizeClass.S2x1, WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S4x2), listOf("cours", "université", "edt")),
    QUICK_CONTROL("quick_control", "Quick Control", "Grandes commandes rapides accessibles", WidgetCategory.CONTROLES,
        setOf(WidgetSizeClass.S2x1, WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S4x2), listOf("lampe", "wifi", "raccourcis")),
    DYNAMIC_ACTIVITY("dynamic_activity", "Dynamic Activity", "Capsule d'activités en cours", WidgetCategory.MEDIA,
        setOf(WidgetSizeClass.S4x1, WidgetSizeClass.S4x2), listOf("capsule", "minuteur")),
    SNEAKER_ROTATION("sneaker_rotation", "Sneaker Rotation", "La paire du jour dans votre collection", WidgetCategory.STYLE,
        setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x2), listOf("sneakers", "chaussures")),
    SOCIAL_HUB("social_hub", "Social Hub", "Raccourcis vers vos réseaux sociaux", WidgetCategory.CONTROLES,
        setOf(WidgetSizeClass.S2x1, WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S4x2), listOf("instagram", "snapchat", "tiktok")),
    NIGHT_MODE("night_mode", "Night Mode", "Votre soirée : musique, événements, retour", WidgetCategory.SORTIES,
        setOf(WidgetSizeClass.S4x2, WidgetSizeClass.S4x4), listOf("soirée", "retour")),
    SMART_TRANSPORT("smart_transport", "Smart Transport", "Prochains bus et trams (Stan Nancy)", WidgetCategory.ORGANISATION,
        setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S4x2), listOf("bus", "tram", "stan")),
    FOCUS("focus", "Focus", "Pomodoro, chronomètre et tâches", WidgetCategory.ORGANISATION,
        setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x2), listOf("pomodoro", "concentration")),
    DROP_RADAR("drop_radar", "Drop Radar", "Sorties sneakers et streetwear", WidgetCategory.STYLE,
        setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x1, WidgetSizeClass.S4x2), listOf("drop", "release")),
    DAY_PROGRESS("day_progress", "Day Progress", "Progression de la journée et de la semaine", WidgetCategory.ESSENTIELS,
        setOf(WidgetSizeClass.S1x1, WidgetSizeClass.S2x1, WidgetSizeClass.S2x2, WidgetSizeClass.S4x1), listOf("progression", "objectifs")),
    CUSTOM("custom", "Widget personnalisé", "Créé avec le Widget Builder", WidgetCategory.PERSO,
        WidgetSizeClass.entries.toSet(), listOf("builder", "créer"));

    companion object {
        fun fromId(id: String): WidgetType? = entries.firstOrNull { it.id == id }
        val catalog: List<WidgetType> get() = entries.filter { it != CUSTOM }
    }
}
