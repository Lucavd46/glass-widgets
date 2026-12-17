package com.glass.widgets.feature.music

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.palette.graphics.Palette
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
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Dépôt partagé de l'état multimédia (Music Glass, Dynamic Activity, bulle flottante).
 *
 * Lit les sessions via `MediaSessionManager.getActiveSessions(ComponentName)` : nécessite que
 * [MusicListenerService] soit autorisé dans « Accès aux notifications ». Sans cet accès → [MediaStatus.NoAccess].
 * Les changements de session / métadonnées / état de lecture déclenchent une mise à jour des widgets (anti-rebond).
 */
object MediaSessionRepository {
    /** Côté max de la pochette conservée (px). */
    const val ART_MAX_PX = 320

    private val _status = MutableStateFlow<MediaStatus>(MediaStatus.Idle)
    val status: StateFlow<MediaStatus> = _status.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private val callbacks = mutableMapOf<MediaController, MediaController.Callback>()
    private var current: MediaController? = null
    private var updateJob: Job? = null
    private var lastTrackKey: String? = null
    private var lastArt: Bitmap? = null
    private var lastColors: MediaColors? = null

    /** Types de widgets à rafraîchir quand la lecture change. */
    var dependentWidgets: Array<WidgetType> = arrayOf(WidgetType.MUSIC_GLASS, WidgetType.DYNAMIC_ACTIVITY)

    fun component(context: Context) = ComponentName(context, MusicListenerService::class.java)

    fun hasAccess(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** Lit l'état actuel (et s'abonne aux changements tant que le processus vit). Ne lève jamais. */
    @Synchronized
    fun refresh(context: Context): MediaStatus {
        val ctx = context.applicationContext
        appContext = ctx
        if (!hasAccess(ctx)) {
            detachAll()
            return publish(MediaStatus.NoAccess)
        }
        val msm = ctx.getSystemService(MediaSessionManager::class.java) ?: return publish(MediaStatus.Idle)
        val controllers = try {
            ensureSessionsListener(ctx, msm)
            msm.getActiveSessions(component(ctx))
        } catch (e: SecurityException) {
            detachAll()
            return publish(MediaStatus.NoAccess)
        }
        attach(controllers)
        val idx = MediaLogic.pick(controllers.map { MediaLogic.Candidate(it.packageName, stateOf(it.playbackState)) })
        val chosen = controllers.getOrNull(idx)
        current = chosen
        if (chosen == null) return publish(MediaStatus.Idle)
        return publish(MediaStatus.Active(toInfo(ctx, chosen)))
    }

    /** Arrête le suivi (service d'écoute déconnecté). */
    @Synchronized
    fun stopTracking(context: Context) {
        val msm = context.getSystemService(MediaSessionManager::class.java)
        sessionsListener?.let { l -> runCatching { msm?.removeOnActiveSessionsChangedListener(l) } }
        sessionsListener = null
        detachAll()
    }

    /** Exécute une commande de lecture sur la session prioritaire. Retourne false si aucune session. */
    fun command(context: Context, command: MediaCommand): Boolean {
        val controller = current ?: run { refresh(context); current } ?: return false
        val tc = controller.transportControls
        val playing = stateOf(controller.playbackState).let { it == PlayState.PLAYING || it == PlayState.BUFFERING }
        MediaLogic.execute(command, playing, object : Transport {
            override fun play() = tc.play()
            override fun pause() = tc.pause()
            override fun next() = tc.skipToNext()
            override fun previous() = tc.skipToPrevious()
        })
        scheduleWidgetUpdate(context.applicationContext, delayMs = 700)
        return true
    }

    private fun publish(s: MediaStatus): MediaStatus { _status.value = s; return s }

    private fun ensureSessionsListener(ctx: Context, msm: MediaSessionManager) {
        if (sessionsListener != null) return
        val l = MediaSessionManager.OnActiveSessionsChangedListener { onChanged(ctx) }
        msm.addOnActiveSessionsChangedListener(l, component(ctx), main)
        sessionsListener = l
    }

