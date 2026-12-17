package com.glass.widgets.core.weather

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.Loadable
import java.util.concurrent.TimeUnit

/** Rafraîchit la météo toutes les heures (réseau requis, batterie non faible) puis les widgets qui l'affichent. */
class WeatherWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val result = AppContainer.get(applicationContext).weather.get(maxAgeMs = 50 * 60_000L)
        WidgetUpdater.updateTypes(applicationContext, *WEATHER_WIDGETS)
        return if (result is Loadable.Error) Result.retry() else Result.success()
    }

    companion object {
        val WEATHER_WIDGETS = arrayOf(WidgetType.SMART_CLOCK, WidgetType.JARVIS, WidgetType.DRIPR_DAILY, WidgetType.SNEAKER_ROTATION, WidgetType.NIGHT_MODE, WidgetType.CUSTOM)
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<WeatherWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("weather_refresh", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
