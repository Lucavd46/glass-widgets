package com.glass.widgets.feature.jarvis

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.campus.CampusReminders
import com.glass.widgets.feature.campus.W4Notify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Alarmes JARVIS : briefing quotidien + rappels. Inexactes (setAndAllowWhileIdle), replanifiées au démarrage. */
object JarvisAlarms {
    const val ACTION_BRIEFING = "com.glass.widgets.w4.JARVIS_BRIEFING"
    const val ACTION_REMINDER = "com.glass.widgets.w4.JARVIS_REMINDER"
    const val EXTRA_ID = "reminder_id"
    private const val BRIEFING_RC = 60_000

    /** Prochain déclenchement à HH:MM (aujourd'hui si encore à venir, sinon demain). */
    fun nextBriefing(now: Long, hour: Int, minute: Int, zone: ZoneId = ZoneId.systemDefault()): Long {
        val n = Instant.ofEpochMilli(now).atZone(zone)
        var t = ZonedDateTime.of(n.toLocalDate(), LocalTime.of(hour, minute), zone)
        if (!t.isAfter(n)) t = t.plusDays(1)
        return t.toInstant().toEpochMilli()
    }

    private fun briefingIntent(context: Context, flags: Int) = PendingIntent.getBroadcast(
        context, BRIEFING_RC, Intent(context, JarvisAlarmReceiver::class.java).setAction(ACTION_BRIEFING), flags or PendingIntent.FLAG_IMMUTABLE,
    )

    fun scheduleBriefing(context: Context) {
        val s = JarvisSettings(context)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        if (!s.briefingEnabled) {
            briefingIntent(context, PendingIntent.FLAG_NO_CREATE)?.let { am.cancel(it); it.cancel() }
            return
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextBriefing(System.currentTimeMillis(), s.briefingHour, s.briefingMinute),
            briefingIntent(context, PendingIntent.FLAG_UPDATE_CURRENT)!!)
    }

    private fun reminderIntent(context: Context, id: Long, flags: Int) = PendingIntent.getBroadcast(
        context, 61_000 + (id % 100_000).toInt(),
        Intent(context, JarvisAlarmReceiver::class.java).setAction(ACTION_REMINDER).putExtra(EXTRA_ID, id), flags or PendingIntent.FLAG_IMMUTABLE,
    )

    fun scheduleReminder(context: Context, r: ReminderEntity) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        cancelReminder(context, r.id)
        val due = r.dueMillis ?: return
        if (r.done || r.notified || due <= System.currentTimeMillis()) return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, reminderIntent(context, r.id, PendingIntent.FLAG_UPDATE_CURRENT)!!)
    }

    fun cancelReminder(context: Context, id: Long) {
        reminderIntent(context, id, PendingIntent.FLAG_NO_CREATE)?.let { context.getSystemService(AlarmManager::class.java)?.cancel(it); it.cancel() }
    }

    suspend fun rescheduleAll(context: Context) {
        scheduleBriefing(context)
        val now = System.currentTimeMillis()
        val dao = JarvisDatabase.get(context).dao()
        dao.openReminders().forEach { r ->
            val due = r.dueMillis
            if (due != null && due <= now && !r.notified) notifyReminder(context, r) // manqué pendant l'extinction
            else scheduleReminder(context, r)
        }
    }

    suspend fun notifyReminder(context: Context, r: ReminderEntity) {
        W4Notify.notify(context, W4Notify.CHANNEL_JARVIS_REMINDERS, 61_000 + (r.id % 100_000).toInt(), "🔔 Rappel", r.text,
            WidgetIntents.openFeature(context, WidgetType.JARVIS))
        JarvisDatabase.get(context).dao().upsertReminder(r.copy(notified = true))
        WidgetUpdater.updateType(context, WidgetType.JARVIS)
    }
}

class JarvisAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            JarvisAlarms.ACTION_BRIEFING -> {
                WorkManager.getInstance(app).enqueueUniqueWork("w4_jarvis_briefing", ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<JarvisBriefingWorker>().build())
                JarvisAlarms.scheduleBriefing(app) // jour suivant
            }
            JarvisAlarms.ACTION_REMINDER -> {
                val id = intent.getLongExtra(JarvisAlarms.EXTRA_ID, -1)
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        JarvisDatabase.get(app).dao().reminder(id)?.takeIf { !it.done }?.let { JarvisAlarms.notifyReminder(app, it) }
                    } finally { pending.finish() }
                }
            }
        }
    }
}

/** Construit le briefing (météo réseau possible) puis publie la notification. */
class JarvisBriefingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val text = BriefingFormatter.format(BriefingCollector.collect(applicationContext))
        val body = (text.sections.flatMap { s -> s.lines.take(2).map { "${s.emoji} $it" } } + text.suggestions.take(3).map { "${it.emoji} ${it.text}" })
            .joinToString("\n").ifBlank { "Rien de prévu aujourd'hui." }
        W4Notify.notify(applicationContext, W4Notify.CHANNEL_JARVIS, 60_000, "${text.greeting} — votre briefing", body,
            WidgetIntents.openFeature(applicationContext, WidgetType.JARVIS))
        WidgetUpdater.updateType(applicationContext, WidgetType.JARVIS)
        return Result.success()
    }
}

/** Redémarrage / mise à jour de l'appli : replanifie les alarmes W4 (briefing, rappels JARVIS, rappels de devoirs). */
class W4BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching { JarvisAlarms.rescheduleAll(app) }
                runCatching { CampusReminders.rescheduleAll(app) }
            } finally { pending.finish() }
        }
    }
}
