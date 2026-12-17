package com.glass.widgets.feature.focus

import kotlinx.serialization.Serializable

@Serializable
enum class TimerMode { POMODORO, STOPWATCH }

@Serializable
enum class Phase(val label: String) { FOCUS("Concentration"), SHORT_BREAK("Pause courte"), LONG_BREAK("Pause longue") }

/** Réglages Pomodoro (globaux : un seul minuteur pour toute l'app). */
@Serializable
data class PomodoroSettings(
    val focusMin: Int = 25,
    val shortBreakMin: Int = 5,
    val longBreakMin: Int = 15,
    val cyclesBeforeLong: Int = 4,
    val autoStartBreaks: Boolean = true,
    val autoStartFocus: Boolean = false,
    /** Objectif quotidien de minutes de concentration (0 = désactivé). */
    val dailyFocusGoalMin: Int = 0,
) {
    fun normalized() = copy(
        focusMin = focusMin.coerceIn(1, 180),
        shortBreakMin = shortBreakMin.coerceIn(1, 60),
        longBreakMin = longBreakMin.coerceIn(1, 120),
        cyclesBeforeLong = cyclesBeforeLong.coerceIn(1, 12),
        dailyFocusGoalMin = dailyFocusGoalMin.coerceIn(0, 24 * 60),
    )

    fun durationMs(phase: Phase): Long = 60_000L * when (phase) {
        Phase.FOCUS -> focusMin
        Phase.SHORT_BREAK -> shortBreakMin
        Phase.LONG_BREAK -> longBreakMin
    }
}

/**
 * État persistant du minuteur, fondé uniquement sur des horodatages (horloge murale) : il survit à la mort du
 * processus et au redémarrage. Aucun compteur en mémoire.
 */
@Serializable
data class TimerState(
    val mode: TimerMode = TimerMode.POMODORO,
    val phase: Phase = Phase.FOCUS,
    val running: Boolean = false,
    /** Début du segment en cours (ms, horloge murale) si [running]. */
    val segmentStart: Long? = null,
    /** Temps écoulé dans la phase avant le segment en cours. */
    val accumulatedMs: Long = 0,
    val phaseDurationMs: Long = 25 * 60_000L,
    /** Sessions de concentration terminées dans le cycle courant. */
    val completedInCycle: Int = 0,
    /** Premier démarrage de la phase (pour l'historique). */
    val phaseStartedAt: Long? = null,
) {
    fun elapsed(now: Long): Long = accumulatedMs + if (running && segmentStart != null) (now - segmentStart).coerceAtLeast(0) else 0
    fun remaining(now: Long): Long = (phaseDurationMs - elapsed(now)).coerceAtLeast(0)
    val isIdle: Boolean get() = !running && accumulatedMs == 0L
    /** Fin prévue de la phase en cours (Pomodoro en marche uniquement). */
    val endsAt: Long? get() = if (running && mode == TimerMode.POMODORO && segmentStart != null) segmentStart + (phaseDurationMs - accumulatedMs) else null
}

/** Session de concentration terminée, à enregistrer dans les statistiques. */
data class CompletedSession(val mode: TimerMode, val startedAt: Long, val endedAt: Long, val durationMs: Long)

/** Résultat d'une transition : nouvel état, sessions à enregistrer, phases terminées (pour notifier). */
data class Transition(val state: TimerState, val sessions: List<CompletedSession> = emptyList(), val finishedPhases: List<Phase> = emptyList())

/** Machine à états Pomodoro / chronomètre — fonctions pures, testables. */
object PomodoroMachine {
    /** Au-delà de ce retard, une phase de concentration n'est pas relancée automatiquement (appareil éteint…). */
    const val AUTO_START_GRACE_MS = 2 * 60_000L
    /** Un chronomètre de moins d'une minute n'est pas compté. */
    const val MIN_STOPWATCH_MS = 60_000L

    fun initial(settings: PomodoroSettings, mode: TimerMode = TimerMode.POMODORO) =
        TimerState(mode = mode, phaseDurationMs = settings.normalized().durationMs(Phase.FOCUS))

    fun start(s: TimerState, now: Long, settings: PomodoroSettings): Transition {
        val r = reconcile(s, now, settings)
        val st = r.state
        if (st.running) return r
        val duration = if (st.isIdle && st.mode == TimerMode.POMODORO) settings.normalized().durationMs(st.phase) else st.phaseDurationMs
        return r.copy(state = st.copy(running = true, segmentStart = now, phaseDurationMs = duration, phaseStartedAt = st.phaseStartedAt ?: now))
    }

