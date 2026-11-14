package com.openpiano.session

import com.openpiano.domain.eval.ChordTimeline
import com.openpiano.domain.eval.EvalConfig
import com.openpiano.domain.eval.Judgement
import com.openpiano.domain.eval.PerformanceReport
import com.openpiano.domain.eval.PracticeReport
import com.openpiano.domain.eval.TempoModeEngine
import com.openpiano.domain.eval.Verdict
import com.openpiano.domain.eval.WaitEvent
import com.openpiano.domain.eval.WaitModeEngine
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.Score
import com.openpiano.notation.render.NoteColor
import com.openpiano.transport.PlaybackScheduler
import com.openpiano.transport.TransportClock

enum class SessionMode { PRACTICE, PLAY }

/** What a looping Play take does once a pass has ended. */
enum class AfterPass { REPEAT, FINISH }

data class PlayCounters(val correct: Int = 0, val wrongNote: Int = 0, val early: Int = 0, val late: Int = 0)

/** A note that was not played correctly; [verdict] is never [Verdict.CORRECT]. */
class NoteError(val note: NoteEvent, val verdict: Verdict)

class MeasureErrors(val measureNumber: Int, val errors: List<NoteError>)

sealed interface TakeResult {
    class Practice(val report: PracticeReport) : TakeResult

    /** [errors] lists the score notes that went wrong by measure; extra notes belong to no measure. */
    class Play(val report: PerformanceReport, val errors: List<MeasureErrors>) : TakeResult
}

/** What a [SessionController] reports; every call happens on the thread that drives the controller. */
interface SessionOutput {
    fun onRunningChanged(running: Boolean)

    fun onPositionChanged(startMeasure: Int, loopMeasures: IntRange?)

    /** Where the cursor rests while the clock is not moving it: the start position or the awaited chord. */
    fun onCursor(tick: Int)

    fun colorNotes(noteIds: IntArray, color: NoteColor)

    fun clearColors()

    /** [press] is the judgement of the key press that caused the update, null if only missed notes did. */
    fun onPlayProgress(counters: PlayCounters, press: Judgement?)

    /** A Play pass of a loop ended; the answer is whether the next pass starts or the take finishes with this one. */
    fun onPassCompleted(report: PerformanceReport): AfterPass

    fun onFinished(result: TakeResult)
}

private const val DEFAULT_LOOP_MEASURES = 4

/**
 * One practice session over a score: the start position, the loop and the hands, and the takes played from them.
 * A take runs from the start measure to the end of the loop, or of the piece when there is no loop.
 *
 * Practice waits for each chord and has no clock. Play counts in one measure, then runs the [clock] at the tempo scale
 * with the [scheduler] sounding the metronome and the accompaniment, and judges every key press at the position the
 * player was hearing when pressing: the press time minus [latencyNanos].
 *
 * A [backingTrack] is started with every Play pass, at the position of the take's first tick, and stopped with the take.
 * Practice has no clock to keep it in sync, so it stays silent there.
 *
 * Not thread safe: call everything from one thread. [now] is the time base of the clock and of the press timestamps.
 * Changing hands, accompaniment or loop stops a running take; moving the start position is ignored while one runs.
 */
