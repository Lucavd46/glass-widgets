package com.glass.widgets.feature.activity

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Chronometer
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.music.MediaSessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Bulle flottante optionnelle de Dynamic Activity (au-dessus des autres applis).
 *
 * Service de premier plan de type `specialUse` : c'est la seule façon fiable de garder une fenêtre superposée
 * (SYSTEM_ALERT_WINDOW) visible quand l'application n'est pas au premier plan. Activé uniquement à la demande
 * explicite de l'utilisateur ; notification permanente avec action « Arrêter ».
 * La bulle se masque d'elle-même quand rien n'est en cours (pas de minuteur, pas de musique, pas de notification choisie).
 */
class BubbleService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var root: LinearLayout? = null
    private var emoji: TextView? = null
    private var title: TextView? = null
    private var chrono: Chronometer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ActivityStore.get(this).bubbleEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this) || !ActivityStore.get(this).bubbleEnabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        val started = runCatching {
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        }.isSuccess
        if (!started) { stopSelf(); return START_NOT_STICKY }
        if (root == null) {
            showOverlay()
            observe()
        } else {
            applyPosition()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        root?.let { v -> runCatching { getSystemService(WindowManager::class.java)?.removeView(v) } }
        root = null
        super.onDestroy()
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    private fun params(): WindowManager.LayoutParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        val pos = ActivityStore.get(this@BubbleService).bubblePosition
        gravity = Gravity.CENTER_HORIZONTAL or when (pos) {
            BubblePosition.TOP -> Gravity.TOP
            BubblePosition.MIDDLE -> Gravity.CENTER_VERTICAL
            BubblePosition.BOTTOM -> Gravity.BOTTOM
        }
        y = when (pos) { BubblePosition.TOP -> dp(36f); BubblePosition.MIDDLE -> 0; BubblePosition.BOTTOM -> dp(96f) }
    }

    private fun applyPosition() {
        val v = root ?: return
        runCatching { getSystemService(WindowManager::class.java)?.updateViewLayout(v, params()) }
    }

    @SuppressLint("SetTextI18n")
    private fun showOverlay() {
        val wm = getSystemService(WindowManager::class.java) ?: return
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56f)
            setPadding(dp(16f), dp(8f), dp(18f), dp(8f))
            background = GradientDrawable().apply { cornerRadius = dp(28f).toFloat(); setColor(0xF20B0B10.toInt()) }
            elevation = dp(8f).toFloat()
            isClickable = true
            setOnClickListener {
                runCatching { startActivity(WidgetIntents.openFeature(this@BubbleService, WidgetType.DYNAMIC_ACTIVITY)) }
            }
        }
        emoji = TextView(this).apply { textSize = 18f; setTextColor(0xFFFFFFFF.toInt()) }
        title = TextView(this).apply {
            textSize = 14f; setTextColor(0xFFFFFFFF.toInt()); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(220f); setPadding(dp(10f), 0, dp(10f), 0)
        }
        chrono = Chronometer(this).apply { textSize = 16f; setTextColor(0xFFFFFFFF.toInt()); isCountDown = true; visibility = View.GONE }
        layout.addView(emoji); layout.addView(title); layout.addView(chrono)
        layout.visibility = View.GONE
        runCatching { wm.addView(layout, params()); root = layout }.onFailure { stopSelf() }
    }

    private fun observe() {
        MediaSessionRepository.refresh(this)
        scope.launch {
            combine(ActivityStore.timerFlow, MediaSessionRepository.status, NotificationFeed.latest) { t, m, n -> Triple(t, m, n) }
                .collect { (t, m, n) -> render(ActivityLogic.choose(t, m, n, ActivityOptions(), System.currentTimeMillis())) }
        }
        // Relecture légère : la priorité « notification < 2 h » et la fin du minuteur dépendent de l'heure.
        scope.launch {
            while (isActive) {
                delay(60_000)
                render(ActivityLogic.choose(ActivityStore.timerFlow.value, MediaSessionRepository.status.value,
                    NotificationFeed.latest.value, ActivityOptions(), System.currentTimeMillis()))
            }
        }
    }

    private fun render(c: CapsuleContent) {
        val v = root ?: return
        val ch = chrono ?: return
        ch.stop(); ch.visibility = View.GONE
        when (c) {
            is CapsuleContent.Timer -> {
                emoji?.text = "⏱"; title?.text = "Minuteur"
                ch.base = ActivityLogic.chronometerBase(c.timer, System.currentTimeMillis(), SystemClock.elapsedRealtime())
                ch.visibility = View.VISIBLE; ch.start()
                v.contentDescription = "Minuteur en cours"
            }
            is CapsuleContent.Music -> {
                emoji?.text = if (c.info.isPlaying) "🎵" else "⏸"; title?.text = "${c.info.displayTitle} · ${c.info.displaySubtitle}"
                v.contentDescription = "Lecture : ${c.info.displayTitle}"
            }
            is CapsuleContent.Notification -> {
                emoji?.text = "💬"; title?.text = "${c.item.appLabel} · ${c.item.title}"
                v.contentDescription = "Notification de ${c.item.appLabel}"
            }
            CapsuleContent.Idle -> Unit
        }
        v.visibility = if (c == CapsuleContent.Idle) View.GONE else View.VISIBLE
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm?.getNotificationChannel(CHANNEL) == null) {
            nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Bulle Dynamic Activity", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Indique que la bulle flottante est active"
                setShowBadge(false)
            })
        }
        val stop = PendingIntent.getService(this, 1, Intent(this, BubbleService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 2, WidgetIntents.openFeature(this, WidgetType.DYNAMIC_ACTIVITY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Bulle Dynamic Activity active")
            .setContentText("Affiche minuteur, musique et notifications choisies")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Arrêter", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val CHANNEL = "w1_bubble"
        private const val NOTIF_ID = 4103
        const val ACTION_STOP = "com.glass.widgets.w1.BUBBLE_STOP"

        /** Démarre (ou repositionne) la bulle si l'utilisateur l'a activée et que l'autorisation est accordée. */
        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context) || !ActivityStore.get(context).bubbleEnabled) return false
            return runCatching { context.startForegroundService(Intent(context, BubbleService::class.java)) }.isSuccess
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BubbleService::class.java))
        }
    }
}
