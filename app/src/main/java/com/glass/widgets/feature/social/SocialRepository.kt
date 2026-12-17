package com.glass.widgets.feature.social

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.ImageLoading
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class InstalledApp(val pkg: String, val label: String)

/** Accès aux applis installées — remplaçable dans les tests (ou piloté par ShadowPackageManager). */
interface AppResolver {
    /** Applis lançables (MAIN/LAUNCHER, visibles grâce à `<queries>`), triées par nom. */
    fun launchableApps(): List<InstalledApp>
    fun launchIntent(pkg: String): Intent?
    fun isLaunchable(pkg: String): Boolean = launchIntent(pkg) != null
    fun icon(pkg: String): Drawable?
    fun label(pkg: String): String?
}

class PackageManagerResolver(private val context: Context) : AppResolver {
    private val pm: PackageManager get() = context.packageManager

    override fun launchableApps(): List<InstalledApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
            .mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                InstalledApp(pkg, ri.loadLabel(pm)?.toString()?.ifBlank { null } ?: pkg)
            }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    override fun launchIntent(pkg: String): Intent? =
        runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    /** Icône de l'appli ; à défaut (icône illisible), icône système par défaut. */
    override fun icon(pkg: String): Drawable? =
        runCatching { pm.getApplicationIcon(pkg) }.getOrNull() ?: runCatching { pm.defaultActivityIcon }.getOrNull()

    override fun label(pkg: String): String? =
        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
}

/** État résolu d'une instance : raccourcis encore installés + applis retirées (à signaler). */
data class SocialState(val settings: SocialSettings, val entries: List<SocialEntry>, val removed: List<String>)

/**
 * Raccourcis par instance (stockés dans la config d'instance du socle).
 * - Première lecture : pré-remplissage avec les réseaux du catalogue réellement installés.
 * - Chaque lecture : les applis désinstallées sont retirées, leur image perso supprimée, et leur nom conservé
 *   dans `social.removed` pour être signalé (widget + écran) jusqu'à ce que l'utilisateur l'efface.
 */
class SocialRepository(
    private val configs: WidgetConfigRepository,
    private val resolver: AppResolver,
    private val deleteFile: (String) -> Unit = ImageLoading::deletePrivate,
    private val onChanged: suspend (appWidgetId: Int) -> Unit = {},
) {
    private val mutex = Mutex()

    private suspend fun read(id: Int) = SocialSettings.from(configs.getOrCreate(id, WidgetType.SOCIAL_HUB).settings)
    private suspend fun write(id: Int, s: SocialSettings) = configs.updateSettings(id, WidgetType.SOCIAL_HUB, s.toMap())

    /** Résolution sans écriture (aperçus de l'app : instance fictive jamais enregistrée). */
    fun resolve(s: SocialSettings): SocialState {
        val base = s.entries ?: SocialLogic.detect(resolver.launchableApps().map { it.pkg }.toSet())
        val (kept, gone) = SocialLogic.prune(base) { resolver.isLaunchable(it) }
        val removed = (s.removed + gone.map { it.label }).distinct()
        return SocialState(s.copy(entries = kept, removed = removed), kept, removed)
    }

    /** État d'une instance posée ; persiste la détection initiale et le retrait des applis désinstallées. */
    suspend fun state(appWidgetId: Int): SocialState = mutex.withLock {
        val s = read(appWidgetId)
        val r = resolve(s)
        val goneIcons = (s.entries ?: emptyList()).filter { e -> r.entries.none { it.pkg == e.pkg } }.mapNotNull { it.customIcon }
        if (r.settings != s) write(appWidgetId, r.settings)
        goneIcons.forEach(deleteFile)
        r
    }

    private suspend fun edit(appWidgetId: Int, f: (SocialSettings) -> SocialSettings) {
        mutex.withLock {
            val s = read(appWidgetId)
            val n = f(s.copy(entries = s.entries ?: emptyList()))
            write(appWidgetId, n)
        }
        onChanged(appWidgetId)
    }

    /** Ajoute une appli installée (refusée si elle n'est pas lançable). */
    suspend fun add(appWidgetId: Int, pkg: String, label: String? = null): Boolean {
        if (!resolver.isLaunchable(pkg)) return false
        // Instance jamais configurée : on fige d'abord la détection pour ne pas la perdre.
        if (read(appWidgetId).entries == null) state(appWidgetId)
        val name = label ?: SocialCatalog.byPackage(pkg)?.name ?: resolver.label(pkg) ?: pkg
        edit(appWidgetId) { it.copy(entries = SocialLogic.add(it.entries!!, SocialEntry(pkg, name))) }
        return true
    }

    suspend fun remove(appWidgetId: Int, pkg: String) {
        var icon: String? = null
        edit(appWidgetId) { s ->
            icon = s.entries!!.firstOrNull { it.pkg == pkg }?.customIcon
            s.copy(entries = s.entries.filterNot { it.pkg == pkg })
        }
        icon?.let(deleteFile)
    }

    suspend fun move(appWidgetId: Int, pkg: String, delta: Int) =
        edit(appWidgetId) { it.copy(entries = SocialLogic.move(it.entries!!, pkg, delta)) }

    suspend fun setIconMode(appWidgetId: Int, mode: SocialIconMode) = edit(appWidgetId) { it.copy(iconMode = mode) }
    suspend fun setShowLabels(appWidgetId: Int, show: Boolean) = edit(appWidgetId) { it.copy(showLabels = show) }
    suspend fun clearRemoved(appWidgetId: Int) = edit(appWidgetId) { it.copy(removed = emptyList()) }

    /** Remplace (ou retire si null) l'image perso d'un raccourci ; l'ancienne copie privée est supprimée. */
    suspend fun setCustomIcon(appWidgetId: Int, pkg: String, path: String?) {
        var old: String? = null
        edit(appWidgetId) { s ->
            s.copy(entries = s.entries!!.map { e ->
                if (e.pkg == pkg) { old = e.customIcon; e.copy(customIcon = path) } else e
            })
        }
        old?.takeIf { it != path }?.let(deleteFile)
    }

    companion object {
        const val ICON_FOLDER = "w2_social"

        @Volatile private var instance: SocialRepository? = null
        fun get(context: Context): SocialRepository = instance ?: synchronized(this) {
            val app = context.applicationContext
            instance ?: SocialRepository(AppContainer.get(app).widgetConfigs, PackageManagerResolver(app), onChanged = { id ->
                SocialHubWidget.refresh(app, id)
            }).also { instance = it }
        }

        fun importIcon(context: Context, uri: Uri): String? = ImageLoading.importToPrivateStorage(context, uri, ICON_FOLDER, maxSide = 256)
    }
}
