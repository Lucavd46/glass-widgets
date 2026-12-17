package com.glass.widgets.feature.focus

import android.content.Context
import com.glass.widgets.core.util.AppJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Effets de bord déclenchés par le dépôt (alarmes, notifications, rafraîchissement des widgets). */
interface FocusEffects {
    suspend fun timerChanged(state: TimerState, finished: List<Phase>) {}
    suspend fun dataChanged() {}

    object None : FocusEffects
}

data class GoalStatus(val goal: GoalEntity, val count: Int) {
    val done: Boolean get() = count >= goal.target
    val isCounter: Boolean get() = goal.target > 1
}

class FocusRepository(
    db: FocusDatabase,
    private val effects: FocusEffects = FocusEffects.None,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val dao = db.dao()
    private val mutex = Mutex()

    fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate()
    private fun dayKey(d: LocalDate = today()) = d.toString()

    // ---------- Réglages ----------
    private fun decodeSettings(json: String?) =
        json?.let { runCatching { AppJson.decodeFromString<PomodoroSettings>(it) }.getOrNull() }?.normalized() ?: PomodoroSettings()

    suspend fun settings(): PomodoroSettings = decodeSettings(dao.kv(KEY_SETTINGS))
    fun observeSettings(): Flow<PomodoroSettings> = dao.observeKv(KEY_SETTINGS).map { decodeSettings(it) }

    suspend fun updateSettings(newSettings: PomodoroSettings) {
        val s = newSettings.normalized()
        mutex.withLock {
            dao.putKv(KvEntity(KEY_SETTINGS, AppJson.encodeToString(s)))
            // Si le minuteur n'a pas démarré, la nouvelle durée s'applique immédiatement.
            val st = rawState()
            if (st.isIdle && st.mode == TimerMode.POMODORO) saveState(st.copy(phaseDurationMs = s.durationMs(st.phase)))
        }
        effects.timerChanged(state(), emptyList())
    }

    // ---------- Minuteur ----------
    private fun decodeState(json: String?): TimerState? = json?.let { runCatching { AppJson.decodeFromString<TimerState>(it) }.getOrNull() }
    private suspend fun rawState(): TimerState = decodeState(dao.kv(KEY_STATE)) ?: PomodoroMachine.initial(settings())
    private suspend fun saveState(s: TimerState) = dao.putKv(KvEntity(KEY_STATE, AppJson.encodeToString(s)))

    fun observeState(): Flow<TimerState> = combine(dao.observeKv(KEY_STATE), observeSettings()) { json, settings ->
        decodeState(json) ?: PomodoroMachine.initial(settings)
    }

    /** État courant, après application des fins de phase échues (enregistre les sessions correspondantes). */
    suspend fun state(): TimerState = apply { s, now, cfg -> PomodoroMachine.reconcile(s, now, cfg) }

    suspend fun toggle() = apply { s, now, cfg -> PomodoroMachine.toggle(s, now, cfg) }
    suspend fun start() = apply { s, now, cfg -> PomodoroMachine.start(s, now, cfg) }
    suspend fun pause() = apply { s, now, cfg -> PomodoroMachine.pause(s, now, cfg) }
    suspend fun reset() = apply { s, _, cfg -> PomodoroMachine.reset(s, cfg) }
    suspend fun skip() = apply { s, now, cfg -> PomodoroMachine.skip(s, now, cfg) }
    suspend fun finishStopwatch() = apply { s, now, cfg -> PomodoroMachine.finishStopwatch(s, now, cfg) }
    suspend fun switchMode(mode: TimerMode) = apply { s, _, cfg -> PomodoroMachine.switchMode(s, mode, cfg) }

    private suspend fun apply(op: (TimerState, Long, PomodoroSettings) -> Transition): TimerState {
        val (result, changed) = mutex.withLock {
            val before = rawState()
            val t = op(before, clock(), settings())
            t.sessions.forEach { dao.insertSession(FocusSessionEntity(mode = it.mode.name, startedAt = it.startedAt, endedAt = it.endedAt, durationMs = it.durationMs)) }
            if (t.state != before || dao.kv(KEY_STATE) == null) saveState(t.state)
            t to (t.state != before || t.sessions.isNotEmpty())
        }
        if (changed) effects.timerChanged(result.state, result.finishedPhases)
        return result.state
    }

    // ---------- Tâches ----------
    fun observeTasks(): Flow<List<TaskEntity>> = dao.observeTasks()
    suspend fun openTasks(limit: Int): List<TaskEntity> = dao.openTasks(limit.coerceAtLeast(0))

    /** Ajoute une tâche ; titre vide refusé. */
    suspend fun addTask(title: String, priority: Int = 1, dueMillis: Long? = null): Long? {
        val t = title.trim()
        if (t.isEmpty()) return null
        val id = dao.upsertTask(TaskEntity(title = t.take(120), priority = priority.coerceIn(0, 2), dueMillis = dueMillis, createdAt = clock()))
        effects.dataChanged()
        return id
    }

    suspend fun updateTask(task: TaskEntity) {
        if (task.title.isBlank()) return
        dao.upsertTask(task.copy(title = task.title.trim().take(120), priority = task.priority.coerceIn(0, 2)))
        effects.dataChanged()
    }

    suspend fun setTaskDone(id: Long, done: Boolean) {
        val t = dao.task(id) ?: return
        dao.upsertTask(t.copy(done = done, doneAt = if (done) clock() else null))
        effects.dataChanged()
    }

    suspend fun toggleTask(id: Long) {
        val t = dao.task(id) ?: return
        setTaskDone(id, !t.done)
    }

    suspend fun deleteTask(id: Long) { dao.deleteTask(id); effects.dataChanged() }
    suspend fun deleteDoneTasks() { dao.deleteDoneTasks(); effects.dataChanged() }

    // ---------- Objectifs quotidiens ----------
    suspend fun goalsToday(): List<GoalStatus> {
        val progress = dao.progressOf(dayKey()).associate { it.goalId to it.count }
        return dao.goals().map { GoalStatus(it, progress[it.id] ?: 0) }
    }

    fun observeGoalsToday(day: LocalDate = today()): Flow<List<GoalStatus>> =
        combine(dao.observeGoals(), dao.observeProgressOf(dayKey(day))) { goals, progress ->
            val p = progress.associate { it.goalId to it.count }
            goals.map { GoalStatus(it, p[it.id] ?: 0) }
        }

    suspend fun addGoal(title: String, target: Int = 1): Long? {
        val t = title.trim()
        if (t.isEmpty()) return null
        val nextIndex = (dao.goals().maxOfOrNull { it.sortIndex } ?: -1) + 1
        val id = dao.upsertGoal(GoalEntity(title = t.take(80), target = target.coerceIn(1, 99), sortIndex = nextIndex, createdAt = clock()))
        effects.dataChanged()
        return id
    }

    suspend fun deleteGoal(id: Long) { dao.deleteGoalProgress(id); dao.deleteGoal(id); effects.dataChanged() }

    suspend fun moveGoal(id: Long, delta: Int) {
        val list = dao.goals().toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        val a = list[i]; list[i] = list[j]; list[j] = a
        list.forEachIndexed { idx, g -> if (g.sortIndex != idx) dao.upsertGoal(g.copy(sortIndex = idx)) }
        effects.dataChanged()
    }

    /** Case à cocher : bascule 0 ↔ objectif ; compteur : +1 (revient à 0 après l'objectif atteint). */
    suspend fun tapGoal(goalId: Long) {
        val goal = dao.goals().firstOrNull { it.id == goalId } ?: return
        val day = dayKey()
        val current = dao.progressOf(day).firstOrNull { it.goalId == goalId }?.count ?: 0
        val next = if (goal.target <= 1) (if (current >= 1) 0 else 1) else (if (current >= goal.target) 0 else current + 1)
        dao.upsertProgress(GoalProgressEntity(goalId, day, next))
        dao.purgeProgressBefore(today().minusDays(60).toString())
        effects.dataChanged()
    }

    suspend fun adjustGoal(goalId: Long, delta: Int) {
        val goal = dao.goals().firstOrNull { it.id == goalId } ?: return
        val day = dayKey()
        val current = dao.progressOf(day).firstOrNull { it.goalId == goalId }?.count ?: 0
        dao.upsertProgress(GoalProgressEntity(goalId, day, (current + delta).coerceIn(0, goal.target)))
        effects.dataChanged()
    }

    // ---------- Statistiques ----------
    private fun statsFrom(): Long = today().minusDays(400).atStartOfDay(zone()).toInstant().toEpochMilli()
    suspend fun stats(): FocusStatsSummary = FocusStats.compute(dao.sessionsSince(statsFrom()), today(), zone())
    fun observeStats(): Flow<FocusStatsSummary> = dao.observeSessionsSince(statsFrom()).map { FocusStats.compute(it, today(), zone()) }

    companion object {
        const val KEY_STATE = "timer_state"
        const val KEY_SETTINGS = "pomodoro_settings"

        @Volatile private var instance: FocusRepository? = null
        fun get(context: Context): FocusRepository = instance ?: synchronized(this) {
            instance ?: FocusRepository(FocusDatabase.get(context), AndroidFocusEffects(context.applicationContext)).also { instance = it }
        }
    }
}
