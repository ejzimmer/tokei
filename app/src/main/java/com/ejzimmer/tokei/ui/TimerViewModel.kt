package com.ejzimmer.tokei.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ejzimmer.tokei.alarm.AlarmEvents
import com.ejzimmer.tokei.alarm.AlarmScheduler
import com.ejzimmer.tokei.alarm.AlarmService
import com.ejzimmer.tokei.alarm.BreadReminderScheduler
import com.ejzimmer.tokei.alarm.CountdownNotifier
import com.ejzimmer.tokei.alarm.WorkNotifier
import com.ejzimmer.tokei.alarm.WorkReminderScheduler
import com.ejzimmer.tokei.audio.AlarmPlayer
import com.ejzimmer.tokei.audio.soundById
import com.ejzimmer.tokei.data.MAX_POMODORO_MINUTES
import com.ejzimmer.tokei.data.PomodoroPhase
import com.ejzimmer.tokei.data.RunCounts
import com.ejzimmer.tokei.data.TimerData
import com.ejzimmer.tokei.data.TimerKind
import com.ejzimmer.tokei.data.TimerRepository
import com.ejzimmer.tokei.data.TimerStatus
import com.ejzimmer.tokei.data.WORK_TIMER_ID
import com.ejzimmer.tokei.data.WorkSchedule
import com.ejzimmer.tokei.data.WorkState
import com.ejzimmer.tokei.data.claimedForStart
import com.ejzimmer.tokei.data.cycleCompleted
import com.ejzimmer.tokei.data.isBread
import com.ejzimmer.tokei.data.isBreadDone
import com.ejzimmer.tokei.data.isBreadWaitingForFridge
import com.ejzimmer.tokei.data.isWorkTimer
import com.ejzimmer.tokei.data.localDateOf
import com.ejzimmer.tokei.data.markFinished
import com.ejzimmer.tokei.data.putBreadInFridge
import com.ejzimmer.tokei.data.reconciled
import com.ejzimmer.tokei.data.restartBread
import com.ejzimmer.tokei.data.restoreSavedDurations
import com.ejzimmer.tokei.data.runStarted
import com.ejzimmer.tokei.data.runStopped
import com.ejzimmer.tokei.data.saveDurationsIfUnset
import com.ejzimmer.tokei.data.setUpBreadProof
import com.ejzimmer.tokei.data.setUpBreadShaping
import com.ejzimmer.tokei.data.setUpLongerBreadProof
import com.ejzimmer.tokei.data.setRemainingMs
import com.ejzimmer.tokei.data.stopwatchElapsedAt
import com.ejzimmer.tokei.data.withHeadRemainingEdited
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class DurationField { HOURS, MINUTES, SECONDS }

class TimerViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = TimerRepository(application)
    private val previewPlayer = AlarmPlayer()

    private val _timers = MutableStateFlow<List<TimerData>>(repository.load())
    val timers: StateFlow<List<TimerData>> = _timers.asStateFlow()

    // Bumped on every tick so Compose recomposes the live countdown text even
    // when nothing about the underlying TimerData actually changed.
    private val _clockTick = MutableStateFlow(0L)
    val clockTick: StateFlow<Long> = _clockTick.asStateFlow()

    private val _workState = MutableStateFlow(repository.loadWorkState())
    val workState: StateFlow<WorkState> = _workState.asStateFlow()

    init {
        catchUpWork()
        persist()
        WorkReminderScheduler.scheduleAll(application)

        // AlarmReceiver is the single authority for "this timer just
        // finished" -- it always persists the transition, and tells us here
        // if we're also open so the UI updates immediately.
        viewModelScope.launch {
            AlarmEvents.timerFinished.collect { event ->
                CountdownNotifier.cancel(getApplication<Application>(), event.timerId)
                // Same transition AlarmReceiver just persisted, applied to the
                // copy held here -- both start from the pre-ring phase, so
                // they land on the same side rather than flipping twice.
                mutate(event.timerId) { it.markFinished(event.finishedAtEpochMs) }
            }
        }
        viewModelScope.launch {
            AlarmEvents.timerStopped.collect { timerId ->
                mutate(timerId) {
                    if (it.status == TimerStatus.RINGING) {
                        it.status = TimerStatus.IDLE
                        it.finishedAtEpochMs = null
                    }
                }
            }
        }
        viewModelScope.launch {
            AlarmEvents.workChanged.collect {
                // AlarmReceiver already wrote both halves of the rollover to
                // disk; re-read rather than trying to replay it here.
                _timers.value = repository.loadRaw()
                _workState.value = repository.loadWorkState()
            }
        }
        viewModelScope.launch {
            AlarmEvents.timersChanged.collect {
                _timers.value = repository.loadRaw()
            }
        }
        viewModelScope.launch {
            var lastDay = LocalDate.now().toEpochDay()
            while (true) {
                delay(250)
                _clockTick.value = System.currentTimeMillis()

                // Crossing midnight can retire a work day that was never
                // worked, which changes which day the timer is counting for.
                val today = LocalDate.now().toEpochDay()
                if (today != lastDay) {
                    lastDay = today
                    catchUpWork()
                }
            }
        }
    }

    private fun persist() = repository.save(_timers.value)

    private fun mutate(timerId: String, block: (TimerData) -> Unit) {
        val list = _timers.value.toMutableList()
        val index = list.indexOfFirst { it.id == timerId }
        if (index == -1) return
        // Mutate a fresh copy, not the object already sitting in _timers.value:
        // TimerData's fields are var, so mutating the original in place would
        // make the "old" and "new" list contents identical by the time
        // StateFlow compares them, and it silently drops updates that look
        // like no-ops -- which is exactly what looked like "typing does
        // nothing" from the UI.
        val copy = list[index].copy()
        block(copy)
        list[index] = copy
        _timers.value = list
        persist()
    }

    /** Returns the new timer's id, so the UI can bring it into view. */
    fun addTimer(kind: TimerKind = TimerKind.COUNTDOWN): String {
        val list = _timers.value.toMutableList()
        val name = when (kind) {
            TimerKind.POMODORO -> "Pomodoro ${list.count { it.isPomodoro } + 1}"
            TimerKind.STOPWATCH -> "Stopwatch ${list.count { it.isStopwatch } + 1}"
            TimerKind.COUNTDOWN ->
                "Timer ${list.count { !it.isWorkTimer && !it.isPomodoro && !it.isStopwatch } + 1}"
        }
        val timer = repository.createTimer(name, kind)
        list.add(timer)
        _timers.value = list
        persist()
        return timer.id
    }

    fun deleteTimer(timerId: String) {
        val timer = _timers.value.find { it.id == timerId } ?: return
        // The work timer is part of the app, not a timer you made.
        if (timer.isWorkTimer) return
        val context = getApplication<Application>()
        if (timer.status == TimerStatus.RUNNING) {
            AlarmScheduler.cancel(context, timerId)
            CountdownNotifier.cancel(context, timerId)
        }
        if (timer.status == TimerStatus.RINGING) AlarmService.stop(context, timerId)
        BreadReminderScheduler.cancel(context, timerId)
        RunCounts.clear(timerId)
        _timers.value = _timers.value.filterNot { it.id == timerId }
        persist()
    }

    // Blank is allowed here: the UI decides when an empty name should fall
    // back to "Timer" (on focus loss), not every debounced keystroke while
    // the user is still mid-edit.
    fun rename(timerId: String, name: String) {
        val wasBread = _timers.value.find { it.id == timerId }?.isBread ?: return
        mutate(timerId) {
            it.name = name
            if (!wasBread && it.isBread && it.status == TimerStatus.IDLE) it.restartBread()
        }
        val isBread = _timers.value.find { it.id == timerId }?.isBread ?: return
        if (wasBread && !isBread) BreadReminderScheduler.cancel(getApplication<Application>(), timerId)
    }

    fun setSound(timerId: String, soundId: String) = mutate(timerId) { it.soundId = soundId }

    fun setRestSound(timerId: String, soundId: String) = mutate(timerId) { it.restSoundId = soundId }

    fun previewSound(soundId: String) {
        previewPlayer.playOnce(soundById(soundId).previewNotes)
    }

    fun enterDigit(timerId: String, phase: PomodoroPhase, field: DurationField, digit: Int) {
        mutate(timerId) { timer ->
            if (timer.isPomodoro && timer.status == TimerStatus.PAUSED) {
                timer.editPausedRemaining(phase, field) { (it * 10 + digit) % 100 }
                return@mutate
            }
            if (timer.status != TimerStatus.IDLE) return@mutate
            // No normalize() here: the box is mid-edit, and carrying an
            // in-between value would wreck the digits still to come -- 48
            // shifts through 80 on its way to 08, and carrying the 80 bumped
            // the hour. Overflow is carried when the timer starts instead.
            val current = timer.fieldValue(phase, field)
            timer.setFieldValue(phase, field, (current * 10 + digit) % 100)
        }
        syncWorkRemainingFromDigits(timerId)
    }

    fun backspaceDigit(timerId: String, phase: PomodoroPhase, field: DurationField) {
        mutate(timerId) { timer ->
            if (timer.isPomodoro && timer.status == TimerStatus.PAUSED) {
                timer.editPausedRemaining(phase, field) { it / 10 }
                return@mutate
            }
            if (timer.status != TimerStatus.IDLE) return@mutate
            timer.setFieldValue(phase, field, timer.fieldValue(phase, field) / 10)
        }
        syncWorkRemainingFromDigits(timerId)
    }

    /** For the work timer the duration fields *are* the current cycle's
     * remaining time, so editing them is how "I forgot to start/stop it" gets
     * corrected. Later cycles are untouched -- they're always a full 7.5
     * hours, held separately in the ledger. */
    private fun syncWorkRemainingFromDigits(timerId: String) {
        if (timerId != WORK_TIMER_ID) return
        val timer = _timers.value.find { it.isWorkTimer } ?: return
        // Only meaningful while stopped; mid-countdown the fields are a stale
        // snapshot and copying them into the ledger would lose real time.
        if (timer.status != TimerStatus.IDLE) return
        setWorkState(_workState.value.withHeadRemainingEdited(timer.durationMs(), LocalDate.now()))
    }

    fun start(timerId: String) {
        if (timerId == WORK_TIMER_ID) return startWork()
        val found = _timers.value.find { it.id == timerId } ?: return
        if (found.isStopwatch) return startStopwatch(found)
        if (found.isBreadWaitingForFridge) return
        if (found.isBreadDone) mutate(timerId) { it.restartBread() }
        // Typing leaves overflow (e.g. 90 in the minutes box) for here, so
        // carry it before the duration is read.
        mutate(timerId) { it.normalize() }
        val timer = _timers.value.find { it.id == timerId } ?: return
        val durationMs = timer.pausedRemainingMs ?: timer.durationMs()
        if (durationMs <= 0) return
        val context = getApplication<Application>()
        // Starting straight out of a ringing alarm silences it, so moving on
        // to the next phase is one press rather than Stop and then Start.
        if (timer.status == TimerStatus.RINGING) AlarmService.stop(context, timerId)
        if (timer.isBread) BreadReminderScheduler.cancel(context, timerId)
        // Resuming a pause isn't a new run; picking up from a finished alarm is
        // -- that used to be counted on the way back through IDLE.
        val isFreshStart = timer.status != TimerStatus.PAUSED
        val endAt = System.currentTimeMillis() + durationMs

        mutate(timerId) {
            it.endAtEpochMs = endAt
            it.pausedRemainingMs = null
            it.lastFinishedAtEpochMs = null
            it.finishedAtEpochMs = null
            it.status = TimerStatus.RUNNING
            // A brand-new pomodoro's first Start is what fixes the lengths
            // it was set up with; edits after that are one-offs.
            it.saveDurationsIfUnset()
        }
        if (isFreshStart) RunCounts.recordRun(timerId)
        AlarmScheduler.schedule(context, timerId, endAt)
        CountdownNotifier.show(context, timerId, timer.name, endAt)
    }

    fun pause(timerId: String) {
        if (timerId == WORK_TIMER_ID) return pauseWork()
        val timer = _timers.value.find { it.id == timerId } ?: return
        if (timer.isStopwatch) return pauseStopwatch(timer)
        val endAt = timer.endAtEpochMs ?: return
        val context = getApplication<Application>()
        AlarmScheduler.cancel(context, timerId)
        CountdownNotifier.cancel(context, timerId)
        mutate(timerId) {
            it.pausedRemainingMs = (endAt - System.currentTimeMillis()).coerceAtLeast(0L)
            it.endAtEpochMs = null
            it.status = TimerStatus.PAUSED
        }
    }

    fun reset(timerId: String) {
        // The work card has no reset: its time is corrected by typing over it.
        if (timerId == WORK_TIMER_ID) return
        val timer = _timers.value.find { it.id == timerId } ?: return
        val context = getApplication<Application>()
        if (timer.status == TimerStatus.RUNNING) {
            AlarmScheduler.cancel(context, timerId)
            CountdownNotifier.cancel(context, timerId)
        }
        if (timer.status == TimerStatus.RINGING) AlarmService.stop(context, timerId)
        if (timer.isBread) BreadReminderScheduler.cancel(context, timerId)
        mutate(timerId) {
            it.status = TimerStatus.IDLE
            it.endAtEpochMs = null
            it.pausedRemainingMs = null
            it.finishedAtEpochMs = null
            // Resetting a pomodoro starts the whole cycle over, not just the
            // phase it happened to be sitting in.
            if (it.isPomodoro) {
                it.phase = PomodoroPhase.WORK
                it.otherPhaseRemainingMs = null
                it.restoreSavedDurations()
            }
            it.stopwatchStartAtEpochMs = null
            it.stopwatchElapsedMs = 0L
            // Like a pomodoro, a bread timer starts the whole bake over.
            if (it.isBread) it.restartBread()
        }
    }

    /** Once the evening proof has rung: silences the alarm and stops the
     * 5-minute reminders until the bread is out of the fridge. */
    fun putBreadInFridge(timerId: String) {
        val context = getApplication<Application>()
        AlarmService.stop(context, timerId)
        BreadReminderScheduler.cancel(context, timerId)
        mutate(timerId) { it.putBreadInFridge() }
    }

    fun takeBreadOutOfFridge(timerId: String) {
        mutate(timerId) { it.setUpBreadProof() }
        start(timerId)
    }

    fun proofBreadLonger(timerId: String) {
        mutate(timerId) { it.setUpLongerBreadProof() }
        start(timerId)
    }

    fun shapeBread(timerId: String) {
        mutate(timerId) { it.setUpBreadShaping() }
        start(timerId)
    }

    /** Silences the alarm and leaves the timer idle. A pomodoro's handover to
     * its other phase already happened when it rang, so this is only ever
     * "quiet, please" -- pressing Start instead skips it entirely. */
    fun stopAlarm(timerId: String) {
        AlarmService.stop(getApplication<Application>(), timerId)
        mutate(timerId) {
            if (it.status == TimerStatus.RINGING) {
                it.status = TimerStatus.IDLE
                it.finishedAtEpochMs = null
            }
            if (it.isBreadDone) it.restartBread()
        }
    }

    /**
     * Makes [phase] the indicated (running/about-to-run) side of a pomodoro
     * timer. If the other side was actively counting down, it's stopped --
     * its remaining time is kept, not discarded -- and [phase] does NOT
     * start automatically; the user still has to press Play.
     */
    fun selectPhase(timerId: String, phase: PomodoroPhase) {
        val timer = _timers.value.find { it.id == timerId } ?: return
        if (!timer.isPomodoro || timer.phase == phase) return

        when (timer.status) {
            TimerStatus.RUNNING -> {
                val endAt = timer.endAtEpochMs ?: return
                val leavingRemaining = (endAt - System.currentTimeMillis()).coerceAtLeast(0L)
                val enteringRemaining = timer.otherPhaseRemainingMs ?: timer.durationMs(phase)
                val context = getApplication<Application>()
                AlarmScheduler.cancel(context, timerId)
                CountdownNotifier.cancel(context, timerId)
                mutate(timerId) {
                    it.otherPhaseRemainingMs = leavingRemaining
                    it.phase = phase
                    it.pausedRemainingMs = enteringRemaining
                    it.endAtEpochMs = null
                    it.status = TimerStatus.PAUSED
                }
            }
            TimerStatus.PAUSED -> {
                val leavingRemaining = timer.pausedRemainingMs ?: timer.durationMs(timer.phase)
                val enteringRemaining = timer.otherPhaseRemainingMs ?: timer.durationMs(phase)
                mutate(timerId) {
                    it.otherPhaseRemainingMs = leavingRemaining
                    it.phase = phase
                    it.pausedRemainingMs = enteringRemaining
                }
            }
            TimerStatus.IDLE -> mutate(timerId) { it.phase = phase }
            TimerStatus.RINGING -> {}
        }
    }

    // -- Stopwatch ----------------------------------------------------------

    /** Counts up from wherever it was paused (zero after a reset). There's no
     * alarm to schedule; the notification's chronometer does the ticking. */
    private fun startStopwatch(timer: TimerData) {
        if (timer.status == TimerStatus.RUNNING) return
        val startAt = System.currentTimeMillis() - timer.stopwatchElapsedMs
        if (timer.status == TimerStatus.IDLE) RunCounts.recordRun(timer.id)
        mutate(timer.id) {
            it.stopwatchStartAtEpochMs = startAt
            it.status = TimerStatus.RUNNING
        }
        CountdownNotifier.showStopwatch(getApplication<Application>(), timer.id, timer.name, startAt)
    }

    private fun pauseStopwatch(timer: TimerData) {
        if (timer.status != TimerStatus.RUNNING) return
        val elapsed = timer.stopwatchElapsedAt(System.currentTimeMillis())
        CountdownNotifier.cancel(getApplication<Application>(), timer.id)
        mutate(timer.id) {
            it.stopwatchElapsedMs = elapsed
            it.stopwatchStartAtEpochMs = null
            it.status = TimerStatus.PAUSED
        }
    }

    // -- Work timer ---------------------------------------------------------

    fun setHolidayMode(isOnHoliday: Boolean) {
        setWorkState(_workState.value.copy(isOnHoliday = isOnHoliday))
        if (isOnHoliday) WorkNotifier.cancelAll(getApplication())
    }

    private fun setWorkState(state: WorkState) {
        _workState.value = state
        repository.saveWorkState(state)
    }

    /**
     * Starting the work timer is also what claims today as a work day, which
     * is the whole mechanism behind "a day you never start it is a day off":
     * an untouched day simply never adds its 7.5 hours to the ledger.
     */
    private fun startWork() {
        val timer = _timers.value.find { it.isWorkTimer } ?: return
        // While stopped, the duration fields are the live remaining time --
        // including any adjustment just typed into them.
        val remaining = timer.durationMs().takeIf { it > 0L } ?: WorkSchedule.CYCLE_MS
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val state = _workState.value
            .withHeadRemainingEdited(remaining, today)
            .claimedForStart(today)
            .runStarted(today, now)
        setWorkState(state)

        val endAt = now + state.headRemainingMs
        mutate(timer.id) {
            it.endAtEpochMs = endAt
            it.pausedRemainingMs = null
            it.status = TimerStatus.RUNNING
            it.setRemainingMs(state.headRemainingMs)
        }

        val context = getApplication<Application>()
        AlarmScheduler.schedule(context, timer.id, endAt)
        CountdownNotifier.show(context, timer.id, timer.name, endAt)
    }

    /**
     * Stopping banks what's left of the cycle rather than discarding it, and
     * drops back to IDLE rather than PAUSED so the duration fields become
     * editable again -- for this timer, "resume" and "adjust then start" are
     * the same gesture.
     */
    private fun pauseWork() {
        val timer = _timers.value.find { it.isWorkTimer } ?: return
        val endAt = timer.endAtEpochMs ?: return
        val context = getApplication<Application>()
        AlarmScheduler.cancel(context, timer.id)
        CountdownNotifier.cancel(context, timer.id)

        val now = System.currentTimeMillis()
        val remaining = (endAt - now).coerceAtLeast(0L)
        setWorkState(
            _workState.value
                .copy(headRemainingMs = remaining)
                .runStopped(LocalDate.now(), now),
        )
        mutate(timer.id) {
            it.status = TimerStatus.IDLE
            it.endAtEpochMs = null
            it.pausedRemainingMs = null
            it.setRemainingMs(remaining)
        }
    }

    /**
     * Brings the ledger up to date on open and at each midnight: retires days
     * that went by unworked, and books any cycle boundaries that passed while
     * nothing was around to notice (AlarmReceiver normally gets there first,
     * but it can be missed if alarms were blocked or the app was reinstalled).
     */
    private fun catchUpWork() {
        val timer = _timers.value.find { it.isWorkTimer } ?: return
        val today = LocalDate.now()
        val endAt = timer.endAtEpochMs

        if (timer.status != TimerStatus.RUNNING || endAt == null) {
            setWorkState(_workState.value.reconciled(today))
            return
        }

        val now = System.currentTimeMillis()
        if (endAt > now) return

        var state = _workState.value
        var boundary = endAt
        var finishedAt = endAt
        var completed = 0
        do {
            finishedAt = boundary
            state = state.cycleCompleted(localDateOf(boundary))
            boundary += state.headRemainingMs
            completed++
        } while (boundary <= now && completed < MAX_CATCH_UP_CYCLES)

        setWorkState(state)
        val newEndAt = boundary
        mutate(timer.id) {
            it.endAtEpochMs = newEndAt
            it.lastFinishedAtEpochMs = finishedAt
            it.setRemainingMs(state.headRemainingMs)
        }
        val context = getApplication<Application>()
        AlarmScheduler.schedule(context, timer.id, newEndAt)
        CountdownNotifier.show(context, timer.id, timer.name, newEndAt)
    }

    private companion object {
        const val MAX_CATCH_UP_CYCLES = 32
    }
}

