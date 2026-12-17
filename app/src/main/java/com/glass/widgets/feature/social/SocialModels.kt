package com.glass.widgets.feature.social

import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.util.AppJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Réseau connu : nom affiché, paquets possibles (variantes régionales / lite), couleur de marque. */
data class KnownSocialApp(val name: String, val packages: List<String>, val brandColor: Long)

/** Catalogue des réseaux détectés automatiquement. Seules les applis réellement installées sont proposées. */
object SocialCatalog {
    val apps: List<KnownSocialApp> = listOf(
        KnownSocialApp("Instagram", listOf("com.instagram.android"), 0xFFE1306C),
        KnownSocialApp("Snapchat", listOf("com.snapchat.android"), 0xFFFFFC00),
        KnownSocialApp("TikTok", listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"), 0xFFFF0050),
        KnownSocialApp("X", listOf("com.twitter.android"), 0xFF14171A),
        KnownSocialApp("WhatsApp", listOf("com.whatsapp", "com.whatsapp.w4b"), 0xFF25D366),
        KnownSocialApp("Telegram", listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"), 0xFF2AABEE),
        KnownSocialApp("Discord", listOf("com.discord"), 0xFF5865F2),
        KnownSocialApp("YouTube", listOf("com.google.android.youtube"), 0xFFFF0000),
        KnownSocialApp("Threads", listOf("com.instagram.barcelona"), 0xFF101010),
        KnownSocialApp("BeReal", listOf("com.bereal.ft"), 0xFF101010),
        KnownSocialApp("Reddit", listOf("com.reddit.frontpage"), 0xFFFF4500),
        KnownSocialApp("Twitch", listOf("tv.twitch.android.app"), 0xFF9146FF),
        KnownSocialApp("Messenger", listOf("com.facebook.orca"), 0xFF0084FF),
        KnownSocialApp("Pinterest", listOf("com.pinterest"), 0xFFE60023),
        KnownSocialApp("Spotify", listOf("com.spotify.music"), 0xFF1DB954),
        KnownSocialApp("Facebook", listOf("com.facebook.katana"), 0xFF1877F2),
        KnownSocialApp("LinkedIn", listOf("com.linkedin.android"), 0xFF0A66C2),
        KnownSocialApp("Signal", listOf("org.thoughtcrime.securesms"), 0xFF3A76F0),
        KnownSocialApp("Bluesky", listOf("xyz.blueskyweb.app"), 0xFF1185FE),
    )

    fun byPackage(pkg: String): KnownSocialApp? = apps.firstOrNull { pkg in it.packages }
}

/** Raccourci d'une instance. [customIcon] : image perso copiée en stockage privé (prioritaire si présente). */
@Serializable
data class SocialEntry(val pkg: String, val label: String, val customIcon: String? = null)

enum class SocialIconMode(val label: String) { REAL("Icône réelle"), GLASS("Verre teinté") }

/** Réglages d'une instance Social Hub (clés préfixées `social.` dans les settings de l'instance). */
data class SocialSettings(
    /** null = jamais configurée → pré-remplissage avec les réseaux détectés. */
    val entries: List<SocialEntry>?,
    val iconMode: SocialIconMode = SocialIconMode.REAL,
    val showLabels: Boolean = false,
    /** Applis retirées car désinstallées (signalées à l'utilisateur). */
    val removed: List<String> = emptyList(),
) {
    fun toMap(): Map<String, String> = mapOf(
        KEY_ENTRIES to AppJson.encodeToString(entries ?: emptyList()),
        KEY_ICON_MODE to iconMode.name,
        KEY_LABELS to showLabels.toString(),
        KEY_REMOVED to AppJson.encodeToString(removed),
    )

    companion object {
        const val KEY_ENTRIES = "social.entries"
        const val KEY_ICON_MODE = "social.iconMode"
        const val KEY_LABELS = "social.showLabels"
        const val KEY_REMOVED = "social.removed"

        fun from(map: Map<String, String>) = SocialSettings(
            entries = map[KEY_ENTRIES]?.let { runCatching { AppJson.decodeFromString<List<SocialEntry>>(it) }.getOrNull() },
            iconMode = map[KEY_ICON_MODE]?.let { v -> SocialIconMode.entries.firstOrNull { it.name == v } } ?: SocialIconMode.REAL,
            showLabels = map[KEY_LABELS]?.toBooleanStrictOrNull() ?: false,
            removed = map[KEY_REMOVED]?.let { runCatching { AppJson.decodeFromString<List<String>>(it) }.getOrNull() } ?: emptyList(),
        )
    }
}

data class SocialGrid(val cols: Int, val rows: Int) {
    val capacity: Int get() = cols * rows
}

/** Logique pure du Social Hub (testable sans Android). */
object SocialLogic {
    /** Réseaux du catalogue réellement installés (un seul paquet retenu par réseau, dans l'ordre du catalogue). */
    fun detect(installed: Set<String>): List<SocialEntry> = SocialCatalog.apps.mapNotNull { app ->
        app.packages.firstOrNull { it in installed }?.let { SocialEntry(it, app.name) }
    }

    /** Sépare les raccourcis encore installés de ceux dont l'appli a disparu. */
    fun prune(entries: List<SocialEntry>, isLaunchable: (String) -> Boolean): Pair<List<SocialEntry>, List<SocialEntry>> =
        entries.partition { isLaunchable(it.pkg) }

    /** Déplace l'élément [pkg] de [delta] positions (bornes respectées ; inconnu → liste inchangée). */
    fun move(entries: List<SocialEntry>, pkg: String, delta: Int): List<SocialEntry> {
        val i = entries.indexOfFirst { it.pkg == pkg }
        if (i < 0) return entries
        val j = (i + delta).coerceIn(0, entries.lastIndex)
        if (i == j) return entries
        val list = entries.toMutableList()
        val e = list.removeAt(i)
        list.add(j, e)
        return list
    }

    fun add(entries: List<SocialEntry>, entry: SocialEntry): List<SocialEntry> =
        if (entries.any { it.pkg == entry.pkg }) entries else entries + entry

    /** Grille selon le format ; une rangée de moins quand les libellés sont affichés sur les grands formats. */
    fun grid(size: WidgetSizeClass, showLabels: Boolean): SocialGrid = when (size) {
        WidgetSizeClass.S1x1 -> SocialGrid(1, 1)
        WidgetSizeClass.S2x1 -> SocialGrid(if (showLabels) 3 else 4, 1)
        WidgetSizeClass.S4x1 -> SocialGrid(if (showLabels) 5 else 6, 1)
        WidgetSizeClass.S2x2 -> SocialGrid(3, if (showLabels) 2 else 3)
        WidgetSizeClass.S4x2 -> SocialGrid(if (showLabels) 5 else 6, 2)
        WidgetSizeClass.S4x4 -> SocialGrid(5, if (showLabels) 4 else 5)
    }

    /** Raccourcis visibles ; si tout ne tient pas, la dernière case devient « +N » (ouvre l'app). */
    fun visible(entries: List<SocialEntry>, grid: SocialGrid): Pair<List<SocialEntry>, Int> =
        if (entries.size <= grid.capacity) entries to 0
        else entries.take(grid.capacity - 1) to (entries.size - (grid.capacity - 1))

    /** Lettre de repli pour l'icône verre (appli sans icône monochrome). */
    fun initial(label: String): String = label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
}
