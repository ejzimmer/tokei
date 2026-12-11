package com.ejzimmer.tokei.data

/** A plain countdown named "bread" walks through a bake: five stretch & folds
 * and the evening proof, a night in the fridge, then a proof (as many times
 * over as it needs), shaping, pre-heating the oven, baking and finishing. */
const val BREAD_TIMER_NAME = "bread"

/** The looping alarm, which keeps its notification up until it's dealt with. */
const val BREAD_SOUND_ID = "marimba"

const val BREAD_FOLD_COUNT = 5

/** Steps are numbered from 1, and [TimerData.breadStepsFinished] counts the
 * ones done. Saved timers hold that count, so these numbers can't move. */
private const val EVENING_PROOF_STEP = BREAD_FOLD_COUNT + 1
private const val FRIDGE_STEP = EVENING_PROOF_STEP + 1
private const val PROOF_STEP = FRIDGE_STEP + 1
private const val SHAPE_STEP = PROOF_STEP + 1
private const val PRE_HEAT_STEP = SHAPE_STEP + 1
private const val BAKE_STEP = PRE_HEAT_STEP + 1
private const val FINISH_STEP = BAKE_STEP + 1

private const val MINUTE_MS = 60L * 1000L
private const val HOUR_MS = 60L * MINUTE_MS
private const val PROOF_LONGER_MS = HOUR_MS

/** How long after a step finishes the alarm goes off again if the next one
 * hasn't been started, and how often it repeats after that. */
const val BREAD_REMINDER_INTERVAL_MS = 5L * MINUTE_MS

const val BREAD_FRIDGE_MESSAGE = "Put the bread in the fridge"
const val BREAD_IN_FRIDGE_MESSAGE = "In the fridge"
const val BREAD_PROOF_CHOICE_MESSAGE = "Proof longer or shape?"

/** How long a step's timer runs for. The night in the fridge has no timer. */
private fun breadStepDurationMs(step: Int): Long = when (step) {
    in 1..BREAD_FOLD_COUNT -> 30L * MINUTE_MS
    EVENING_PROOF_STEP -> 2L * HOUR_MS
    PROOF_STEP -> 2L * HOUR_MS
    SHAPE_STEP -> HOUR_MS
    PRE_HEAT_STEP -> 30L * MINUTE_MS
    BAKE_STEP -> 30L * MINUTE_MS
    else -> 5L * MINUTE_MS
}

private fun breadStepName(step: Int): String = when (step) {
    in 1..BREAD_FOLD_COUNT -> "Stretch & fold $step"
    EVENING_PROOF_STEP -> "Evening proof"
    FRIDGE_STEP -> BREAD_IN_FRIDGE_MESSAGE
    PROOF_STEP -> "Proof"
    SHAPE_STEP -> "Shape"
    PRE_HEAT_STEP -> "Pre-heat oven"
    BAKE_STEP -> "Bake"
    else -> "Finish"
}

val TimerData.isBread: Boolean
    get() = !isWorkTimer && !isPomodoro && !isStopwatch &&
        name.trim().equals(BREAD_TIMER_NAME, ignoreCase = true)

val TimerData.isBreadWaitingForFridge: Boolean
    get() = isBread && breadStepsFinished == EVENING_PROOF_STEP

/** In the fridge overnight: no countdown and no reminders until it's out. */
val TimerData.isBreadInFridge: Boolean
    get() = isBread && breadStepsFinished == FRIDGE_STEP && status == TimerStatus.IDLE

/** The proof has rung, and it's time to choose between proofing longer and
 * shaping. */
val TimerData.isBreadChoosingProofOrShape: Boolean
    get() = isBread && breadStepsFinished == PROOF_STEP

/** The finish has rung, so silencing it ends the bake. */
val TimerData.isBreadDone: Boolean
    get() = isBread && breadStepsFinished >= FINISH_STEP

/** A step has finished and the next one hasn't been started yet -- which is
 * when the reminder alarm keeps going off. The fridge waits as long as it
 * takes, and once the finish has rung there's nothing left to start. */
val TimerData.isBreadWaitingForNextStep: Boolean
    get() = isBread && breadStepsFinished > 0 &&
        breadStepsFinished != FRIDGE_STEP && !isBreadDone &&
        (status == TimerStatus.IDLE || status == TimerStatus.RINGING)

/** The step shown on the card. It moves on when the next step is started,
 * not when the last one finishes. */
fun TimerData.breadStepLabel(): String {
    val isCounting = status == TimerStatus.RUNNING || status == TimerStatus.PAUSED
    val step = if (isCounting || breadStepsFinished == 0) breadStepsFinished + 1 else breadStepsFinished
    return breadStepName(step)
}

/** Puts the bake back at the first stretch & fold. */
fun TimerData.restartBread() {
    breadStepsFinished = 0
    setRemainingMs(breadStepDurationMs(1))
}

/** Counts the step that just rang and sets the clock for the next one. */
fun TimerData.finishBreadStep() {
    breadStepsFinished = (breadStepsFinished + 1).coerceAtMost(FINISH_STEP)
    val nextStep = breadStepsFinished + 1
    if (isBreadDone || nextStep == FRIDGE_STEP) return
    setRemainingMs(breadStepDurationMs(nextStep))
}

/** The bread is in the fridge, where it stays, with no timer, until it's
 * taken out. */
fun TimerData.putBreadInFridge() {
    status = TimerStatus.IDLE
    finishedAtEpochMs = null
    breadStepsFinished = FRIDGE_STEP
}

/** Sets the clock for the proof that starts when the bread comes out. */
fun TimerData.setUpBreadProof() {
    setRemainingMs(breadStepDurationMs(PROOF_STEP))
}

/** Goes back to proofing, for a shorter stretch than the first proof. */
fun TimerData.setUpLongerBreadProof() {
    breadStepsFinished = FRIDGE_STEP
    setRemainingMs(PROOF_LONGER_MS)
}

/** Moves on from the proof to shaping. */
fun TimerData.setUpBreadShaping() {
    breadStepsFinished = PROOF_STEP
    setRemainingMs(breadStepDurationMs(SHAPE_STEP))
}
