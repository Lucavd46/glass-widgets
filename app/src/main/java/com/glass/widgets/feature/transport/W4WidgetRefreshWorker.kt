package com.glass.widgets.feature.transport

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetType
import java.util.concurrent.TimeUnit

/**
 * Rafraîchit toutes les 15 min (minimum WorkManager) les widgets dont l'affichage dépend de l'heure
 * (prochains passages, prochain cours, briefing JARVIS). S'annule seul quand aucun de ces widgets n'est posé.
 */
class W4WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val types = listOf(WidgetType.SMART_TRANSPORT, WidgetType.SMART_CAMPUS, WidgetType.JARVIS)
        if (types.all { WidgetUpdater.instanceIds(applicationContext, it).isEmpty() }) {
            WorkManager.getInstance(applicationContext).cancelUniqueWork(NAME)
            return Result.success()
        }
        types.forEach { WidgetUpdater.updateType(applicationContext, it) }
        return Result.success()
    }

    companion object {
        private const val NAME = "w4_widget_refresh"
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<W4WidgetRefreshWorker>(15, TimeUnit.MINUTES).build(),
            )
        }
    }
}
