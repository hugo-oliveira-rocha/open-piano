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
import com.openpiano.domain.model.LoopRange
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

    fun onPositionChanged(startMeasure: Int, loop: LoopRange?)

    /** Where the cursor rests while the clock is not moving it: the start position or the awaited chord. */
    fun onCursor(tick: Int)

    fun colorNotes(noteIds: IntArray, color: NoteColor)

    fun clearColors()

    /** A key of [pitch] that is not in the score was pressed; show it at score position [tick] while it is held. */
    fun markWrongPress(pitch: Int, tick: Double)

    /** The key of [pitch] was released; remove its wrong-press notehead, if any. */
    fun releaseWrongPress(pitch: Int)

    /** The keys to light on the on-screen piano; called only when the set changes. */
    fun onExpectedKeys(pitches: Set<Int>)

    /** [press] is the judgement of the key press that caused the update, null if only missed notes did. */
    fun onPlayProgress(counters: PlayCounters, press: Judgement?)

    /** A Play pass of a loop ended; the answer is whether the next pass starts or the take finishes with this one. */
    fun onPassCompleted(report: PerformanceReport): AfterPass

    fun onFinished(result: TakeResult)
}

private const val DEFAULT_LOOP_MEASURES = 4
private const val MISS_FLASH_NANOS = 400_000_000L