class SessionController(
    private val score: Score,
    private val clock: TransportClock,
    private val scheduler: PlaybackScheduler,
    private val latencyNanos: () -> Long,
    private val now: () -> Long,
    private val output: SessionOutput,
    private val backingTrack: BackingTrack = NoBackingTrack,
) {
    private sealed interface Take {
        class Practice(val engine: WaitModeEngine) : Take

        class Play(val engine: TempoModeEngine) : Take {
            var counters = PlayCounters()
        }
    }

    private val evalConfig = EvalConfig()
    private val lastMeasure = score.measures.lastIndex
    private var take: Take? = null
    private var hands = HandSelection.BOTH
    private var accompany = false

    /** Written tempo is 1.0; applied when a Play take starts. */
    var tempoScale = 1.0
        set(value) {
            require(value > 0.0) { "tempoScale must be positive" }
            field = value
        }

    var startMeasure = 0
        private set

    var loopMeasures: IntRange? = null
        private set

    val isRunning: Boolean get() = take != null

    private val firstTick: Int get() = score.measures[startMeasure].startTick

    private val endTick: Int
        get() = score.measures[loopMeasures?.last ?: lastMeasure].let { it.startTick + it.lengthTicks }

    fun setHands(value: HandSelection) {
        stop()
        hands = value
    }

    fun setAccompany(value: Boolean) {
        stop()
        accompany = value
    }

    fun setLoop(measures: IntRange?) {
        stop()
        loopMeasures = measures
        if (measures != null) startMeasure = startMeasure.coerceIn(measures)
        positionChanged()
    }

    /** Turns the loop on with [DEFAULT_LOOP_MEASURES] measures from the start position, or off. */
    fun toggleLoop() =
        setLoop(if (loopMeasures == null) startMeasure..minOf(startMeasure + DEFAULT_LOOP_MEASURES - 1, lastMeasure) else null)

    fun backToStart() = moveStart(loopMeasures?.first ?: 0)

    fun nextMeasure() = moveStart(minOf(startMeasure + 1, loopMeasures?.last ?: lastMeasure))

    /** The start position must lie inside the loop, so a tap outside it is ignored. */
    fun tapMeasure(index: Int) {
        if (index in (loopMeasures ?: 0..lastMeasure)) moveStart(index)
    }

    fun start(mode: SessionMode) {
        if (take != null) return
        output.onRunningChanged(true)
        when (mode) {
            SessionMode.PRACTICE -> startPractice()
            SessionMode.PLAY -> startPlayPass()
        }
    }

    /** Ends the take without a result; the colours stay. */
    fun stop() {
        if (take != null) halt()
    }

    fun onNoteOn(pitch: Int, timestampNanos: Long) {
        when (val current = take) {
            is Take.Practice -> onPracticePress(current, pitch)
            is Take.Play -> {
                val judgement = current.engine.onNoteOn(pitch, heardTick(timestampNanos))
                judge(current, judgement)
                output.onPlayProgress(current.counters, judgement)
            }
            null -> Unit
        }
    }

    fun onNoteOff(pitch: Int) {
        val practice = take as? Take.Practice ?: return
        (practice.engine.onNoteOff(pitch) as? WaitEvent.Released)?.let { output.colorNotes(it.noteIds, NoteColor.DEFAULT) }
    }

    /** Call about every frame while a take runs: finalises missed notes and ends the pass past the range end. */
    fun tick(nowNanos: Long) {
        val play = take as? Take.Play ?: return
        val tick = heardTick(nowNanos)
        val misses = play.engine.advanceTo(tick)
        if (misses.isNotEmpty()) {
            misses.forEach { judge(play, it) }
            output.onPlayProgress(play.counters, null)
        }
        if (isPastEnd(tick)) endPlayPass(play)
    }

    /** The cursor of a running Play take: what the player hears, never before the take's first note; null otherwise. */
    fun playCursorTick(nowNanos: Long): Double? =
        if (take is Take.Play) heardTick(nowNanos).coerceAtLeast(firstTick.toDouble()) else null

    private fun moveStart(measure: Int) {
        if (take != null) return
        startMeasure = measure
        positionChanged()
    }

    private fun positionChanged() {
        output.onPositionChanged(startMeasure, loopMeasures)
        output.onCursor(firstTick)
    }

    private fun halt() {
        if (take is Take.Play) {
            clock.pause(now())
            scheduler.reset()
            backingTrack.stop()
        }
        take = null
        output.onRunningChanged(false)
        output.onCursor(firstTick)
    }

    private fun timeline() = ChordTimeline.build(score, hands, firstTick, endTick)

    private fun startPractice() {
        output.clearColors()
        val practice = Take.Practice(WaitModeEngine(timeline()))
        take = practice
        advanceCursor(practice)
    }

    private fun onPracticePress(practice: Take.Practice, pitch: Int) {
        when (val event = practice.engine.onNoteOn(pitch)) {
            is WaitEvent.Matched -> {
                output.colorNotes(event.noteIds, NoteColor.CORRECT)
                if (event.chordCompleted) advanceCursor(practice)
            }
            is WaitEvent.Wrong -> output.colorNotes(event.pendingNoteIds, NoteColor.WRONG)
            else -> Unit
        }
    }

    /** Moves the cursor to the awaited chord; at the end of the range loops or finishes. */
    private fun advanceCursor(practice: Take.Practice) {
        val tick = practice.engine.currentTick
        when {
            tick != null -> output.onCursor(tick)
            // A range without chords would restart forever, so only a range that had chords loops.
            loopMeasures != null && practice.engine.report().totalChords > 0 -> startPractice()
            else -> {
                halt()
                output.onFinished(TakeResult.Practice(practice.engine.report()))
            }
        }
    }

    private fun startPlayPass() {
        output.clearColors()
        val play = Take.Play(TempoModeEngine(timeline(), score.tempoMap, tempoScale, evalConfig))
        take = play
        output.onPlayProgress(play.counters, null)
        val at = now()
        clock.pause(at)
        clock.setTempoScale(tempoScale, at)
        clock.seek((firstTick - score.measures[startMeasure].time.ticksPerMeasure).toDouble(), at)
        scheduler.notesFromTick = firstTick
        scheduler.endTick = endTick
        scheduler.playRightHand = accompany && !hands.includes(Hand.RIGHT)
        scheduler.playLeftHand = accompany && !hands.includes(Hand.LEFT)
        scheduler.reset()
        clock.start(at)
        backingTrack.startAt(firstTick, clock.wallNanosAt(firstTick.toDouble()), tempoScale)
    }

    private fun endPlayPass(play: Take.Play) {
        play.engine.finish().forEach { judge(play, it) }
        val report = play.engine.report()
        if (loopMeasures != null && output.onPassCompleted(report) == AfterPass.REPEAT) {
            startPlayPass()
        } else {
            halt()
            output.onFinished(TakeResult.Play(report, errorsByMeasure(report)))
        }
    }

    private fun judge(play: Take.Play, judgement: Judgement) {
        val color = if (judgement.verdict == Verdict.CORRECT) NoteColor.CORRECT else NoteColor.WRONG
        if (judgement.noteIds.isNotEmpty()) output.colorNotes(judgement.noteIds, color)
        val counters = play.counters
        play.counters = when (judgement.verdict) {
            Verdict.CORRECT -> counters.copy(correct = counters.correct + 1)
            Verdict.WRONG_NOTE -> counters.copy(wrongNote = counters.wrongNote + 1)
            Verdict.EARLY -> counters.copy(early = counters.early + 1)
            Verdict.LATE -> counters.copy(late = counters.late + 1)
        }
    }

    /** The score position the player hears at [atNanos]. */
    private fun heardTick(atNanos: Long): Double = clock.tickAt(atNanos - latencyNanos())

    private fun isPastEnd(tick: Double): Boolean {
        val tempoMap = score.tempoMap
        val pastEndNanos = (tempoMap.tickToNanos(tick) - tempoMap.tickToNanos(endTick.toDouble())) / clock.tempoScale
        return pastEndNanos >= evalConfig.matchWindowNanos
    }

    private fun errorsByMeasure(report: PerformanceReport): List<MeasureErrors> = score.notes
        // A tied chain has one verdict on all its notes; only the struck note stands for it.
        .filter { !it.tieStop }
        .mapNotNull { note -> report.verdictOf(note.id)?.takeIf { it != Verdict.CORRECT }?.let { NoteError(note, it) } }
        .groupBy { score.measureAt(it.note.startTick).index + 1 }
        .map { (measureNumber, errors) -> MeasureErrors(measureNumber, errors) }
}
