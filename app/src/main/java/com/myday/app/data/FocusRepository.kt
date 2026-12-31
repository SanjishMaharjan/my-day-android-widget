package com.myday.app.data

import com.myday.app.domain.FocusSession
import com.myday.app.domain.Moment
import com.myday.app.domain.Phase
import com.myday.app.domain.TimerState
import com.myday.app.domain.TimerStatus
import com.myday.app.domain.newId
import com.myday.app.domain.next
import com.myday.app.domain.pause
import com.myday.app.domain.ready
import com.myday.app.domain.reset
import com.myday.app.domain.resume
import com.myday.app.domain.session
import com.myday.app.domain.start
import com.myday.app.domain.MINUTE
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Sets the alarm for the end of a phase and shows what happens to the user. */
interface TimerSignals {
    /** The timer changed: the alarm and the running notification must match [timer] again. */
    fun follow(timer: TimerState, now: Moment, showOngoing: Boolean)

    fun finished(phase: Phase, next: TimerState)
}

class FocusRepository(
    private val store: Store,
    private val signals: TimerSignals,
    val now: () -> Moment,
) {
    // One change at a time, so the alarm and the open app cannot both end the same session.
    private val lock = Mutex()

    val recent: Flow<List<FocusSession>> = store.read { store.db.history().recentSessions(30) }

    private suspend fun timer() = store.state.data.first().timer

    private suspend fun set(timer: TimerState) {
        val saved = store.changeState { it.copy(timer = timer) }
        signals.follow(timer, now(), saved.settings.focusOngoing)
    }

    private suspend fun edit(change: (TimerState) -> TimerState) {
        settle()
        lock.withLock {
            val before = timer()
            val after = change(before)
            if (after != before) set(after)
        }
    }

    suspend fun start() = edit { if (it.status == TimerStatus.IDLE) it.start(now(), newId()) else it }

    suspend fun pause() = edit { it.pause(now()) }

    suspend fun resume() = edit { it.resume(now()) }

    /** Back to the full time. The time run so far is not kept. */
    suspend fun reset() = edit { it.reset() }

    /** Ends early. A focus session is kept as interrupted. */
    suspend fun stop() {
        settle()
        lock.withLock {
            val timer = timer()
            if (timer.status == TimerStatus.IDLE) return
            keep(timer)
            val settings = store.settings()
            set(if (timer.phase == Phase.FOCUS) timer.reset() else timer.next(settings))
        }
    }

    /** Chooses what to run next. Ignored while a timer is under way, so nothing is lost by a stray tap. */
    suspend fun choose(phase: Phase, minutes: Int? = null) {
        val settings = store.settings()
        edit {
            if (it.status != TimerStatus.IDLE) it
            else it.ready(phase, settings).let { new -> if (minutes == null) new else new.copy(plannedMillis = minutes * MINUTE) }
        }
    }

    /** A timer that is not under way takes over new lengths at once, and the notification its switch. */
    suspend fun settingsChanged() {
        choose(timer().phase)
        signals.follow(timer(), now(), store.settings().focusOngoing)
    }

    suspend fun setTask(id: String?, title: String?) = edit { it.copy(taskId = id, taskTitle = title) }

    /**
     * Ends a phase whose time is up. Called by the alarm, and again whenever the app or a widget looks at
     * the timer, so a late or lost alarm changes nothing but the moment of the notification.
     */
    suspend fun settle() = lock.withLock {
        val timer = timer()
        if (!timer.isOver(now())) return@withLock
        val settings = store.settings()
        // First the session, then the timer. A crash in between repeats this, and the id prevents a copy.
        keep(timer)
        var next = timer.next(settings)
        if (settings.autoStartBreaks && next.phase != Phase.FOCUS) next = next.start(now(), newId())
        set(next)
        if (settings.focusAlerts) signals.finished(timer.phase, next)
    }

    /** After a restart of the phone, an update of the app or a change of the clock. */
    suspend fun recover() {
        store.ready()
        settle()
        signals.follow(timer(), now(), store.settings().focusOngoing)
    }

    suspend fun deleteSession(session: FocusSession) =
        store.change(alsoDay = session.day) { history().deleteSession(session.id) }

    private suspend fun keep(timer: TimerState) {
        val session = timer.session(now(), ZoneId.systemDefault()) ?: return
        store.change(alsoDay = session.day) { history().addSessions(listOf(session)) }
    }
}