/**
 * One practice session over a score: the start position, the loop and the hands, and the takes played from them.
 * The loop is either whole measures or a segment of notes. A take runs from the start measure to the end of the loop,
 * or of the piece when there is no loop; with a segment it runs from the segment's first note to its end.
 *
 * Practice waits for each chord and has no clock. Play counts in one measure, then runs the [clock] at the tempo scale
 * with the [scheduler] sounding the metronome and the accompaniment, or the whole score when playing along, and judges
 * every key press at the position the player was hearing when pressing: the press time minus [latencyNanos].
 *
 * With listen on, a Play take is instead only listened to: the app also sounds the selected hands, key presses are not
 * judged, and there is no result.
 *
 * A note is green or red only while the key that played it is held, in Play even after its pass or take has ended. In
 * Practice the notes of a completed chord stay green until the loop starts over, and all colours clear when the take
 * ends; a latched release leaves its note green and its key satisfied, as if still held. A missed note has no key, so it
 * flashes red briefly instead.
 *
 * The expected keys are those of the awaited chord still to be pressed in Practice, those of the note that is due in
 * Play, and those of the notes the app is heard sounding while listening; none without a take.
 *
 * A [backingTrack] is started with every Play or Listen pass, at the position of the take's first tick, and stopped
 * with the take. Practice has no clock to keep it in sync, so it stays silent there.
 *
 * Not thread safe: call everything from one thread. [now] is the time base of the clock and of the press timestamps.
 * Changing hands, accompaniment, play-along, listen or loop stops a running take; moving the start position is ignored
 * while one runs, and while a segment is set because that starts at its first note.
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
        class Practice(val engine: WaitModeEngine) : Take {
            /** The notes of the chords completed in this pass, which stay green. */
            val completedNotes = mutableSetOf<Int>()
        }

        class Play(val engine: TempoModeEngine) : Take {
            var counters = PlayCounters()
        }

        /** A Play take that is only listened to, so it has no engine; [keys] are those of the notes the app sounds. */
        class Listen(val keys: List<SoundingKey>) : Take
    }

    /** The key of [pitch] sounds from [startTick] until [endTick]. */
    private class SoundingKey(val pitch: Int, val startTick: Int, val endTick: Int)

    /** A missed note, red until [untilNanos]. */
    private class Flash(val noteIds: IntArray, val untilNanos: Long)

    private val evalConfig = EvalConfig()
    private val lastMeasure = score.measures.lastIndex
    private var take: Take? = null
    private var hands = HandSelection.BOTH
    private var accompany = false
    private var playAlong = false
    private var listen = false

    /** The notes coloured by each held pitch. */
    private val heldNotes = mutableMapOf<Int, IntArray>()

    /** In the order they expire. */
    private val flashes = ArrayDeque<Flash>()

    /** The expected keys last reported. */
    private var expectedKeys = emptySet<Int>()

    /** Written tempo is 1.0; applied when a Play take starts. */
    var tempoScale = 1.0
        set(value) {
            require(value > 0.0) { "tempoScale must be positive" }
            field = value
        }

    var startMeasure = 0
        private set

    var loop: LoopRange? = null
        private set

    /** Exclusive end of a segment loop, found once in [setLoop] as [endTick] is read on every frame. */
    private var segmentEndTick = 0

    val isRunning: Boolean get() = take != null

    private val firstTick: Int
        get() = (loop as? LoopRange.Notes)?.firstTick ?: score.measures[startMeasure].startTick

    private val endTick: Int
        get() = when (val current = loop) {
            is LoopRange.Notes -> segmentEndTick
            is LoopRange.Measures -> measureEndTick(current.measures.last)
            null -> measureEndTick(lastMeasure)
        }

    fun setHands(value: HandSelection) {
        stop()
        hands = value
    }

    fun setAccompany(value: Boolean) {
        stop()
        accompany = value
    }

    fun setPlayAlong(value: Boolean) {
        stop()
        playAlong = value
    }

    fun setListen(value: Boolean) {
        stop()
        listen = value
    }

    fun setLoop(value: LoopRange?) {
        stop()
        loop = value
        when (value) {
            is LoopRange.Measures -> startMeasure = startMeasure.coerceIn(value.measures)
            // The measure of the first note gives the count-in its length, and is where the start stays without the loop.
            is LoopRange.Notes -> {
                startMeasure = score.measureAt(value.firstTick).index
                segmentEndTick = segmentEnd(value.lastTick)
            }
            null -> Unit
        }
        positionChanged()
    }

    /** Turns the loop on with [DEFAULT_LOOP_MEASURES] measures from the start position, or off. */
    fun toggleLoop() = setLoop(
        if (loop == null) {
            LoopRange.Measures(startMeasure..minOf(startMeasure + DEFAULT_LOOP_MEASURES - 1, lastMeasure))
        } else {
            null
        },
    )

    fun backToStart() = moveStart(loopedMeasures()?.first ?: 0)

    fun nextMeasure() = moveStart(minOf(startMeasure + 1, loopedMeasures()?.last ?: lastMeasure))

    /** The start position must lie inside the loop, so a tap outside it is ignored. */
    fun tapMeasure(index: Int) {
        if (index in (loopedMeasures() ?: 0..lastMeasure)) moveStart(index)
    }

    fun start(mode: SessionMode) {
        if (take != null) return
        output.onRunningChanged(true)
        forgetColors()
        when (mode) {
            SessionMode.PRACTICE -> startPractice()
            SessionMode.PLAY -> if (listen) startListenPass() else startPlayPass()
        }
    }

    /**
     * Ends the take without a result. A Practice take clears all colours; after a Play take the notes of keys still held
     * stay coloured until released.
     */
    fun stop() {
        if (take != null) halt()
    }

    /** Judges a key press; the answer is the colour of the pressed key, [NoteColor.DEFAULT] if it is not judged. */
    fun onNoteOn(pitch: Int, timestampNanos: Long): NoteColor =
        when (val current = take) {
            is Take.Practice -> onPracticePress(current, pitch).also { showPendingKeys() }
            is Take.Play -> {
                val heard = heardTick(timestampNanos)
                val judgement = current.engine.onNoteOn(pitch, heard)
                count(current, judgement.verdict)
                when (judgement.verdict) {
                    // Only the wrong key is shown, not the note that was due.
                    Verdict.WRONG_NOTE -> output.markWrongPress(pitch, heard.coerceAtLeast(firstTick.toDouble()))
                    Verdict.CORRECT -> colorHeld(pitch, judgement.noteIds, NoteColor.CORRECT)
                    Verdict.EARLY, Verdict.LATE -> colorHeld(pitch, judgement.noteIds, NoteColor.WRONG)
                }
                output.onPlayProgress(current.counters, judgement)
                showExpected(current.engine.duePitches(heard))
                if (judgement.verdict == Verdict.CORRECT) NoteColor.CORRECT else NoteColor.WRONG
            }
            is Take.Listen, null -> NoteColor.DEFAULT
        }

    /**
     * A key was released. With [latch], a Practice take treats a key that counts towards the awaited chord as still
     * held, so that a chord may be pressed one key after the other.
     */
    fun onNoteOff(pitch: Int, latch: Boolean = false) {
        output.releaseWrongPress(pitch)
        val practice = take as? Take.Practice
        heldNotes.remove(pitch)?.let { noteIds ->
            if (latch && practice?.engine?.isSatisfied(pitch) == true) practice.completedNotes += noteIds.asList()
            val staysGreen = practice != null && noteIds.all { it in practice.completedNotes }
            if (!staysGreen) output.colorNotes(noteIds, NoteColor.DEFAULT)
        }
        if (!latch) practice?.engine?.onNoteOff(pitch)
        showPendingKeys()
    }

    /** Forgets every held key, for when the keyboard is gone and no note-off will arrive. */
    fun releaseAllKeys() = forgetColors()

    /** Call about every frame of a take: handles missed notes and their flashes, and ends a pass past its end. */
    fun tick(nowNanos: Long) {
        when (val current = take) {
            is Take.Play -> tickPlay(current, nowNanos)
            is Take.Listen -> tickListen(current, nowNanos)
            is Take.Practice, null -> Unit
        }
    }

    /**
     * The cursor of a running Play or Listen take: what the player hears, never before the take's first note; null
     * otherwise.
     */
    fun playCursorTick(nowNanos: Long): Double? =
        if (take is Take.Play || take is Take.Listen) heardTick(nowNanos).coerceAtLeast(firstTick.toDouble()) else null

    private fun tickPlay(play: Take.Play, nowNanos: Long) {
        while (flashes.isNotEmpty() && flashes.first().untilNanos <= nowNanos) {
            output.colorNotes(flashes.removeFirst().noteIds, NoteColor.DEFAULT)
        }
        val tick = heardTick(nowNanos)
        val misses = play.engine.advanceTo(tick)
        if (misses.isNotEmpty()) {
            misses.forEach { miss(play, it, nowNanos) }
            output.onPlayProgress(play.counters, null)
        }
        // Ending the pass may end the take, after which no key may be lit again.
        if (isPastEnd(tick)) endPlayPass(play, nowNanos) else showExpected(play.engine.duePitches(tick))
    }

    private fun tickListen(listen: Take.Listen, nowNanos: Long) {
        val tick = heardTick(nowNanos)
        if (isPastEnd(tick)) {
            endListenPass()
        } else {
            val sounding = listen.keys.filter { tick >= it.startTick && tick < minOf(it.endTick, endTick) }
            showExpected(sounding.map { it.pitch }.toSet())
        }
    }

    private fun showExpected(pitches: Set<Int>) {
        if (pitches == expectedKeys) return
        expectedKeys = pitches
        output.onExpectedKeys(pitches)
    }

    private fun showPendingKeys() {
        val practice = take as? Take.Practice ?: return
        showExpected(practice.engine.pendingPitches)
    }

    private fun loopedMeasures(): IntRange? = (loop as? LoopRange.Measures)?.measures

    private fun measureEndTick(index: Int): Int = score.measures[index].let { it.startTick + it.lengthTicks }

    /** Where the chord at [lastTick] gives way: the next onset of either hand, or its measure's end if that is sooner. */
    private fun segmentEnd(lastTick: Int): Int {
        val measureEnd = measureEndTick(score.measureAt(lastTick).index)
        val nextOnset = score.notes.firstOrNull { !it.tieStop && it.startTick > lastTick }?.startTick
        return minOf(nextOnset ?: measureEnd, measureEnd)
    }

    private fun moveStart(measure: Int) {
        if (take != null || loop is LoopRange.Notes) return
        startMeasure = measure
        positionChanged()
    }

    private fun positionChanged() {
        output.onPositionChanged(startMeasure, loop)
        output.onCursor(firstTick)
    }

    private fun halt() {
        when (take) {
            is Take.Practice -> forgetColors()
            is Take.Play, is Take.Listen -> {
                clock.pause(now())
                scheduler.reset()
                backingTrack.stop()
            }
            null -> Unit
        }
        take = null
        showExpected(emptySet())
        // Flashes end in tick(), which only works on a running take.
        flashes.forEach { output.colorNotes(it.noteIds, NoteColor.DEFAULT) }
        flashes.clear()
        output.onRunningChanged(false)
        output.onCursor(firstTick)
    }

    private fun timeline() = ChordTimeline.build(score, hands, firstTick, endTick)

    private fun forgetColors() {
        heldNotes.clear()
        flashes.clear()
        output.clearColors()
    }

    private fun colorHeld(pitch: Int, noteIds: IntArray, color: NoteColor) {
        heldNotes[pitch] = noteIds
        output.colorNotes(noteIds, color)
    }

    private fun startPractice() {
        val practice = Take.Practice(WaitModeEngine(timeline()))
        take = practice
        advanceCursor(practice)
        showPendingKeys()
    }

    private fun onPracticePress(practice: Take.Practice, pitch: Int): NoteColor {
        // Read first: the press that completes the chord moves the engine on to the next one.
        val chord = practice.engine.currentChord
        return when (val event = practice.engine.onNoteOn(pitch)) {
            is WaitEvent.Matched -> {
                colorHeld(pitch, event.noteIds, NoteColor.CORRECT)
                if (event.chordCompleted) {
                    checkNotNull(chord).notes.forEach { practice.completedNotes += it.noteIds.asList() }
                    advanceCursor(practice)
                }
                NoteColor.CORRECT
            }
            is WaitEvent.Wrong -> {
                output.markWrongPress(event.pitch, checkNotNull(practice.engine.currentTick).toDouble())
                NoteColor.WRONG
            }
            else -> NoteColor.DEFAULT
        }
    }

    /** Moves the cursor to the awaited chord; at the end of the range loops or finishes. */
    private fun advanceCursor(practice: Take.Practice) {
        val tick = practice.engine.currentTick
        when {
            tick != null -> output.onCursor(tick)
            // A range without chords would restart forever, so only a range that had chords loops.
            loop != null && practice.engine.report().totalChords > 0 -> {
                revertReleasedNotes(practice)
                startPractice()
            }
            else -> {
                halt()
                output.onFinished(TakeResult.Practice(practice.engine.report()))
            }
        }
    }

    /** Ends the green of the pass's completed notes, except for those whose key is still held. */
    private fun revertReleasedNotes(practice: Take.Practice) {
        val released = practice.completedNotes - heldNotes.values.flatMap { it.asList() }.toSet()
        if (released.isNotEmpty()) output.colorNotes(released.toIntArray(), NoteColor.DEFAULT)
    }

    private fun startPlayPass() {
        val play = Take.Play(TempoModeEngine(timeline(), score.tempoMap, tempoScale, evalConfig))
        take = play
        output.onPlayProgress(play.counters, null)
        startPlayback()
    }

    private fun startListenPass() {
        take = Take.Listen(soundingKeys())
        startPlayback()
    }

    /** The keys of what the scheduler plays in this take: a tied chain sounds as one note from its first. */
    private fun soundingKeys(): List<SoundingKey> {
        val noteEnds = score.notes.associate { it.id to it.startTick + it.durationTicks }
        return Hand.entries.filter(::appPlays).flatMap { hand ->
            val selection = if (hand == Hand.RIGHT) HandSelection.RIGHT else HandSelection.LEFT
            ChordTimeline.build(score, selection, firstTick, endTick).chords.flatMap { chord ->
                chord.notes.map { note ->
                    SoundingKey(note.pitch, chord.tick, note.noteIds.maxOf { noteEnds.getValue(it) })
                }
            }
        }
    }

    /** Counts in one measure before the take's first tick and runs the clock, the app's notes and the backing track. */
    private fun startPlayback() {
        val at = now()
        clock.pause(at)
        clock.setTempoScale(tempoScale, at)
        clock.seek((firstTick - score.measures[startMeasure].time.ticksPerMeasure).toDouble(), at)
        scheduler.notesFromTick = firstTick
        scheduler.endTick = endTick
        scheduler.playRightHand = appPlays(Hand.RIGHT)
        scheduler.playLeftHand = appPlays(Hand.LEFT)
        scheduler.reset()
        clock.start(at)
        backingTrack.startAt(firstTick, clock.wallNanosAt(firstTick.toDouble()), tempoScale)
    }

    /** A selected hand is the player's, so the app sounds it only to be listened to; the other one only accompanies. */
    private fun appPlays(hand: Hand) = playAlong || (if (hands.includes(hand)) listen else accompany)

    private fun endListenPass() {
        if (loop != null) startListenPass() else halt()
    }

    private fun endPlayPass(play: Take.Play, nowNanos: Long) {
        play.engine.finish().forEach { miss(play, it, nowNanos) }
        val report = play.engine.report()
        if (loop != null && output.onPassCompleted(report) == AfterPass.REPEAT) {
            startPlayPass()
        } else {
            halt()
            output.onFinished(TakeResult.Play(report, errorsByMeasure(report)))
        }
    }

    private fun miss(play: Take.Play, judgement: Judgement, nowNanos: Long) {
        output.colorNotes(judgement.noteIds, NoteColor.WRONG)
        flashes.addLast(Flash(judgement.noteIds, nowNanos + MISS_FLASH_NANOS))
        count(play, judgement.verdict)
    }

    private fun count(play: Take.Play, verdict: Verdict) {
        val counters = play.counters
        play.counters = when (verdict) {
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
