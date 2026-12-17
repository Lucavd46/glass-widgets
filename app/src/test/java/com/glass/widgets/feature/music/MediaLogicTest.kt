package com.glass.widgets.feature.music

import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.feature.clock.ArgbColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaLogicTest {
    private fun info(state: PlayState, pos: Long = 10_000, at: Long = 1_000, duration: Long = 200_000, speed: Float = 1f) = MediaInfo(
        "com.spotify.music", "Spotify", "Titre", "Artiste", "Album", null, null, state, pos, at, speed, duration,
    )

    @Test fun pickPrefersPlayingThenBufferingThenFirst() {
        val c = { p: String, s: PlayState -> MediaLogic.Candidate(p, s) }
        assertEquals(-1, MediaLogic.pick(emptyList()))
        assertEquals(2, MediaLogic.pick(listOf(c("a", PlayState.PAUSED), c("b", PlayState.BUFFERING), c("c", PlayState.PLAYING))))
        assertEquals(1, MediaLogic.pick(listOf(c("a", PlayState.PAUSED), c("b", PlayState.BUFFERING))))
        assertEquals(0, MediaLogic.pick(listOf(c("a", PlayState.STOPPED), c("b", PlayState.PAUSED))))
    }

    @Test fun positionAdvancesOnlyWhilePlaying() {
        assertEquals(15_000, MediaLogic.currentPosition(info(PlayState.PLAYING), 6_000))
        assertEquals(10_000, MediaLogic.currentPosition(info(PlayState.PAUSED), 6_000))
        assertEquals(20_000, MediaLogic.currentPosition(info(PlayState.PLAYING, speed = 2f), 6_000))
        // Jamais au-delà de la durée.
        assertEquals(200_000, MediaLogic.currentPosition(info(PlayState.PLAYING), 10_000_000))
    }

    @Test fun progressUnknownForStreams() {
        assertNull(MediaLogic.progress(info(PlayState.PLAYING, duration = 0), 2_000))
        assertEquals(0.05f, MediaLogic.progress(info(PlayState.PAUSED), 2_000)!!, 0.0001f)
    }

    @Test fun formatTime() {
        assertEquals("0:00", MediaLogic.formatTime(-5))
        assertEquals("3:05", MediaLogic.formatTime(185_000))
        assertEquals("1:02:03", MediaLogic.formatTime(3_723_000))
    }

    @Test fun executeTogglesPlayPause() {
        val calls = mutableListOf<String>()
        val t = object : Transport {
            override fun play() { calls += "play" }
            override fun pause() { calls += "pause" }
            override fun next() { calls += "next" }
            override fun previous() { calls += "prev" }
        }
        MediaLogic.execute(MediaCommand.PLAY_PAUSE, isPlaying = true, t)
        MediaLogic.execute(MediaCommand.PLAY_PAUSE, isPlaying = false, t)
        MediaLogic.execute(MediaCommand.NEXT, isPlaying = false, t)
        MediaLogic.execute(MediaCommand.PREVIOUS, isPlaying = false, t)
        assertEquals(listOf("pause", "play", "next", "prev"), calls)
    }

    @Test fun paletteColorsAreReadable() {
        assertNull(MediaColors.fromSwatches(0, 0, 0, 0))
        val c = MediaColors.fromSwatches(vibrant = 0xFF102030.toInt(), darkVibrant = 0, darkMuted = 0xFF201010.toInt(), dominant = 0xFF808080.toInt())!!
        assertEquals(0xFF201010, c.background)
        assertTrue("accent assez clair", ArgbColors.luminance(c.accent) >= 0.3f)
        val fromDominant = MediaColors.fromSwatches(0, 0, 0, 0xFFFFFFFF.toInt())!!
        assertTrue(ArgbColors.luminance(fromDominant.background) < 0.7f)
    }

    @Test fun adaptiveStyleKeepsGlassSettings() {
        val base = WidgetStyle(transparency = 0.3f, borderWidthDp = 2f)
        assertSame(base, MediaLogic.adaptiveStyle(base, null))
        val s = MediaLogic.adaptiveStyle(base, MediaColors(0xFF101010, 0xFFFF0066))
        assertEquals(0xFF101010, s.gradientStart)
        assertEquals(0xFFFF0066, s.primaryColor)
        assertEquals(0.3f, s.transparency)
        assertEquals(2f, s.borderWidthDp)
    }

    @Test fun layoutAndOptions() {
        assertEquals(MusicLayout.SQUARE, MusicLayout.of(WidgetSizeClass.S2x2))
        assertEquals(MusicLayout.BAR, MusicLayout.of(WidgetSizeClass.S4x1))
        assertEquals(MusicLayout.FULL, MusicLayout.of(WidgetSizeClass.S4x2))
        val o = MusicOptions("com.deezer.android.app", adaptiveColors = false)
        assertEquals(o, MusicOptions.from(o.toSettings()))
        assertEquals(MusicOptions(), MusicOptions.from(mapOf(MusicOptions.KEY_APP to "", MusicOptions.KEY_ADAPTIVE to "nope")))
    }

    @Test fun displayFallbacks() {
        val i = info(PlayState.PLAYING).copy(title = " ", artist = null, album = null)
        assertEquals("Titre inconnu", i.displayTitle)
        assertEquals("Spotify", i.displaySubtitle)
        assertTrue(info(PlayState.BUFFERING).isPlaying)
    }
}
