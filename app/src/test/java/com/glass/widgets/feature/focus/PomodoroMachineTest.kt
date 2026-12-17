package com.glass.widgets.feature.focus

import com.glass.widgets.core.util.AppJson
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PomodoroMachineTest {
    private val min = 60_000L
    private val t0 = 1_800_000_000_000L
    private val cfg = PomodoroSettings(focusMin = 25, shortBreakMin = 5, longBreakMin = 15, cyclesBeforeLong = 2,
        autoStartBreaks = true, autoStartFocus = false)

    @Test fun startPauseResumeKeepsElapsedTime() {
        var s = PomodoroMachine.initial(cfg)
        assertTrue(s.isIdle)
        s = PomodoroMachine.start(s, t0, cfg).state
        assertTrue(s.running)
        assertEquals(25 * min, s.remaining(t0))
        assertEquals(t0 + 25 * min, s.endsAt)

        s = PomodoroMachine.pause(s, t0 + 10 * min, cfg).state
        assertFalse(s.running)
        assertNull(s.endsAt)
        assertEquals(15 * min, s.remaining(t0 + 60 * min)) // le temps ne s'écoule pas en pause

        s = PomodoroMachine.start(s, t0 + 20 * min, cfg).state // reprise
        assertEquals(t0 + 35 * min, s.endsAt)
        assertEquals(10 * min, s.remaining(t0 + 25 * min))
    }

    @Test fun toggleAlternatesPauseAndResume() {
        var s = PomodoroMachine.toggle(PomodoroMachine.initial(cfg), t0, cfg).state
        assertTrue(s.running)
        s = PomodoroMachine.toggle(s, t0 + min, cfg).state
        assertFalse(s.running)
        assertEquals(min, s.accumulatedMs)
    }

    @Test fun focusEndRecordsSessionAndAutoStartsBreak() {
        val running = PomodoroMachine.start(PomodoroMachine.initial(cfg), t0, cfg).state
        val t = PomodoroMachine.reconcile(running, t0 + 26 * min, cfg)
        assertEquals(listOf(Phase.FOCUS), t.finishedPhases)
        assertEquals(1, t.sessions.size)
        assertEquals(25 * min, t.sessions[0].durationMs)
        assertEquals(t0 + 25 * min, t.sessions[0].endedAt)
        assertEquals(t0, t.sessions[0].startedAt)
        assertEquals(Phase.SHORT_BREAK, t.state.phase)
        assertTrue(t.state.running)
        assertEquals(t0 + 25 * min, t.state.segmentStart) // la pause part de la fin réelle, pas du moment du constat
        assertEquals(4 * min, t.state.remaining(t0 + 26 * min))
        assertEquals(1, t.state.completedInCycle)
    }

    @Test fun breakEndWaitsForUserWhenAutoStartFocusIsOff() {
        val running = PomodoroMachine.start(PomodoroMachine.initial(cfg), t0, cfg).state
        val t = PomodoroMachine.reconcile(running, t0 + 31 * min, cfg)
        assertEquals(listOf(Phase.FOCUS, Phase.SHORT_BREAK), t.finishedPhases)
        assertEquals(Phase.FOCUS, t.state.phase)
        assertFalse(t.state.running)
        assertTrue(t.state.isIdle)
        assertEquals(1, t.sessions.size)
    }

    @Test fun longBreakAfterConfiguredCyclesThenCycleResets() {
        val auto = cfg.copy(autoStartFocus = true)
        var s = PomodoroMachine.start(PomodoroMachine.initial(auto), t0, auto).state
        var sessions = 0
        // Constats successifs (alarmes reçues à l'heure) : focus → pause → focus (relancé auto) → pause longue.
        for (at in listOf(26L, 31L)) {
            val r = PomodoroMachine.reconcile(s, t0 + at * min, auto); s = r.state; sessions += r.sessions.size
        }
        assertEquals(Phase.FOCUS, s.phase)
        assertTrue(s.running)
        assertEquals(t0 + 55 * min, s.endsAt)
        val t = PomodoroMachine.reconcile(s, t0 + 55 * min + 1, auto)
        sessions += t.sessions.size
        assertEquals(2, sessions)
        assertEquals(Phase.LONG_BREAK, t.state.phase)
        assertEquals(2, t.state.completedInCycle)
        assertEquals(15 * min, t.state.phaseDurationMs)
        val after = PomodoroMachine.reconcile(t.state, t0 + 70 * min + 1, auto)
        assertEquals(Phase.FOCUS, after.state.phase)
        assertEquals(0, after.state.completedInCycle)
    }

    @Test fun reconcileIsIdempotent() {
        val s = PomodoroMachine.start(PomodoroMachine.initial(cfg), t0, cfg).state
        val first = PomodoroMachine.reconcile(s, t0 + 26 * min, cfg)
        val second = PomodoroMachine.reconcile(first.state, t0 + 26 * min, cfg)
        assertEquals(first.state, second.state)
        assertTrue(second.sessions.isEmpty())
        assertTrue(second.finishedPhases.isEmpty())
    }

    @Test fun simulatedRebootRestoresStateFromTimestamps() {
        val s = PomodoroMachine.start(PomodoroMachine.initial(cfg), t0, cfg).state
        // Le processus meurt : seul le JSON persistant subsiste.
        val json = AppJson.encodeToString(s)
        val restored = AppJson.decodeFromString<TimerState>(json)
        assertEquals(s, restored)
        // Redémarrage 10 min plus tard : décompte intact.
        assertEquals(15 * min, PomodoroMachine.reconcile(restored, t0 + 10 * min, cfg).state.remaining(t0 + 10 * min))
        // Téléphone éteint 3 h avec reprise auto de la concentration : pas de relance au-delà du délai de grâce.
        val auto = cfg.copy(autoStartFocus = true)
        val late = PomodoroMachine.reconcile(restored, t0 + 180 * min, auto)
        assertFalse(late.state.running)
        assertEquals(Phase.FOCUS, late.state.phase)
        assertEquals(1, late.sessions.size) // une seule session réellement écoulée
    }

    @Test fun pausedTimerNeverFinishesOnItsOwn() {
        val s = PomodoroMachine.pause(PomodoroMachine.start(PomodoroMachine.initial(cfg), t0, cfg).state, t0 + min, cfg).state
        val t = PomodoroMachine.reconcile(s, t0 + 1000 * min, cfg)
        assertEquals(s, t.state)
        assertTrue(t.sessions.isEmpty())
    }

    @Test fun resetAndSkipDoNotRecordSessions() {
        val s = PomodoroMachine.start(PomodoroMachine.initial(cfg), t0, cfg).state
        val reset = PomodoroMachine.reset(s, cfg)
        assertTrue(reset.state.isIdle)
        assertTrue(reset.sessions.isEmpty())
        val skip = PomodoroMachine.skip(s, t0 + 3 * min, cfg)
        assertEquals(Phase.SHORT_BREAK, skip.state.phase)
        assertFalse(skip.state.running)
        assertTrue(skip.sessions.isEmpty())
        assertEquals(0, skip.state.completedInCycle)
    }

    @Test fun newSettingsApplyOnNextStartWhenIdle() {
        val s = PomodoroMachine.initial(cfg)
        val custom = cfg.copy(focusMin = 50)
        assertEquals(50 * min, PomodoroMachine.start(s, t0, custom).state.phaseDurationMs)
    }

    @Test fun stopwatchCountsUpAndRecordsOnlyAboveOneMinute() {
        var s = PomodoroMachine.switchMode(PomodoroMachine.initial(cfg), TimerMode.STOPWATCH, cfg).state
        s = PomodoroMachine.start(s, t0, cfg).state
        assertEquals(30_000L, s.elapsed(t0 + 30_000))
        assertTrue(PomodoroMachine.finishStopwatch(s, t0 + 30_000, cfg).sessions.isEmpty())
        val done = PomodoroMachine.finishStopwatch(s, t0 + 12 * min, cfg)
        assertEquals(1, done.sessions.size)
        assertEquals(12 * min, done.sessions[0].durationMs)
        assertTrue(done.state.isIdle)
        // Le chronomètre ne « finit » jamais tout seul.
        assertEquals(s, PomodoroMachine.reconcile(s, t0 + 1000 * min, cfg).state)
    }

    @Test fun invalidSettingsAreClamped() {
        val n = PomodoroSettings(focusMin = 0, shortBreakMin = -3, longBreakMin = 999, cyclesBeforeLong = 0, dailyFocusGoalMin = -1).normalized()
        assertEquals(1, n.focusMin)
        assertEquals(1, n.shortBreakMin)
        assertEquals(120, n.longBreakMin)
        assertEquals(1, n.cyclesBeforeLong)
        assertEquals(0, n.dailyFocusGoalMin)
    }

    @Test fun notificationTextDescribesNextStep() {
        val next = TimerState(phase = Phase.FOCUS, running = false, phaseDurationMs = 25 * min)
        val (title, body) = FocusNotifications.message(Phase.SHORT_BREAK, next)
        assertEquals("Pause terminée", title)
        assertTrue(body.contains("concentration (25 min)"))
    }
}
