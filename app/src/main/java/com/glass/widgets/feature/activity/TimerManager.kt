package com.glass.widgets.feature.activity

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.model.WidgetType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Minuteur de Dynamic Activity.
 * - Le compte à rebours est affiché par un `Chronometer` (widget et bulle) : aucun réveil pendant le décompte.
 * - La fin est planifiée par une alarme **inexacte** (aucune permission d'alarme exacte) puis notifiée.
 */
object TimerManager {
    const val CHANNEL = "w1_timer"
    private const val NOTIF_ID = 4101
    private const val REQ_ALARM = 4102

    fun start(context: Context, minutes: Int, now: Long = System.currentTimeMillis()): TimerState {
        val duration = minutes.coerceIn(1, 180) * 60_000L
        val state = TimerState(now + duration, duration)
        ActivityStore.get(context).timer = state
        schedule(context, state, now)
        return state
    }

    fun cancel(context: Context) {
        ActivityStore.get(context).timer = null
        alarmManager(context)?.cancel(alarmIntent(context))
    }

    /** Replanifie après redémarrage ; signale la fin si elle est passée pendant l'arrêt. */
    fun restore(context: Context, now: Long = System.currentTimeMillis()) {
        val t = ActivityStore.get(context).timer ?: return
        if (t.isRunning(now)) schedule(context, t, now) else finish(context)
    }

    private fun schedule(context: Context, state: TimerState, now: Long) {
        val am = alarmManager(context) ?: return
        val pi = alarmIntent(context)
        when (ActivityLogic.alarmStrategy(state.endAtMillis - now)) {
            AlarmStrategy.ALLOW_WHILE_IDLE -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, state.endAtMillis, pi)
            AlarmStrategy.WINDOW -> am.setWindow(AlarmManager.RTC_WAKEUP, state.endAtMillis, 10 * 60_000L, pi)
        }
    }

    /** Fin du minuteur : efface l'état, notifie (si autorisé), met à jour le widget. */
    fun finish(context: Context) {
        val t = ActivityStore.get(context).timer
        ActivityStore.get(context).timer = null
        if (t != null) notifyDone(context, t)
    }

    private fun notifyDone(context: Context, t: TimerState) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) return // fonctionnalité dégradée : le widget repasse simplement à l'état inactif
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, 0, WidgetIntents.openFeature(context, WidgetType.DYNAMIC_ACTIVITY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Minuteur terminé")
            .setContentText("${t.durationMs / 60_000} min écoulées")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_ID, n) }
    }

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Minuteur Dynamic Activity", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Fin des minuteurs lancés depuis le widget Dynamic Activity"
            })
        }
    }

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQ_ALARM, Intent(context, TimerAlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun refreshWidgetsAsync(context: Context, pending: BroadcastReceiver.PendingResult? = null) {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try { WidgetUpdater.updateType(context.applicationContext, WidgetType.DYNAMIC_ACTIVITY) } catch (_: Throwable) {}
            finally { pending?.finish() }
        }
    }
}

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TimerManager.finish(context)
        TimerManager.refreshWidgetsAsync(context, goAsync())
    }
}

/** Redémarrage : replanifie le minuteur et relance la bulle si l'utilisateur l'avait activée (et l'autorise toujours). */
class ActivityBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        TimerManager.restore(context)
        runCatching { BubbleService.start(context) }
        TimerManager.refreshWidgetsAsync(context, goAsync())
    }
}
