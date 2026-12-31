package com.myday.app.domain

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

@Serializable
enum class Phase { FOCUS, SHORT_BREAK, LONG_BREAK }

@Serializable
enum class TimerStatus { IDLE, RUNNING, PAUSED }

/**
 * A point in time on both of the phone's clocks. The one counting since start-up cannot be changed by
 * the user or the network but begins again at each restart; then only the wall clock is left.
 */
@Serializable
data class Moment(val wallMillis: Long, val sinceBootMillis: Long, val boot: Int) {
    fun until(later: Moment): Long = (
        if (boot == later.boot) later.sinceBootMillis - sinceBootMillis else later.wallMillis - wallMillis
        ).coerceAtLeast(0)
}

/**
 * The timer, saved on every change. Nothing counts in the background: the time left always follows from
 * when it was last started, so it is right after the app was closed or the phone restarted.
 */
@Serializable
data class TimerState(
    val phase: Phase = Phase.FOCUS,
    val status: TimerStatus = TimerStatus.IDLE,
    val plannedMillis: Long = 25 * MINUTE,
    /** Time run before the last start or resume. */
    val ranMillis: Long = 0,
    val runningSince: Moment? = null,
    val startedAt: Long = 0,
    val sessionId: String = "",
    val taskId: String? = null,
    val taskTitle: String? = null,
    /** Focus sessions finished since the last long break. */
    val rounds: Int = 0,
) {
    fun elapsed(now: Moment): Long =
        (ranMillis + (runningSince?.until(now) ?: 0)).coerceAtMost(plannedMillis)

    fun left(now: Moment): Long = plannedMillis - elapsed(now)

    fun isOver(now: Moment): Boolean = status == TimerStatus.RUNNING && left(now) == 0L
}

const val MINUTE = 60_000L

fun Settings.minutesOf(phase: Phase): Int = when (phase) {
    Phase.FOCUS -> focusMinutes
    Phase.SHORT_BREAK -> shortBreakMinutes
    Phase.LONG_BREAK -> longBreakMinutes
}

fun TimerState.start(now: Moment, id: String): TimerState = copy(
    status = TimerStatus.RUNNING,
    ranMillis = 0,
    runningSince = now,
    startedAt = now.wallMillis,
    sessionId = id,
)

fun TimerState.pause(now: Moment): TimerState =
    if (status != TimerStatus.RUNNING) this
    else copy(status = TimerStatus.PAUSED, ranMillis = elapsed(now), runningSince = null)

fun TimerState.resume(now: Moment): TimerState =
    if (status != TimerStatus.PAUSED) this else copy(status = TimerStatus.RUNNING, runningSince = now)

/** Back to the full time, not running. */
fun TimerState.reset(): TimerState =
    copy(status = TimerStatus.IDLE, ranMillis = 0, runningSince = null, sessionId = "", startedAt = 0)

/** A fresh timer for [phase]. The task stays chosen, for the next round. */
fun TimerState.ready(phase: Phase, settings: Settings): TimerState =
    reset().copy(phase = phase, plannedMillis = settings.minutesOf(phase) * MINUTE)

/** What comes after a phase that ran to its end. */
fun TimerState.next(settings: Settings): TimerState {
    if (phase != Phase.FOCUS) {
        return ready(Phase.FOCUS, settings).copy(rounds = if (phase == Phase.LONG_BREAK) 0 else rounds)
    }
    val done = rounds + 1
    val long = done >= settings.roundsBeforeLongBreak
    return ready(if (long) Phase.LONG_BREAK else Phase.SHORT_BREAK, settings).copy(rounds = done)
}

/** The session to keep, or null for a break or a timer that never ran. */
fun TimerState.session(now: Moment, zone: ZoneId): FocusSession? {
    if (phase != Phase.FOCUS || status == TimerStatus.IDLE) return null
    val focused = elapsed(now)
    if (focused < 1000) return null
    // If the end was noticed late, the session still ended on time.
    val late = runningSince?.let { ranMillis + it.until(now) - plannedMillis }?.coerceAtLeast(0) ?: 0
    return FocusSession(
        id = sessionId,
        day = Instant.ofEpochMilli(startedAt).atZone(zone).toLocalDate().toEpochDay(),
        startedAt = startedAt,
        endedAt = now.wallMillis - late,
        plannedMillis = plannedMillis,
        focusedMillis = focused,
        completed = focused >= plannedMillis,
        taskId = taskId,
        taskTitle = taskTitle,
    )
}
