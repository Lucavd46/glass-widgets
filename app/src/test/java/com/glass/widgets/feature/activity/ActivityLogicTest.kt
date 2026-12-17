package com.glass.widgets.feature.activity

import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.feature.music.MediaInfo
import com.glass.widgets.feature.music.MediaStatus
import com.glass.widgets.feature.music.PlayState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityLogicTest {
    private val now = 10_000_000L
    private fun media(state: PlayState) = MediaStatus.Active(MediaInfo("p", "App", "T", "A", null, null, null, state, 0, 0, 1f, 0))
    private val timer = TimerState(now + 60_000, 300_000)
    private val notif = NotificationItem("k", "com.whatsapp", "WhatsApp", "Léa", "Salut", now - 60_000)

    @Test fun priorityTimerFirst() {
        val c = ActivityLogic.choose(timer, media(PlayState.PLAYING), notif, ActivityOptions(), now)
        assertTrue(c is CapsuleContent.Timer)
    }

    @Test fun playingMusicBeatsNotification() {
        assertTrue(ActivityLogic.choose(null, media(PlayState.PLAYING), notif, ActivityOptions(), now) is CapsuleContent.Music)
    }

    @Test fun recentNotificationBeatsPausedMusic() {
        assertTrue(ActivityLogic.choose(null, media(PlayState.PAUSED), notif, ActivityOptions(), now) is CapsuleContent.Notification)
    }

    @Test fun oldNotificationIsIgnored() {
        val old = notif.copy(postTime = now - ActivityLogic.NOTIFICATION_MAX_AGE_MS - 1)
        assertTrue(ActivityLogic.choose(null, media(PlayState.PAUSED), old, ActivityOptions(), now) is CapsuleContent.Music)
        assertEquals(CapsuleContent.Idle, ActivityLogic.choose(null, MediaStatus.Idle, old, ActivityOptions(), now))
    }

    @Test fun expiredTimerIsIgnored() {
        val done = TimerState(now - 1, 300_000)
        assertEquals(CapsuleContent.Idle, ActivityLogic.choose(done, MediaStatus.NoAccess, null, ActivityOptions(), now))
    }

    @Test fun optionsHideSources() {
        val noMusic = ActivityOptions(showMusic = false)
        assertTrue(ActivityLogic.choose(null, media(PlayState.PLAYING), notif, noMusic, now) is CapsuleContent.Notification)
        val nothing = ActivityOptions(showMusic = false, showNotifications = false)
        assertEquals(CapsuleContent.Idle, ActivityLogic.choose(null, media(PlayState.PLAYING), notif, nothing, now))
        assertEquals(nothing, ActivityOptions.from(nothing.toSettings()))
    }

    @Test fun alarmStrategyBoundsDelay() {
        assertEquals(AlarmStrategy.ALLOW_WHILE_IDLE, ActivityLogic.alarmStrategy(5 * 60_000L))
        assertEquals(AlarmStrategy.ALLOW_WHILE_IDLE, ActivityLogic.alarmStrategy(10 * 60_000L))
        assertEquals(AlarmStrategy.WINDOW, ActivityLogic.alarmStrategy(25 * 60_000L))
        ActivityLogic.TIMER_PRESETS.forEach { m -> assertTrue(ActivityLogic.maxDelayMs(m * 60_000L) <= 10 * 60_000L) }
    }

    @Test fun chronometerBaseEqualsElapsedPlusRemaining() {
        assertEquals(5_000L + 60_000L, ActivityLogic.chronometerBase(timer, now, 5_000L))
        assertEquals(5_000L, ActivityLogic.chronometerBase(TimerState(now - 10, 1), now, 5_000L))
    }

    @Test fun eligibility() {
        val allowed = setOf("com.whatsapp")
        assertTrue(ActivityLogic.eligible("com.whatsapp", "me", allowed, ongoing = false, groupSummary = false, title = "Léa"))
        assertFalse(ActivityLogic.eligible("com.other", "me", allowed, false, false, "x"))
        assertFalse(ActivityLogic.eligible("com.whatsapp", "me", allowed, ongoing = true, groupSummary = false, title = "x"))
        assertFalse(ActivityLogic.eligible("com.whatsapp", "me", allowed, ongoing = false, groupSummary = true, title = "x"))
        assertFalse(ActivityLogic.eligible("com.whatsapp", "me", allowed, false, false, " "))
        assertFalse(ActivityLogic.eligible("me", "me", setOf("me"), false, false, "x"))
        assertNull(ActivityLogic.latest(emptyList()))
        assertEquals("b", ActivityLogic.latest(listOf(notif.copy(key = "a", postTime = 1), notif.copy(key = "b", postTime = 5)))!!.key)
    }

    @Test fun capsuleLayout() {
        assertEquals(CapsuleLayout.PILL, CapsuleLayout.of(WidgetSizeClass.S4x1))
        assertEquals(CapsuleLayout.PILL_WITH_ACTIONS, CapsuleLayout.of(WidgetSizeClass.S4x2))
    }
}
