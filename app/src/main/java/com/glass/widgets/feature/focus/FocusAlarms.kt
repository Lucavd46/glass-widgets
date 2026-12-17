package com.glass.widgets.feature.focus

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.glass.widgets.R
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.dayprogress.DayProgressWidget
import com.glass.widgets.feature.focus.common.W2Refresh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Effets Android réels : alarme de fin de phase, notification, rafraîchissement des widgets. */
class AndroidFocusEffects(private val context: Context) : FocusEffects {
    override suspend fun timerChanged(state: TimerState, finished: List<Phase>) {
        FocusAlarms.sync(context, state)
        finished.lastOrNull()?.let { FocusNotifications.phaseFinished(context, it, state) }
        W2Refresh.refresh(context, FocusWidget())
    }

    override suspend fun dataChanged() {
        W2Refresh.refresh(context, FocusWidget())
        W2Refresh.refresh(context, DayProgressWidget())
    }
}

/**
 * Alarme inexacte (setAndAllowWhileIdle, pas de permission SCHEDULE_EXACT_ALARM) à la fin de la phase en cours.
 * Le temps affiché, lui, est calculé par le Chronometer du widget : aucun réveil pendant le décompte.
 */
object FocusAlarms {
    private const val REQUEST = 0x57F0

    private fun pending(context: Context, flags: Int): PendingIntent? = PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, FocusAlarmReceiver::class.java).setAction(FocusAlarmReceiver.ACTION),
        flags or PendingIntent.FLAG_IMMUTABLE,
    )

    fun sync(context: Context, state: TimerState) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val end = state.endsAt
        if (end == null) {
            pending(context, PendingIntent.FLAG_NO_CREATE)?.let { am.cancel(it); it.cancel() }
        } else {
            val pi = pending(context, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi) }
        }
    }
}

object FocusNotifications {
    const val CHANNEL_ID = "w2_focus_timer"
    private const val NOTIFICATION_ID = 0x57F1

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, context.getString(R.string.w2_focus_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = context.getString(R.string.w2_focus_channel_desc) }
            )
        }
    }

    fun message(finished: Phase, next: TimerState): Pair<String, String> {
        val title = when (finished) {
            Phase.FOCUS -> "Session de concentration terminée"
            Phase.SHORT_BREAK, Phase.LONG_BREAK -> "Pause terminée"
        }
        val body = when {
            next.running -> "${next.phase.label} en cours (${next.phaseDurationMs / 60_000} min)."
            else -> "Prochaine étape : ${next.phase.label.lowercase()} (${next.phaseDurationMs / 60_000} min). Touchez ▶ pour démarrer."
        }
        return title to body
    }

    /** Refus de la permission = pas de notification (fonctionnalité dégradée, aucun plantage). */
    fun phaseFinished(context: Context, finished: Phase, next: TimerState) {
        if (!canNotify(context)) return
        ensureChannel(context)
        val (title, body) = message(finished, next)
        val open = PendingIntent.getActivity(
            context, NOTIFICATION_ID, WidgetIntents.openFeature(context, WidgetType.FOCUS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.w2_ic_focus)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n) }
    }
}

/** Fin de phase : applique la transition (enregistre la session, notifie, replanifie). */
class FocusAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = FocusRepository.get(context)
                FocusAlarms.sync(context, repo.state())
            } finally {
                pending.finish()
            }
        }
    }

    companion object { const val ACTION = "com.glass.widgets.w2.FOCUS_PHASE_END" }
}

/** Redémarrage / mise à jour de l'app : les alarmes sont perdues → on rattrape l'état et on replanifie. */
class FocusBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = FocusRepository.get(context)
                FocusAlarms.sync(context, repo.state())
                W2Refresh.refresh(context, FocusWidget())
            } finally {
                pending.finish()
            }
        }
    }
}