/**
 * Typing over a paused pomodoro changes what's left of this run, not the
 * lengths it was set up with -- so it's gone again once the phase rings or
 * the timer is reset. The indicated side's remainder is [TimerData.pausedRemainingMs];
 * the other side's is [TimerData.otherPhaseRemainingMs], which starts from
 * its full length if it hasn't been touched yet.
 */
private fun TimerData.editPausedRemaining(phase: PomodoroPhase, field: DurationField, edit: (Int) -> Int) {
    val isIndicated = phase == this.phase
    val remainingMs = (if (isIndicated) pausedRemainingMs else otherPhaseRemainingMs) ?: durationMs(phase)
    val totalSeconds = remainingMs.coerceAtLeast(0L) / 1000L
    var m = (totalSeconds / 60L).toInt()
    var s = (totalSeconds % 60L).toInt()
    // A box can't hold an in-between value here the way an idle timer's
    // fields can, since this is stored as one remainder -- so a keystroke
    // that would push a box past 59 keeps just the digit typed: 48, then 0,
    // reads 00 (not an extra minute of 20), and then 8 makes it 08.
    fun shifted(value: Int): Int = edit(value).let { if (it > 59) it % 10 else it }
    when (field) {
        DurationField.MINUTES -> m = shifted(m).coerceAtMost(MAX_POMODORO_MINUTES)
        DurationField.SECONDS -> s = shifted(s)
        DurationField.HOURS -> return
    }
    val newMs = (m * 60L + s) * 1000L
    if (isIndicated) pausedRemainingMs = newMs else otherPhaseRemainingMs = newMs
}

/** For a plain timer [phase] is always WORK, so this reads/writes the same
 * hours/minutes/seconds fields as before pomodoro existed. */
private fun TimerData.fieldValue(phase: PomodoroPhase, field: DurationField): Int = when (phase) {
    PomodoroPhase.WORK -> when (field) {
        DurationField.HOURS -> hours
        DurationField.MINUTES -> minutes
        DurationField.SECONDS -> seconds
    }
    PomodoroPhase.REST -> when (field) {
        DurationField.HOURS -> restHours
        DurationField.MINUTES -> restMinutes
        DurationField.SECONDS -> restSeconds
    }
}

private fun TimerData.setFieldValue(phase: PomodoroPhase, field: DurationField, value: Int) {
    when (phase) {
        PomodoroPhase.WORK -> when (field) {
            DurationField.HOURS -> hours = value
            DurationField.MINUTES -> minutes = value
            DurationField.SECONDS -> seconds = value
        }
        PomodoroPhase.REST -> when (field) {
            DurationField.HOURS -> restHours = value
            DurationField.MINUTES -> restMinutes = value
            DurationField.SECONDS -> restSeconds = value
        }
    }
}
