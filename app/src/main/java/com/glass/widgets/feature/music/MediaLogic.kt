package com.glass.widgets.feature.music

import android.graphics.Bitmap
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.feature.clock.ArgbColors

enum class PlayState { PLAYING, PAUSED, BUFFERING, STOPPED }

/** Couleurs extraites de la pochette (Palette). ARGB. */
data class MediaColors(val background: Long, val accent: Long) {
    companion object {
        /**
         * Choisit des couleurs lisibles à partir des nuances Palette (0 = absente).
         * Fond : nuance sombre (dark muted / dark vibrant / dominante assombrie). Accent : nuance vive.
         */
        fun fromSwatches(vibrant: Int, darkVibrant: Int, darkMuted: Int, dominant: Int, lightVibrant: Int = 0): MediaColors? {
            val dom = dominant.takeIf { it != 0 }?.let(ArgbColors::fromInt)
            val bg = darkMuted.takeIf { it != 0 }?.let(ArgbColors::fromInt)
                ?: darkVibrant.takeIf { it != 0 }?.let(ArgbColors::fromInt)
                ?: dom?.let { ArgbColors.darken(it, 0.45f) }
                ?: return null
            val accentRaw = vibrant.takeIf { it != 0 }?.let(ArgbColors::fromInt)
                ?: lightVibrant.takeIf { it != 0 }?.let(ArgbColors::fromInt)
                ?: dom ?: bg
            // Accent toujours assez clair pour ressortir sur le fond sombre.
            val accent = if (ArgbColors.luminance(accentRaw) < 0.45f) ArgbColors.lighten(accentRaw, 0.45f) else accentRaw
            return MediaColors(bg or 0xFF000000, accent or 0xFF000000)
        }
    }
}

/** Lecture en cours, lue depuis une MediaSession active. */
data class MediaInfo(
    val packageName: String,
    val appLabel: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val art: Bitmap?,
    val colors: MediaColors?,
    val state: PlayState,
    /** Position (ms) au moment [positionUpdatedElapsed] (horloge `elapsedRealtime`). */
    val positionMs: Long,
    val positionUpdatedElapsed: Long,
    val speed: Float,
    /** Durée (ms) ou ≤ 0 si inconnue (radio, flux). */
    val durationMs: Long,
    val canSkipPrevious: Boolean = true,
    val canSkipNext: Boolean = true,
) {
    val isPlaying get() = state == PlayState.PLAYING || state == PlayState.BUFFERING
    val displayTitle get() = title?.takeIf { it.isNotBlank() } ?: "Titre inconnu"
    val displaySubtitle get() = listOfNotNull(artist?.takeIf { it.isNotBlank() }, album?.takeIf { it.isNotBlank() }).firstOrNull() ?: appLabel
}

sealed interface MediaStatus {
    /** L'accès aux notifications n'est pas accordé : impossible de lire les sessions multimédias. */
    data object NoAccess : MediaStatus
    /** Accès accordé mais aucun lecteur actif. */
    data object Idle : MediaStatus
    data class Active(val info: MediaInfo) : MediaStatus
}

enum class MediaCommand { PLAY_PAUSE, PLAY, PAUSE, NEXT, PREVIOUS }

/** Abstraction des `TransportControls` (testable). */
interface Transport {
    fun play()
    fun pause()
    fun next()
    fun previous()
}

/** Formats de mise en page Music Glass. */
enum class MusicLayout {
    /** 2×2 : pochette + titre + contrôles. */
    SQUARE,
    /** 4×1 : barre horizontale. */
    BAR,
    /** 4×2 : pochette, titres, progression, contrôles. */
    FULL;

    companion object {
        fun of(size: WidgetSizeClass): MusicLayout = when (size) {
            WidgetSizeClass.S4x1, WidgetSizeClass.S2x1, WidgetSizeClass.S1x1 -> BAR
            WidgetSizeClass.S4x2, WidgetSizeClass.S4x4 -> FULL
            WidgetSizeClass.S2x2 -> SQUARE
        }
    }
}

object MediaLogic {
    /** Candidat de sélection de session. */
    data class Candidate(val packageName: String, val state: PlayState)

    /** Session prioritaire : une en lecture, sinon en mémoire tampon, sinon la plus récente (ordre système). */
    fun pick(candidates: List<Candidate>): Int {
        if (candidates.isEmpty()) return -1
        candidates.indexOfFirst { it.state == PlayState.PLAYING }.takeIf { it >= 0 }?.let { return it }
        candidates.indexOfFirst { it.state == PlayState.BUFFERING }.takeIf { it >= 0 }?.let { return it }
        return 0
    }

    /** Position estimée maintenant (ms). Ne progresse que pendant la lecture. */
    fun currentPosition(info: MediaInfo, nowElapsed: Long): Long {
        val base = info.positionMs.coerceAtLeast(0)
        val pos = if (info.state == PlayState.PLAYING) base + ((nowElapsed - info.positionUpdatedElapsed).coerceAtLeast(0) * info.speed).toLong() else base
        return if (info.durationMs > 0) pos.coerceAtMost(info.durationMs) else pos
    }

    /** Fraction 0..1 ou null si la durée est inconnue. */
    fun progress(info: MediaInfo, nowElapsed: Long): Float? =
        if (info.durationMs <= 0) null else (currentPosition(info, nowElapsed).toFloat() / info.durationMs).coerceIn(0f, 1f)

    /** « 3:05 », « 1:02:03 ». */
    fun formatTime(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun execute(command: MediaCommand, isPlaying: Boolean, transport: Transport) {
        when (command) {
            MediaCommand.PLAY_PAUSE -> if (isPlaying) transport.pause() else transport.play()
            MediaCommand.PLAY -> transport.play()
            MediaCommand.PAUSE -> transport.pause()
            MediaCommand.NEXT -> transport.next()
            MediaCommand.PREVIOUS -> transport.previous()
        }
    }

    /** Style du widget recoloré avec les couleurs de la pochette (verre, bordures, transparence conservés). */
    fun adaptiveStyle(base: WidgetStyle, colors: MediaColors?): WidgetStyle {
        if (colors == null) return base
        return base.copy(
            gradientStart = colors.background,
            gradientEnd = ArgbColors.mix(colors.background, colors.accent, 0.35f),
            useGradient = true,
            primaryColor = colors.accent,
        )
    }

    /** Clé d'identité d'un morceau : évite de recalculer pochette et couleurs si rien n'a changé. */
    fun trackKey(pkg: String, title: String?, artist: String?, album: String?, artHash: Int) = "$pkg|$title|$artist|$album|$artHash"
}

/** Options Music Glass par instance. */
data class MusicOptions(val musicApp: String? = null, val adaptiveColors: Boolean = true) {
    fun toSettings(): Map<String, String> = mapOf(KEY_APP to (musicApp ?: ""), KEY_ADAPTIVE to adaptiveColors.toString())

    companion object {
        const val KEY_APP = "music.app"
        const val KEY_ADAPTIVE = "music.adaptiveColors"
        fun from(settings: Map<String, String>) = MusicOptions(
            musicApp = settings[KEY_APP]?.takeIf { it.isNotBlank() },
            adaptiveColors = settings[KEY_ADAPTIVE]?.toBooleanStrictOrNull() ?: true,
        )
    }
}
