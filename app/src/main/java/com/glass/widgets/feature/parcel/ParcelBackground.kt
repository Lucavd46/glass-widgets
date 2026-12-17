package com.glass.widgets.feature.parcel

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.campus.W4Notify
import java.util.concurrent.TimeUnit

/** Vérifie les colis actifs suivis par l'API La Poste toutes les 3 h (réseau requis). */
class ParcelCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = ParcelRepository.get(applicationContext)
        val active = repo.dao.all().filter { it.active && it.carrierEnum.laPosteApi }
        if (active.isEmpty()) { ParcelScheduler.sync(applicationContext); return Result.success() }
        for (p in active) {
            val report = repo.refresh(p.id)
            if (report.outcome == TrackingOutcome.NoKey || report.outcome == TrackingOutcome.InvalidKey) break
            val updated = report.parcel
            if (report.changed && updated != null) {
                W4Notify.notify(
                    applicationContext, W4Notify.CHANNEL_PARCEL, 50_000 + (p.id % 10_000).toInt(),
                    "${updated.parcelStatus.emoji} ${updated.label}",
                    updated.statusLabel ?: updated.parcelStatus.label,
                    WidgetIntents.openFeature(applicationContext, WidgetType.PARCEL_TRACKER),
                )
            }
        }
        WidgetUpdater.updateType(applicationContext, WidgetType.PARCEL_TRACKER)
        ParcelScheduler.sync(applicationContext)
        return Result.success()
    }
}

object ParcelScheduler {
    private const val NAME = "w4_parcel_check"

    /** Planifie la vérification seulement s'il reste des colis actifs suivis automatiquement. */
    suspend fun sync(context: Context) {
        val wm = WorkManager.getInstance(context)
        if (ParcelRepository.get(context).hasActiveApiParcels()) {
            val req = PeriodicWorkRequestBuilder<ParcelCheckWorker>(3, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        } else wm.cancelUniqueWork(NAME)
    }
}