    fun pause(s: TimerState, now: Long, settings: PomodoroSettings): Transition {
        val r = reconcile(s, now, settings)
        val st = r.state
        if (!st.running) return r
        return r.copy(state = st.copy(running = false, accumulatedMs = st.elapsed(now), segmentStart = null))
    }

    fun toggle(s: TimerState, now: Long, settings: PomodoroSettings): Transition =
        if (reconcile(s, now, settings).state.running) pause(s, now, settings) else start(s, now, settings)

    /** Remise à zéro : retour à la concentration, cycle remis à zéro. Rien n'est enregistré. */
    fun reset(s: TimerState, settings: PomodoroSettings): Transition = Transition(initial(settings, s.mode))

    fun switchMode(s: TimerState, mode: TimerMode, settings: PomodoroSettings): Transition =
        if (s.mode == mode) Transition(s) else Transition(initial(settings, mode))

    /** Chronomètre : termine et enregistre la session (si ≥ 1 min), puis remet à zéro. */
    fun finishStopwatch(s: TimerState, now: Long, settings: PomodoroSettings): Transition {
        if (s.mode != TimerMode.STOPWATCH) return Transition(s)
        val elapsed = s.elapsed(now)
        val sessions = if (elapsed >= MIN_STOPWATCH_MS) listOf(CompletedSession(TimerMode.STOPWATCH, s.phaseStartedAt ?: (now - elapsed), now, elapsed)) else emptyList()
        return Transition(initial(settings, TimerMode.STOPWATCH), sessions)
    }

    /** Passe à la phase suivante sans enregistrer la phase en cours. */
    fun skip(s: TimerState, now: Long, settings: PomodoroSettings): Transition {
        if (s.mode != TimerMode.POMODORO) return Transition(s)
        val r = reconcile(s, now, settings)
        val (next, cycle) = nextPhase(r.state.phase, r.state.completedInCycle, settings, countFocus = false)
        return r.copy(state = TimerState(TimerMode.POMODORO, next, false, null, 0, settings.normalized().durationMs(next), cycle))
    }

    private fun nextPhase(current: Phase, completedInCycle: Int, settings: PomodoroSettings, countFocus: Boolean): Pair<Phase, Int> {
        val cfg = settings.normalized()
        return when (current) {
            Phase.FOCUS -> if (!countFocus) Phase.SHORT_BREAK to completedInCycle else {
                val done = completedInCycle + 1
                (if (done % cfg.cyclesBeforeLong == 0) Phase.LONG_BREAK else Phase.SHORT_BREAK) to done
            }
            Phase.SHORT_BREAK -> Phase.FOCUS to completedInCycle
            Phase.LONG_BREAK -> Phase.FOCUS to 0
        }
    }

    /**
     * Applique les fins de phase survenues jusqu'à [now] (alarme reçue en retard, processus tué, redémarrage).
     * Idempotent : appeler deux fois au même instant ne change rien.
     */
    fun reconcile(s: TimerState, now: Long, settings: PomodoroSettings): Transition {
        if (s.mode != TimerMode.POMODORO) return Transition(s)
        val cfg = settings.normalized()
        var st = s
        val sessions = mutableListOf<CompletedSession>()
        val finished = mutableListOf<Phase>()
        var guard = 0
        while (st.running && st.elapsed(now) >= st.phaseDurationMs && guard++ < 64) {
            val endAt = st.endsAt ?: now
            if (st.phase == Phase.FOCUS) {
                sessions += CompletedSession(TimerMode.POMODORO, st.phaseStartedAt ?: (endAt - st.phaseDurationMs), endAt, st.phaseDurationMs)
            }
            finished += st.phase
            val (next, cycle) = nextPhase(st.phase, st.completedInCycle, cfg, countFocus = true)
            val auto = when (next) {
                Phase.FOCUS -> cfg.autoStartFocus && now - endAt < AUTO_START_GRACE_MS
                else -> cfg.autoStartBreaks
            }
            st = TimerState(
                mode = TimerMode.POMODORO, phase = next, running = auto,
                segmentStart = if (auto) endAt else null, accumulatedMs = 0,
                phaseDurationMs = cfg.durationMs(next), completedInCycle = cycle,
                phaseStartedAt = if (auto) endAt else null,
            )
        }
        return Transition(st, sessions, finished)
    }
}
