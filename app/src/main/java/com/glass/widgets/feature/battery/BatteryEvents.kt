package com.glass.widgets.feature.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Rafraîchissement de Battery Hub, sans réveil inutile :
 * - événements branchement/débranchement et connexion/déconnexion Bluetooth (récepteur du manifeste) ;
 * - pendant que le processus vit (service d'écoute actif), récepteur dynamique branchement/débranchement
 *   (filet de sécurité : selon les versions d'Android, ACTION_POWER_* n'est pas toujours livré aux récepteurs du manifeste) ;
 * - WorkManager périodique 30 min **uniquement** s'il existe au moins une instance du widget.
 */
object BatteryEvents {
    private const val WORK = "w1_battery_refresh"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var runtimeReceiver: BroadcastReceiver? = null

    fun hasInstances(context: Context) = WidgetUpdater.instanceIds(context, WidgetType.BATTERY_HUB).isNotEmpty()

    /** Planifie ou annule le rafraîchissement périodique selon l'existence d'instances. */
    fun syncPeriodicWork(context: Context, hasInstances: Boolean = hasInstances(context)) {
        val wm = WorkManager.getInstance(context)
        if (hasInstances) {
            val req = PeriodicWorkRequestBuilder<BatteryRefreshWorker>(30, TimeUnit.MINUTES).build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
        } else {
            wm.cancelUniqueWork(WORK)
        }
    }

    fun registerRuntime(context: Context) {
        if (runtimeReceiver != null || !hasInstances(context)) return
        synchronized(this) {
            if (runtimeReceiver != null) return
            val r = BatteryEventsReceiver()
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
            runCatching { ContextCompat.registerReceiver(context.applicationContext, r, filter, ContextCompat.RECEIVER_NOT_EXPORTED) }
                .onSuccess { runtimeReceiver = r }
        }
    }

    fun refreshWidgets(context: Context) {
        scope.launch { runCatching { WidgetUpdater.updateType(context.applicationContext, WidgetType.BATTERY_HUB) } }
    }
}

/** Branchement/débranchement, connexion/déconnexion d'un accessoire Bluetooth → mise à jour de Battery Hub. */
class BatteryEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                // Laisse le temps au système de publier le nouvel état (charge / niveau de l'accessoire).
                kotlinx.coroutines.delay(1500)
                WidgetUpdater.updateType(context.applicationContext, WidgetType.BATTERY_HUB)
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }
    }
}

private val ACTIONS = setOf(
    Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED,
    "android.bluetooth.device.action.ACL_CONNECTED", "android.bluetooth.device.action.ACL_DISCONNECTED",
)

class BatteryRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!BatteryEvents.hasInstances(applicationContext)) {
            BatteryEvents.syncPeriodicWork(applicationContext, hasInstances = false)
            return Result.success()
        }
        WidgetUpdater.updateType(applicationContext, WidgetType.BATTERY_HUB)
        return Result.success()
    }
}
