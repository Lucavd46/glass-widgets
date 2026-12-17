package com.glass.widgets.feature.campus

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
import com.glass.widgets.core.util.TimeFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** Rafraîchissement quotidien des abonnements ICS (réseau requis). */
class CampusSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = CampusRepository.get(applicationContext)
        val results = repo.syncAll()
        WidgetUpdater.updateType(applicationContext, WidgetType.SMART_CAMPUS)
        // Échec réseau : le cache est conservé ; on retente plus tard sans boucler.
        return if (results.any { it is SyncResult.Failure } && runAttemptCount < 2) Result.retry() else Result.success()
    }

    companion object {
        private const val NAME = "w4_campus_sync"
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<CampusSyncWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
        fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(NAME) }
    }
}

/** Rappels de devoirs/examens : alarmes inexactes (pas de permission SCHEDULE_EXACT_ALARM). */
object CampusReminders {
    private const val ACTION = "com.glass.widgets.w4.CAMPUS_REMINDER"
    private const val EXTRA_ID = "task_id"

    fun triggerAt(task: CampusTaskEntity): Long? =
        task.remindMinutesBefore?.let { task.dueMillis - it * 60_000L }

    private fun pending(context: Context, id: Long, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context, (id % Int.MAX_VALUE).toInt() + 40_000,
            Intent(context, CampusReminderReceiver::class.java).setAction(ACTION).putExtra(EXTRA_ID, id),
            flags or PendingIntent.FLAG_IMMUTABLE,
        )

    fun schedule(context: Context, task: CampusTaskEntity, now: Long) {
        cancel(context, task.id)
        val at = triggerAt(task) ?: return
        if (task.done || at <= now) return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context, task.id, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun cancel(context: Context, id: Long) {
        val pi = pending(context, id, PendingIntent.FLAG_NO_CREATE) ?: return
        context.getSystemService(AlarmManager::class.java)?.cancel(pi)
        pi.cancel()
    }

    /** Replanifie tous les rappels (démarrage du téléphone). */
    suspend fun rescheduleAll(context: Context) {
        val now = System.currentTimeMillis()
        CampusDatabase.get(context).dao().openTasks().forEach { schedule(context, it, now) }
    }

    fun handle(context: Context, intent: Intent, done: () -> Unit) {
        val id = intent.getLongExtra(EXTRA_ID, -1)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val task = CampusDatabase.get(context).dao().task(id)
                if (task != null && !task.done) {
                    val what = if (task.isExam) "Examen" else "Devoir"
                    W4Notify.notify(
                        context, W4Notify.CHANNEL_CAMPUS, 40_000 + (id % 10_000).toInt(),
                        "$what : ${task.title}",
                        "Échéance ${TimeFormat.dayDate(task.dueMillis)} à ${TimeFormat.hm(task.dueMillis)}" + (task.course?.let { " · $it" } ?: ""),
                        WidgetIntents.openFeature(context, WidgetType.SMART_CAMPUS),
                    )
                }
            } finally { done() }
        }
    }
}

class CampusReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CampusReminders.handle(context.applicationContext, intent) { pending.finish() }
    }
}
