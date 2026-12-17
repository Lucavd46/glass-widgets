package com.glass.widgets.feature.focus

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FocusRepositoryTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val min = 60_000L
    private var now = LocalDateTime.parse("2026-12-17T09:00:00").atZone(zone).toInstant().toEpochMilli()
    private lateinit var db: FocusDatabase
    private val effects = RecordingEffects()

    class RecordingEffects : FocusEffects {
        val finished = mutableListOf<Phase>()
        var dataChanges = 0
        override suspend fun timerChanged(state: TimerState, finished: List<Phase>) { this.finished += finished }
        override suspend fun dataChanged() { dataChanges++ }
    }

    private fun repo() = FocusRepository(db, effects, clock = { now }, zone = { zone })

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FocusDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    @Test fun timerStateSurvivesRestartAndRecordsSession() = runTest {
        val r1 = repo()
        r1.updateSettings(PomodoroSettings(focusMin = 20, autoStartBreaks = false))
        val started = r1.start()
        assertTrue(started.running)
        assertEquals(20 * min, started.phaseDurationMs)
        now += 5 * min
        r1.pause()
        now += 60 * min
        r1.start() // reprise : reste 15 min

        // « Redémarrage » : nouveau dépôt sur la même base, 16 min plus tard.
        now += 16 * min
        val r2 = repo()
        val s = r2.state()
        assertEquals(Phase.SHORT_BREAK, s.phase)
        assertFalse(s.running) // autoStartBreaks = false
        assertEquals(listOf(Phase.FOCUS), effects.finished)
        val stats = r2.stats()
        assertEquals(1, stats.todaySessions)
        assertEquals(20, stats.todayMinutes)
        // Idempotent : un second constat n'ajoute rien.
        r2.state()
        assertEquals(1, r2.stats().todaySessions)
    }

    @Test fun resetReturnsToIdleFocus() = runTest {
        val r = repo()
        r.start(); now += 3 * min
        val s = r.reset()
        assertTrue(s.isIdle)
        assertEquals(Phase.FOCUS, s.phase)
        assertEquals(0, r.stats().totalSessions)
    }

    @Test fun observeStateEmitsPersistedState() = runTest {
        val r = repo()
        r.start()
        assertTrue(r.observeState().first().running)
    }

    @Test fun tasksOrderingDoneAndBlankRefused() = runTest {
        val r = repo()
        assertNull(r.addTask("   "))
        val low = r.addTask("Ranger", priority = 0)!!
        val high = r.addTask("Rendre le devoir", priority = 2, dueMillis = now + 3_600_000)!!
        val normal = r.addTask("Courses", priority = 1)!!
        assertEquals(listOf(high, normal, low), r.openTasks(10).map { it.id })
        r.setTaskDone(high, true)
        assertEquals(listOf(normal, low), r.openTasks(10).map { it.id })
        assertTrue(r.observeTasks().first().first { it.id == high }.done)
        r.toggleTask(high)
        assertEquals(high, r.openTasks(1).single().id)
        r.setTaskDone(low, true)
        r.deleteDoneTasks()
        assertEquals(2, r.observeTasks().first().size)
        assertTrue(effects.dataChanges > 0)
    }

    @Test fun goalsCheckboxCounterAndDailyReset() = runTest {
        val r = repo()
        assertNull(r.addGoal(""))
        val water = r.addGoal("Boire de l'eau", target = 3)!!
        val sport = r.addGoal("Sport")!!
        repeat(3) { r.tapGoal(water) }
        r.tapGoal(sport)
        var goals = r.goalsToday()
        assertEquals(listOf("Boire de l'eau", "Sport"), goals.map { it.goal.title })
        assertTrue(goals.all { it.done })
        assertTrue(goals[0].isCounter)
        r.tapGoal(water) // revient à 0 après l'objectif atteint
        assertEquals(0, r.goalsToday()[0].count)
        r.adjustGoal(water, 10)
        assertEquals(3, r.goalsToday()[0].count) // borné à l'objectif

        now += 24 * 3_600_000L // lendemain
        goals = r.goalsToday()
        assertTrue(goals.none { it.done })

        r.moveGoal(sport, -1)
        assertEquals(listOf("Sport", "Boire de l'eau"), r.goalsToday().map { it.goal.title })
        r.deleteGoal(sport)
        assertEquals(1, r.goalsToday().size)
    }

    @Test fun invalidStoredStateFallsBackToInitial() = runTest {
        db.dao().putKv(KvEntity(FocusRepository.KEY_STATE, "{pas du json"))
        db.dao().putKv(KvEntity(FocusRepository.KEY_SETTINGS, "???"))
        val r = repo()
        assertEquals(PomodoroSettings(), r.settings())
        assertTrue(r.state().isIdle)
    }

    @Test fun taskSourceExposesOpenTasksForOtherFeatures() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shared = FocusRepository.get(context)
        shared.addTask("Réviser", priority = 2)
        shared.addTask("Faite", priority = 2)?.let { shared.setTaskDone(it, true) }
        val items = FocusFeature.tasks(context).priorityTasks(5)
        assertEquals(listOf("Réviser"), items.map { it.title })
        assertEquals(2, items.single().priority)
        assertFalse(items.single().done)
    }
}