    private fun attach(controllers: List<MediaController>) {
        val tokens = controllers.map { it.sessionToken }.toSet()
        callbacks.keys.filter { it.sessionToken !in tokens }.forEach { c -> callbacks.remove(c)?.let { runCatching { c.unregisterCallback(it) } } }
        controllers.forEach { c ->
            if (callbacks.keys.none { it.sessionToken == c.sessionToken }) {
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) { appContext?.let(::onChanged) }
                    override fun onMetadataChanged(metadata: MediaMetadata?) { appContext?.let(::onChanged) }
                    override fun onSessionDestroyed() { appContext?.let(::onChanged) }
                }
                runCatching { c.registerCallback(cb, main); callbacks[c] = cb }
            }
        }
    }

    private fun detachAll() {
        callbacks.forEach { (c, cb) -> runCatching { c.unregisterCallback(cb) } }
        callbacks.clear()
        current = null
    }

    private fun onChanged(ctx: Context) {
        refresh(ctx)
        scheduleWidgetUpdate(ctx)
    }

    /** Anti-rebond : regroupe les rafales d'événements (mise en mémoire tampon, changement de piste…). */
    fun scheduleWidgetUpdate(ctx: Context, delayMs: Long = 400) {
        updateJob?.cancel()
        updateJob = scope.launch {
            delay(delayMs)
            runCatching { WidgetUpdater.updateTypes(ctx, *dependentWidgets) }
        }
    }

    fun stateOf(ps: PlaybackState?): PlayState = when (ps?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING -> PlayState.PLAYING
        PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
        PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> PlayState.BUFFERING
        PlaybackState.STATE_PAUSED -> PlayState.PAUSED
        else -> PlayState.STOPPED
    }

    private fun toInfo(ctx: Context, c: MediaController): MediaInfo {
        val md = c.metadata
        val ps = c.playbackState
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        val album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM)
        val rawArt = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val key = MediaLogic.trackKey(c.packageName, title, artist, album, rawArt?.let { it.width * 31 + it.height + it.generationId } ?: 0)
        if (key != lastTrackKey) {
            lastTrackKey = key
            lastArt = rawArt?.let { runCatching { downscale(it, ART_MAX_PX) }.getOrNull() }
            lastColors = lastArt?.let { bmp ->
                runCatching {
                    val p = Palette.from(bmp).maximumColorCount(16).generate()
                    MediaColors.fromSwatches(p.getVibrantColor(0), p.getDarkVibrantColor(0), p.getDarkMutedColor(0), p.getDominantColor(0), p.getLightVibrantColor(0))
                }.getOrNull()
            }
        }
        val actions = ps?.actions ?: 0L
        return MediaInfo(
            packageName = c.packageName,
            appLabel = InstalledApps.label(ctx, c.packageName) ?: c.packageName,
            title = title, artist = artist, album = album,
            art = lastArt, colors = lastColors,
            state = stateOf(ps),
            positionMs = ps?.position ?: 0L,
            positionUpdatedElapsed = ps?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
            speed = ps?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            canSkipPrevious = ps == null || actions == 0L || actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L,
            canSkipNext = ps == null || actions == 0L || actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L,
        )
    }

    /** Réduit une image à [maxSide] px max (copie : la pochette d'origine appartient au lecteur). */
    fun downscale(src: Bitmap, maxSide: Int): Bitmap {
        val m = max(src.width, src.height)
        if (m <= maxSide) return src.copy(Bitmap.Config.ARGB_8888, false) ?: src
        val f = maxSide.toFloat() / m
        return Bitmap.createScaledBitmap(src, (src.width * f).roundToInt().coerceAtLeast(1), (src.height * f).roundToInt().coerceAtLeast(1), true)
    }

    /** Pour les tests : injecte un état. */
    internal fun setForTest(s: MediaStatus) { _status.value = s }
}
