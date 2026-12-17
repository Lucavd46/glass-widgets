package com.glass.widgets.feature.activity

import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.feature.music.MediaInfo
import com.glass.widgets.feature.music.MediaStatus

/** Minuteur en cours (heure murale de fin). */
data class TimerState(val endAtMillis: Long, val durationMs: Long) {
    fun remaining(now: Long) = (endAtMillis - now).coerceAtLeast(0)
    fun isRunning(now: Long) = endAtMillis > now
}

/** Dernière notification d'une application autorisée (gardée en mémoire uniquement). */
data class NotificationItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String?,
    val postTime: Long,
)

/** Contenu affiché par la capsule, par ordre de priorité. */
sealed interface CapsuleContent {
    data class Timer(val timer: TimerState) : CapsuleContent
    data class Music(val info: MediaInfo) : CapsuleContent
    data class Notification(val item: NotificationItem) : CapsuleContent
    data object Idle : CapsuleContent
}

data class ActivityOptions(val showMusic: Boolean = true, val showNotifications: Boolean = true) {
    fun toSettings() = mapOf(KEY_MUSIC to showMusic.toString(), KEY_NOTIFS to showNotifications.toString())

    companion object {
        const val KEY_MUSIC = "activity.showMusic"
        const val KEY_NOTIFS = "activity.showNotifications"
        fun from(settings: Map<String, String>) = ActivityOptions(
            showMusic = settings[KEY_MUSIC]?.toBooleanStrictOrNull() ?: true,
            showNotifications = settings[KEY_NOTIFS]?.toBooleanStrictOrNull() ?: true,
        )
    }
}

enum class CapsuleLayout { PILL, PILL_WITH_ACTIONS;
    companion object {
        fun of(size: WidgetSizeClass) = when (size) {
            WidgetSizeClass.S4x2, WidgetSizeClass.S4x4, WidgetSizeClass.S2x2 -> PILL_WITH_ACTIONS
            else -> PILL
        }
    }
}

/** Stratégie d'alarme de fin de minuteur (sans permission d'alarme exacte). */
enum class AlarmStrategy { ALLOW_WHILE_IDLE, WINDOW }

object ActivityLogic {
    /** Une notification plus ancienne n'est plus considérée comme « en cours ». */
    const val NOTIFICATION_MAX_AGE_MS = 2 * 3_600_000L
    val TIMER_PRESETS = listOf(5, 10, 15, 25)

    /**
     * Priorité : minuteur actif > musique en lecture > dernière notification autorisée (< 2 h) > musique en pause > rien.
     */
    fun choose(timer: TimerState?, media: MediaStatus, notification: NotificationItem?, options: ActivityOptions, now: Long): CapsuleContent {
        if (timer != null && timer.isRunning(now)) return CapsuleContent.Timer(timer)
        val info = (media as? MediaStatus.Active)?.info?.takeIf { options.showMusic }
        if (info != null && info.isPlaying) return CapsuleContent.Music(info)
        if (options.showNotifications && notification != null && now - notification.postTime in 0..NOTIFICATION_MAX_AGE_MS) {
            return CapsuleContent.Notification(notification)
        }
        if (info != null) return CapsuleContent.Music(info)
        return CapsuleContent.Idle
    }

    /**
     * Sans SCHEDULE_EXACT_ALARM, `setAndAllowWhileIdle` peut être retardée jusqu'à 75 % du délai ; `setWindow`
     * borne le retard à 10 min (fenêtre minimale imposée). On prend la stratégie au retard maximal le plus faible.
     */
    fun alarmStrategy(durationMs: Long): AlarmStrategy =
        if (durationMs * 0.75 > 10 * 60_000L) AlarmStrategy.WINDOW else AlarmStrategy.ALLOW_WHILE_IDLE

    fun maxDelayMs(durationMs: Long): Long = when (alarmStrategy(durationMs)) {
        AlarmStrategy.WINDOW -> 10 * 60_000L
        AlarmStrategy.ALLOW_WHILE_IDLE -> (durationMs * 0.75).toLong()
    }

    /** Base `elapsedRealtime` d'un Chronometer en compte à rebours (affiche le temps restant sans réveil). */
    fun chronometerBase(timer: TimerState, nowWall: Long, nowElapsed: Long): Long = nowElapsed + timer.remaining(nowWall)

    /** Une notification est-elle éligible (appli choisie, non persistante, pas un résumé de groupe, pas nous) ? */
    fun eligible(pkg: String, ownPackage: String, allowed: Set<String>, ongoing: Boolean, groupSummary: Boolean, title: String?): Boolean =
        pkg != ownPackage && pkg in allowed && !ongoing && !groupSummary && !title.isNullOrBlank()

    fun latest(items: Collection<NotificationItem>): NotificationItem? = items.maxByOrNull { it.postTime }
}
