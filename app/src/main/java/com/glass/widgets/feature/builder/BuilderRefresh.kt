package com.glass.widgets.feature.builder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetType
import java.util.concurrent.TimeUnit

/**
 * Rafraîchissement périodique (30 min) des widgets personnalisés, planifié UNIQUEMENT si au moins une instance
 * posée affiche un élément dynamique (météo, batterie, événement, progression, compte à rebours).
 * L'horloge n'en a pas besoin (TextClock), les compteurs manuels sont mis à jour à chaque appui.
 */
class BuilderRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!BuilderRefresh.needsRefresh(applicationContext)) {
            BuilderRefresh.cancel(applicationContext)
            return Result.success()
        }
        runCatching { WidgetUpdater.updateType(applicationContext, WidgetType.CUSTOM) }
        return Result.success()
    }
}

object BuilderRefresh {
    const val WORK_NAME = "studio_builder_refresh"

    /** Vrai si une instance posée (encore présente sur l'écran d'accueil) utilise une composition dynamique. */
    suspend fun needsRefresh(context: Context): Boolean = runCatching {
        val placed = WidgetUpdater.instanceIds(context, WidgetType.CUSTOM).toSet()
        if (placed.isEmpty()) return false
        val repo = BuilderFeature.repository(context)
        AppContainer.get(context).widgetConfigs.instancesOf(WidgetType.CUSTOM)
            .filter { it.appWidgetId in placed }
            .mapNotNull { it.builderLayoutId }
            .distinct()
            .any { repo.get(it)?.layout?.hasDynamicContent == true }
    }.getOrDefault(false)

    /** Planifie ou annule le travail périodique selon les compositions affichées. */
    suspend fun sync(context: Context) {
        if (needsRefresh(context)) {
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME, ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<BuilderRefreshWorker>(30, TimeUnit.MINUTES).build(),
                )
            }
        } else cancel(context)
    }

    fun cancel(context: Context) {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME) }
    }

    /** Met à jour immédiatement toutes les instances qui affichent [layoutId]. */
    suspend fun refreshLayout(context: Context, layoutId: Long) {
        val ids = runCatching { BuilderFeature.repository(context).instancesUsing(layoutId) }.getOrDefault(emptyList())
        ids.forEach { runCatching { WidgetUpdater.updateInstance(context, it) } }
        sync(context)
    }
}
