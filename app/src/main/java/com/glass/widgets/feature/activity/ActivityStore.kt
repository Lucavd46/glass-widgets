package com.glass.widgets.feature.activity

import android.app.Notification
import android.content.Context
import android.content.SharedPreferences
import android.service.notification.StatusBarNotification
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.clock.InstalledApps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class BubblePosition(val label: String) { TOP("Haut"), MIDDLE("Milieu"), BOTTOM("Bas") }

/**
 * Réglages globaux de Dynamic Activity (SharedPreferences : lisibles de façon synchrone dans les récepteurs) :
 * minuteur en cours, applications dont les notifications sont affichées, bulle flottante.
 */
class ActivityStore(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var timer: TimerState?
        get() {
            val end = prefs.getLong(K_END, 0L)
            val dur = prefs.getLong(K_DURATION, 0L)
            return if (end > 0 && dur > 0) TimerState(end, dur) else null
        }
        set(v) {
            prefs.edit().apply {
                if (v == null) remove(K_END).remove(K_DURATION) else putLong(K_END, v.endAtMillis).putLong(K_DURATION, v.durationMs)
            }.apply()
            timerFlow.value = v
        }

    var allowedApps: Set<String>
        get() = prefs.getStringSet(K_APPS, emptySet())?.toSet() ?: emptySet()
        set(v) { prefs.edit().putStringSet(K_APPS, v).apply() }

    var bubbleEnabled: Boolean
        get() = prefs.getBoolean(K_BUBBLE, false)
        set(v) { prefs.edit().putBoolean(K_BUBBLE, v).apply() }

    var bubblePosition: BubblePosition
        get() = prefs.getString(K_BUBBLE_POS, null)?.let { v -> BubblePosition.entries.firstOrNull { it.name == v } } ?: BubblePosition.TOP
        set(v) { prefs.edit().putString(K_BUBBLE_POS, v.name).apply() }

    companion object {
        private const val FILE = "w1_activity"
        private const val K_END = "timer_end"
        private const val K_DURATION = "timer_duration"
        private const val K_APPS = "allowed_apps"
        private const val K_BUBBLE = "bubble_enabled"
        private const val K_BUBBLE_POS = "bubble_position"

        /** Flux du minuteur (pour la bulle et l'écran). Initialisé au premier accès au store. */
        val timerFlow = MutableStateFlow<TimerState?>(null)

        fun get(context: Context): ActivityStore = ActivityStore(context).also { s ->
            if (timerFlow.value == null) timerFlow.value = s.timer
        }
    }
}

/**
 * Dernières notifications des applications autorisées, **en mémoire seulement**.
 * Alimenté par le service d'écoute des notifications (déclaré dans le package music).
 */
object NotificationFeed {
    private val items = LinkedHashMap<String, NotificationItem>()
    private val _latest = MutableStateFlow<NotificationItem?>(null)
    val latest: StateFlow<NotificationItem?> = _latest.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var updateJob: Job? = null

    @Synchronized
    fun onPosted(context: Context, sbn: StatusBarNotification) {
        val item = toItem(context, sbn) ?: return
        items[item.key] = item
        publish(context)
    }

    @Synchronized
    fun onRemoved(context: Context, sbn: StatusBarNotification) {
        if (items.remove(sbn.key) != null) publish(context)
    }

    @Synchronized
    fun rebuild(context: Context, active: Array<StatusBarNotification>) {
        items.clear()
        active.mapNotNull { toItem(context, it) }.forEach { items[it.key] = it }
        publish(context)
    }

    /** Après modification de la liste des applis autorisées : retire ce qui n'est plus autorisé. */
    @Synchronized
    fun retainAllowed(context: Context, allowed: Set<String>) {
        items.values.removeAll { it.packageName !in allowed }
        publish(context)
    }

    @Synchronized
    fun clear(context: Context) {
        items.clear()
        publish(context)
    }

    @Synchronized
    internal fun putForTest(item: NotificationItem?) {
        items.clear()
        if (item != null) items[item.key] = item
        _latest.value = item
    }

    private fun publish(context: Context) {
        val newLatest = ActivityLogic.latest(items.values)
        if (newLatest == _latest.value) return
        _latest.value = newLatest
        val app = context.applicationContext
        updateJob?.cancel()
        updateJob = scope.launch {
            delay(500)
            runCatching { WidgetUpdater.updateType(app, WidgetType.DYNAMIC_ACTIVITY) }
        }
    }

    private fun toItem(context: Context, sbn: StatusBarNotification): NotificationItem? {
        val n = sbn.notification ?: return null
        val allowed = ActivityStore.get(context).allowedApps
        val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val ongoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 || (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val summary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        if (!ActivityLogic.eligible(sbn.packageName, context.packageName, allowed, ongoing, summary, title)) return null
        val text = (n.extras?.getCharSequence(Notification.EXTRA_TEXT) ?: n.extras?.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString()
        return NotificationItem(
            key = sbn.key,
            packageName = sbn.packageName,
            appLabel = InstalledApps.label(context, sbn.packageName) ?: sbn.packageName,
            title = title!!,
            text = text,
            postTime = sbn.postTime,
        )
    }
}
