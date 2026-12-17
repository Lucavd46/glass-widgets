package com.glass.widgets.feature.drops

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
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.concert.ConcertRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Rappels W3 (Drop Radar, Concert Radar) : AlarmManager inexact (setAndAllowWhileIdle, aucune permission d'alarme exacte),
 * notification sur un canal dédié si POST_NOTIFICATIONS est accordée, replanification au démarrage.
 */
object W3Reminders {
    const val CHANNEL_DROPS = "w3_drops"
    const val CHANNEL_CONCERTS = "w3_concerts"
    const val EXTRA_TITLE = "w3.title"
    const val EXTRA_TEXT = "w3.text"
    const val EXTRA_CHANNEL = "w3.channel"
    const val EXTRA_TYPE = "w3.type"
    const val EXTRA_NOTIF_ID = "w3.notif"
    private const val ACTION = "com.glass.widgets.w3.REMINDER"

    fun canNotify(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL_DROPS, "Sorties (Drop Radar)", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Rappels avant la sortie d'une paire ou d'une collection"
        })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_CONCERTS, "Concerts et soirées", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Rappels avant vos concerts et soirées"
        })
    }

    fun dropCode(id: Long): Int = 0x10000000 or ((id.toInt() and 0xFFFFFF) shl 3)
    fun concertCode(id: Long, slot: Int): Int = 0x20000000 or ((id.toInt() and 0xFFFFFF) shl 3) or (slot and 0x7)

    private fun intent(context: Context, code: Int) = Intent(context, W3ReminderReceiver::class.java).setAction(ACTION).setData(android.net.Uri.parse("glass://w3reminder/$code"))

    /** Planifie (ou remplace) un rappel. Ignoré si l'heure est passée. */
    fun schedule(context: Context, code: Int, triggerAt: Long, type: WidgetType, channel: String, title: String, text: String, now: Long = System.currentTimeMillis()): Boolean {
        if (triggerAt <= now) { cancel(context, code); return false }
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        val i = intent(context, code).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text).putExtra(EXTRA_CHANNEL, channel)
            .putExtra(EXTRA_TYPE, type.id).putExtra(EXTRA_NOTIF_ID, code)
        val pi = PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        return true
    }

    fun cancel(context: Context, code: Int) {
        val pi = PendingIntent.getBroadcast(context, code, intent(context, code), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        context.getSystemService(AlarmManager::class.java)?.cancel(pi)
        pi.cancel()
    }

    fun isScheduled(context: Context, code: Int): Boolean =
        PendingIntent.getBroadcast(context, code, intent(context, code), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) != null

    /** Affiche la notification ; retourne false si la permission est refusée (fonctionnalité dégradée, pas de crash). */
    fun notify(context: Context, intent: Intent): Boolean {
        if (!canNotify(context)) return false
        ensureChannels(context)
        val type = WidgetType.fromId(intent.getStringExtra(EXTRA_TYPE) ?: "") ?: WidgetType.DROP_RADAR
        val open = PendingIntent.getActivity(context, intent.getIntExtra(EXTRA_NOTIF_ID, 0), WidgetIntents.openFeature(context, type),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, intent.getStringExtra(EXTRA_CHANNEL) ?: CHANNEL_DROPS)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(intent.getStringExtra(EXTRA_TITLE) ?: "Rappel")
            .setContentText(intent.getStringExtra(EXTRA_TEXT).orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(intent.getStringExtra(EXTRA_TEXT).orEmpty()))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        return runCatching { NotificationManagerCompat.from(context).notify(intent.getIntExtra(EXTRA_NOTIF_ID, 0), n); true }.getOrDefault(false)
    }
}

class W3ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        W3Reminders.notify(context, intent)
    }
}

/** Les alarmes sont effacées au redémarrage et à la mise à jour de l'app : on les replanifie. */
class W3BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching { DropRepository.get(context).rescheduleAll() }
                runCatching { ConcertRepository.get(context).rescheduleAll() }
            } finally { pending.finish() }
        }
    }
}
