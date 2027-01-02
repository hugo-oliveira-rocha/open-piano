package com.openpiano.session

import com.openpiano.domain.eval.Judgement
import com.openpiano.domain.eval.PerformanceReport
import com.openpiano.domain.eval.Verdict
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.LoopRange
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature
import com.openpiano.notation.render.NoteColor
import com.openpiano.transport.PlaybackScheduler
import com.openpiano.transport.PlaybackSink
import com.openpiano.transport.TransportClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

private const val MS = 1_000_000L
private const val START = 10_000_000_000L
private const val MEASURE_TICKS = 1920
private const val MEASURE_NANOS = 2_000_000_000L
private const val LATENCY = 150 * MS
private const val MATCH_WINDOW = 350 * MS

/** Tick to nanosecond conversions are floating point, so offsets are only exact to within a microsecond. */
private const val TOLERANCE = 1_000L

private class Spec(val pitch: Int, val start: Int, val hand: Hand, val tieStart: Boolean = false, val tieStop: Boolean = false)

/**
 * Four 4/4 measures at 120 bpm (2 s each). Note ids in (tick, pitch) order:
 * 0 C3(L)@0, 1 C4(R)@0, 2 E4(R)@960, 3 G2(L)@1920, 4 G4(R)@1920, 5 C5(R)@3840, 6 C4(R)@5760.
 */
private fun testScore() = scoreOf(
    Spec(48, 0, Hand.LEFT), Spec(60, 0, Hand.RIGHT), Spec(64, 960, Hand.RIGHT),
    Spec(43, 1920, Hand.LEFT), Spec(67, 1920, Hand.RIGHT), Spec(72, 3840, Hand.RIGHT), Spec(60, 5760, Hand.RIGHT),
)

private fun scoreOf(vararg specs: Spec): Score {
    val key = KeySignature(0)
    val notes = specs.sortedWith(compareBy({ it.start }, { it.pitch })).mapIndexed { id, spec ->
        NoteEvent(id, spec.pitch, Spelling.fromMidi(spec.pitch, key), spec.start, 480, spec.hand, voice = 1, spec.tieStart, spec.tieStop)
    }
    val measures = List(4) { index ->
        val start = index * MEASURE_TICKS
        Measure(index, start, MEASURE_TICKS, TimeSignature(4, 4), key, notes.filter { it.startTick / MEASURE_TICKS == index })
    }
    return Score("Test", measures, TempoMap(listOf(TempoChange(0, 120.0))))
}

private class RecordingSink : PlaybackSink {
    var allNotesOffCount = 0

    override fun noteOn(pitch: Int, velocity: Int, hand: Hand, atNanos: Long) = Unit

    override fun noteOff(pitch: Int, hand: Hand, atNanos: Long) = Unit

    override fun click(accent: Boolean, atNanos: Long) = Unit

    override fun allNotesOff() {
        allNotesOffCount++
    }
}

private class RecordingOutput : SessionOutput {
    val running = mutableListOf<Boolean>()
    val cursors = mutableListOf<Int>()
    val colors = mutableListOf<Pair<List<Int>, NoteColor>>()
    var clears = 0
    val wrongPresses = mutableListOf<Pair<Int, Double>>()
    val releases = mutableListOf<Int>()
    val progress = mutableListOf<Pair<PlayCounters, Judgement?>>()
    val passes = mutableListOf<PerformanceReport>()
    val results = mutableListOf<TakeResult>()
    val positions = mutableListOf<Pair<Int, LoopRange?>>()
    val expected = mutableListOf<Set<Int>>()
    var afterPass = AfterPass.REPEAT

    override fun onRunningChanged(running: Boolean) {
        this.running += running
    }

    override fun onPositionChanged(startMeasure: Int, loop: LoopRange?) {
        positions += startMeasure to loop
    }

    override fun onCursor(tick: Int) {
        cursors += tick
    }

    override fun colorNotes(noteIds: IntArray, color: NoteColor) {
        colors += noteIds.toList() to color
    }

    override fun clearColors() {
        clears++
    }

    override fun markWrongPress(pitch: Int, tick: Double) {
        wrongPresses += pitch to tick
    }

    override fun releaseWrongPress(pitch: Int) {
        releases += pitch
    }

    override fun onExpectedKeys(pitches: Set<Int>) {
        expected += pitches
    }

    override fun onPlayProgress(counters: PlayCounters, press: Judgement?) {
        progress += counters to press
    }

    override fun onPassCompleted(report: PerformanceReport): AfterPass {
        passes += report
        return afterPass
    }

    override fun onFinished(result: TakeResult) {
        results += result
    }
}

private class RecordingBackingTrack : BackingTrack {
    class Start(val tick: Int, val wallNanos: Long, val tempoScale: Double)

    val starts = mutableListOf<Start>()
    var stops = 0

    override fun startAt(tick: Int, wallNanos: Long, tempoScale: Double) {
        starts += Start(tick, wallNanos, tempoScale)
    }

    override fun stop() {
        stops++
    }
}

private class Fixture(latencyNanos: Long = LATENCY, val score: Score = testScore()) {
    val clock = TransportClock(score.tempoMap)
    val sink = RecordingSink()
    val scheduler = PlaybackScheduler(score, clock, sink)
    val output = RecordingOutput()
    val backing = RecordingBackingTrack()
    var nowNanos = START
    val controller = SessionController(score, clock, scheduler, { latencyNanos }, { nowNanos }, output, backing)

    /** Wall time of the first tick of a take started at [START] (after the one-measure count-in). */
    val takeStartNanos = START + MEASURE_NANOS

    val lastColors get() = output.colors.last()
    val lastPress get() = output.progress.last().second
}

class SessionControllerPracticeTest {
    private val f = Fixture()

    @Test
    fun whenKeyMatchesChord_thenItsNotesAreGreenAndTheCursorStays() {
        f.controller.start(SessionMode.PRACTICE)

        f.controller.onNoteOn(60, 0)

        assertEquals(listOf(1) to NoteColor.CORRECT, f.lastColors)
        assertEquals(listOf(0), f.output.cursors)
    }

    @Test
    fun whenChordIsCompleted_thenCursorMovesToTheNextChord() {
        f.controller.start(SessionMode.PRACTICE)

        f.controller.onNoteOn(60, 0)
        f.controller.onNoteOn(48, 0)

        assertEquals(listOf(0, 960), f.output.cursors)
    }

    @Test
    fun whenWrongKeyIsPressed_thenItIsMarkedAtTheAwaitedChordAndNoNoteIsColoured() {
        f.controller.start(SessionMode.PRACTICE)

        f.controller.onNoteOn(61, 0)

        assertEquals(listOf(61 to 0.0), f.output.wrongPresses)
        assertTrue(f.output.colors.isEmpty())
    }

    @Test
    fun whenWrongKeyIsReleased_thenItsMarkIsRemoved() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(61, 0)

        f.controller.onNoteOff(61)

        assertEquals(listOf(61), f.output.releases)
    }

    @Test
    fun whenKeyIsReleasedWithoutATake_thenItsMarkIsStillRemoved() {
        f.controller.onNoteOff(61)

        assertEquals(listOf(61), f.output.releases)
    }

    @Test
    fun whenSatisfiedKeyIsReleased_thenItsNotesRevertToDefault() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)

        f.controller.onNoteOff(60)

        assertEquals(listOf(1) to NoteColor.DEFAULT, f.lastColors)
    }

    @Test
    fun whenChordIsCompleted_thenItStaysGreenAfterItsKeysAreReleased() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)
        f.controller.onNoteOn(48, 0)

        f.controller.onNoteOff(60)
        f.controller.onNoteOff(48)

        assertEquals(listOf(listOf(1) to NoteColor.CORRECT, listOf(0) to NoteColor.CORRECT), f.output.colors)
    }

    @Test
    fun whenKeyHeldFromACompletedChordIsReleasedDuringTheNext_thenItsNoteStaysGreen() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)
        f.controller.onNoteOn(64, 0)

        f.controller.onNoteOff(60)

        assertEquals(listOf(listOf(1) to NoteColor.CORRECT, listOf(2) to NoteColor.CORRECT), f.output.colors)
    }

    @Test
    fun whenKeyIsReleasedWhileTheNextChordAwaitsItsPitch_thenTheCompletedNoteStaysGreen() {
        val repeated = Fixture(score = scoreOf(Spec(60, 0, Hand.RIGHT), Spec(60, 960, Hand.RIGHT)))
        repeated.controller.start(SessionMode.PRACTICE)
        repeated.controller.onNoteOn(60, 0)

        repeated.controller.onNoteOff(60)

        assertEquals(listOf(listOf(0) to NoteColor.CORRECT), repeated.output.colors)
    }

    @Test
    fun whenTakeEnds_thenColoursAreClearedAndALaterNoteOffColoursNothing() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.tapMeasure(3)
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)
        assertFalse(f.controller.isRunning)

        f.controller.onNoteOff(60)

        assertEquals(2, f.output.clears)
        assertEquals(listOf(listOf(6) to NoteColor.CORRECT), f.output.colors)
    }

    @Test
    fun whenTakeIsStopped_thenColoursAreCleared() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)

        f.controller.stop()
        f.controller.onNoteOff(60)

        assertEquals(2, f.output.clears)
        assertEquals(listOf(listOf(1) to NoteColor.CORRECT), f.output.colors)
    }

    @Test
    fun whenAllKeysAreReleased_thenColoursAreClearedAndALaterNoteOffColoursNothing() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)

        f.controller.releaseAllKeys()
        f.controller.onNoteOff(60)

        assertEquals(2, f.output.clears)
        assertEquals(listOf(listOf(1) to NoteColor.CORRECT), f.output.colors)
    }

    @Test
    fun whenOnlyOneHandIsActive_thenOnlyItsNotesAreExpected() {
        f.controller.setHands(HandSelection.LEFT)
        f.controller.start(SessionMode.PRACTICE)

        f.controller.onNoteOn(48, 0)

        assertEquals(listOf(0, 1920), f.output.cursors)
    }

    @Test
    fun whenRangeEndsWithoutLoop_thenTakeFinishesWithReport() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.tapMeasure(3)
        f.controller.start(SessionMode.PRACTICE)

        f.controller.onNoteOn(60, 0)

        val result = f.output.results.single() as TakeResult.Practice
        assertEquals(1, result.report.completedChords)
        assertEquals(1, result.report.cleanChords)
        assertFalse(f.controller.isRunning)
        assertEquals(listOf(true, false), f.output.running)
    }

    @Test
    fun whenRangeEndsWithLoop_thenItRestartsAndTheHeldChordStaysGreen() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.setLoop(LoopRange.Measures(3..3))
        f.controller.start(SessionMode.PRACTICE)

        f.controller.onNoteOn(60, 0)

        assertTrue(f.output.results.isEmpty())
        assertTrue(f.controller.isRunning)
        assertEquals(1, f.output.clears)
        assertEquals(listOf(6) to NoteColor.CORRECT, f.lastColors)
        assertEquals(5760, f.output.cursors.last())

        f.controller.onNoteOff(60)

        assertEquals(listOf(6) to NoteColor.DEFAULT, f.lastColors)
    }

    @Test
    fun whenALoopRestarts_thenReleasedNotesRevertAndTheHeldChordStaysGreenUntilReleased() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.setLoop(LoopRange.Measures(0..1))
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)
        f.controller.onNoteOff(60)
        f.controller.onNoteOn(64, 0)
        f.controller.onNoteOff(64)

        f.controller.onNoteOn(67, 0)

        assertEquals(listOf(1, 2) to NoteColor.DEFAULT, f.lastColors)
        assertEquals(4, f.output.colors.size)

        f.controller.onNoteOff(67)

        assertEquals(listOf(4) to NoteColor.DEFAULT, f.lastColors)
        assertEquals(1, f.output.clears)
    }

    @Test
    fun whenRangeHasNoChords_thenTakeFinishesImmediatelyEvenWithLoop() {
        f.controller.setHands(HandSelection.LEFT)
        f.controller.setLoop(LoopRange.Measures(3..3))
        f.controller.start(SessionMode.PRACTICE)

        assertEquals(1, f.output.results.size)
        assertFalse(f.controller.isRunning)
    }
}

class SessionControllerPlayTest {
    private val f = Fixture()

    @Test
    fun whenTakeStarts_thenClockSeeksOneMeasureBeforeAndNotesStartAtTheTake() {
        f.controller.tapMeasure(1)

        f.controller.start(SessionMode.PLAY)

        assertTrue(f.clock.isRunning)
        assertEquals(0.0, f.clock.tickAt(START), 1e-6)
        assertEquals(MEASURE_TICKS, f.scheduler.notesFromTick)
        assertEquals(1.0, f.clock.tempoScale, 0.0)
    }

    @Test
    fun whenTempoScaleIsSet_thenTheClockRunsAtIt() {
        f.controller.tempoScale = 0.5

        f.controller.start(SessionMode.PLAY)

        assertEquals(0.5, f.clock.tempoScale, 0.0)
    }

    @Test
    fun whenPressMatchesNoteAtItsHeardTime_thenItIsCorrect() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)

        f.controller.onNoteOn(67, f.takeStartNanos + LATENCY)

        assertEquals(Verdict.CORRECT, f.lastPress?.verdict)
        assertEquals(listOf(4) to NoteColor.CORRECT, f.lastColors)
        assertEquals(PlayCounters(correct = 1), f.output.progress.last().first)
        assertTrue(f.output.wrongPresses.isEmpty())
    }

    @Test
    fun whenLatencyIsNotCompensated_thenTheSamePressIsLate() {
        val uncompensated = Fixture(latencyNanos = 0)
        uncompensated.controller.tapMeasure(1)
        uncompensated.controller.start(SessionMode.PLAY)

        uncompensated.controller.onNoteOn(67, uncompensated.takeStartNanos + LATENCY)

        assertEquals(Verdict.LATE, uncompensated.lastPress?.verdict)
    }

    @Test
    fun whenPressIsBeforeTheNote_thenItIsEarlyWithNegativeOffset() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)

        f.controller.onNoteOn(67, f.takeStartNanos + LATENCY - 200 * MS)

        assertEquals(Verdict.EARLY, f.lastPress?.verdict)
        assertTrue(abs(f.lastPress!!.offsetNanos + 200 * MS) < TOLERANCE)
        assertEquals(listOf(4) to NoteColor.WRONG, f.lastColors)
        assertTrue(f.output.wrongPresses.isEmpty())
    }

    @Test
    fun whenPressIsAfterTheNote_thenItIsLate() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)

        f.controller.onNoteOn(67, f.takeStartNanos + LATENCY + 200 * MS)

        assertEquals(Verdict.LATE, f.lastPress?.verdict)
        assertTrue(abs(f.lastPress!!.offsetNanos - 200 * MS) < TOLERANCE)
        assertEquals(PlayCounters(late = 1), f.output.progress.last().first)
        assertTrue(f.output.wrongPresses.isEmpty())
    }

    @Test
    fun whenWrongPitchIsPressedWhileNoteIsDue_thenItIsAWrongNoteOnThatNote() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)

        f.controller.onNoteOn(61, f.takeStartNanos + LATENCY)

        assertEquals(Verdict.WRONG_NOTE, f.lastPress?.verdict)
        assertTrue(f.output.colors.isEmpty())
        assertEquals(PlayCounters(wrongNote = 1), f.output.progress.last().first)
        assertEquals(61, f.output.wrongPresses.single().first)
        assertEquals(1920.0, f.output.wrongPresses.single().second, 1.0)
    }

    @Test
    fun whenWrongPitchIsReleased_thenItsMarkIsRemoved() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)
        f.controller.onNoteOn(61, f.takeStartNanos + LATENCY)

        f.controller.onNoteOff(61)

        assertEquals(listOf(61), f.output.releases)
    }

    @Test
    fun whenExtraNoteIsPlayedBeforeAnyNoteIsDue_thenItIsCountedAndMarkedAtTheFirstTick() {
        f.controller.start(SessionMode.PLAY)

        f.controller.onNoteOn(61, START)

        assertEquals(PlayCounters(wrongNote = 1), f.output.progress.last().first)
        assertTrue(f.output.colors.isEmpty())
        assertEquals(listOf(61 to 0.0), f.output.wrongPresses)
    }

    @Test
    fun whenNoteIsMissed_thenTickTurnsItLateAndRed() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)

        f.controller.tick(f.takeStartNanos + LATENCY + MATCH_WINDOW - MS)
        assertTrue(f.output.colors.isEmpty())
        f.controller.tick(f.takeStartNanos + LATENCY + MATCH_WINDOW + MS)

        assertEquals(listOf(listOf(3) to NoteColor.WRONG, listOf(4) to NoteColor.WRONG), f.output.colors)
        assertEquals(PlayCounters(late = 2), f.output.progress.last().first)
        assertNull(f.lastPress)
    }

    @Test
    fun whenCorrectKeyIsReleased_thenItsNoteRevertsToDefault() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)
        f.controller.onNoteOn(67, f.takeStartNanos + LATENCY)

        f.controller.onNoteOff(67)

        assertEquals(listOf(listOf(4) to NoteColor.CORRECT, listOf(4) to NoteColor.DEFAULT), f.output.colors)
    }

    @Test
    fun whenEarlyKeyIsReleased_thenItsNoteRevertsToDefault() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)
        f.controller.onNoteOn(67, f.takeStartNanos + LATENCY - 200 * MS)

        f.controller.onNoteOff(67)

        assertEquals(listOf(listOf(4) to NoteColor.WRONG, listOf(4) to NoteColor.DEFAULT), f.output.colors)
    }

    @Test
    fun whenLateKeyIsReleased_thenItsNoteRevertsToDefault() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)
        f.controller.onNoteOn(67, f.takeStartNanos + LATENCY + 200 * MS)

        f.controller.onNoteOff(67)

        assertEquals(listOf(listOf(4) to NoteColor.WRONG, listOf(4) to NoteColor.DEFAULT), f.output.colors)
    }

    @Test
    fun whenNoteIsMissed_thenItFlashesRedBriefly() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)
        val missNanos = f.takeStartNanos + LATENCY + MATCH_WINDOW + MS
        f.controller.tick(missNanos)

        f.controller.tick(missNanos + 399 * MS)
        assertEquals(listOf(listOf(3) to NoteColor.WRONG, listOf(4) to NoteColor.WRONG), f.output.colors)
        f.controller.tick(missNanos + 400 * MS)

        assertEquals(listOf(listOf(3) to NoteColor.DEFAULT, listOf(4) to NoteColor.DEFAULT), f.output.colors.drop(2))
    }

    @Test
    fun whenTakeIsStoppedDuringAMissFlash_thenTheNoteRevertsAtOnce() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)
        f.controller.tick(f.takeStartNanos + LATENCY + MATCH_WINDOW + MS)

        f.controller.stop()

        assertEquals(listOf(listOf(3) to NoteColor.DEFAULT, listOf(4) to NoteColor.DEFAULT), f.output.colors.drop(2))
    }

    @Test
    fun whenTakeEndsWithoutLoop_thenItFinishesWithReportAndStops() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.tapMeasure(3)
        f.controller.start(SessionMode.PLAY)
        f.controller.onNoteOn(60, f.takeStartNanos + LATENCY)
        val endNanos = f.takeStartNanos + MEASURE_NANOS + LATENCY

        f.controller.tick(endNanos + MATCH_WINDOW - MS)
        assertTrue(f.output.results.isEmpty())
        f.controller.tick(endNanos + MATCH_WINDOW + MS)

        val result = f.output.results.single() as TakeResult.Play
        assertEquals(1, result.report.correct)
        assertEquals(1f, result.report.accuracy, 0f)
        assertTrue(result.errors.isEmpty())
        assertFalse(f.controller.isRunning)
        assertFalse(f.clock.isRunning)
    }

    @Test
    fun whenTakeEndsWithErrors_thenResultListsThemByMeasureNumber() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.tapMeasure(2)
        f.controller.start(SessionMode.PLAY)
        f.controller.tick(f.takeStartNanos + 2 * MEASURE_NANOS + LATENCY + MATCH_WINDOW + MS)

        val result = f.output.results.single() as TakeResult.Play

        assertEquals(listOf(3, 4), result.errors.map { it.measureNumber })
        assertEquals(listOf(5, 6), result.errors.map { it.errors.single().note.id })
        assertTrue(result.errors.all { it.errors.single().verdict == Verdict.LATE })
    }

    @Test
    fun whenTakeEndsWithLoop_thenNextPassStartsWithNewCountInAndFreshCounters() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.setLoop(LoopRange.Measures(3..3))
        f.controller.start(SessionMode.PLAY)
        f.controller.onNoteOn(61, f.takeStartNanos + LATENCY)
        val endNanos = f.takeStartNanos + MEASURE_NANOS + LATENCY + MATCH_WINDOW + MS
        f.nowNanos = endNanos

        f.controller.tick(endNanos)

        assertEquals(1, f.output.passes.size)
        assertTrue(f.output.results.isEmpty())
        assertTrue(f.controller.isRunning)
        assertTrue(f.clock.isRunning)
        assertEquals(1, f.output.clears)
        assertEquals(PlayCounters(), f.output.progress.last().first)
        // Count-in: the new pass starts one measure before the loop.
        assertEquals(2.0 * MEASURE_TICKS, f.clock.tickAt(endNanos), 1e-6)
    }

    @Test
    fun whenOutputAnswersFinishAfterAPass_thenTakeEndsWithThatPassAsResultAndClockStops() {
        f.output.afterPass = AfterPass.FINISH
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.setLoop(LoopRange.Measures(3..3))
        f.controller.start(SessionMode.PLAY)
        f.controller.onNoteOn(60, f.takeStartNanos + LATENCY)
        val endNanos = f.takeStartNanos + MEASURE_NANOS + LATENCY + MATCH_WINDOW + MS

        f.controller.tick(endNanos)

        assertEquals(1, f.output.passes.size)
        val result = f.output.results.single() as TakeResult.Play
        assertEquals(1f, result.report.accuracy, 0f)
        assertEquals(f.output.passes.single().accuracy, result.report.accuracy, 0f)
        assertFalse(f.controller.isRunning)
        assertFalse(f.clock.isRunning)
        assertEquals(listOf(true, false), f.output.running)
    }

    @Test
    fun whenTakeEndsWithoutLoop_thenNoPassIsReported() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.tapMeasure(3)
        f.controller.start(SessionMode.PLAY)

        f.controller.tick(f.takeStartNanos + MEASURE_NANOS + LATENCY + MATCH_WINDOW + MS)

        assertTrue(f.output.passes.isEmpty())
    }

    @Test
    fun whenTakeIsStopped_thenClockPausesSchedulerResetsAndNoResultIsReported() {
        f.controller.start(SessionMode.PLAY)
        f.controller.onNoteOn(60, f.takeStartNanos + LATENCY)

        f.controller.stop()

        assertFalse(f.clock.isRunning)
        assertTrue(f.sink.allNotesOffCount >= 2)
        assertTrue(f.output.results.isEmpty())
        assertEquals(listOf(true, false), f.output.running)
        assertEquals(listOf(1) to NoteColor.CORRECT, f.lastColors)
        assertEquals(1, f.output.clears)
    }

    @Test
    fun whenTakeStarts_thenSchedulerStopsAtTheRangeEnd() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)
        assertEquals(4 * MEASURE_TICKS, f.scheduler.endTick)
        f.controller.stop()

        f.controller.setLoop(LoopRange.Measures(1..2))
        f.controller.start(SessionMode.PLAY)

        assertEquals(3 * MEASURE_TICKS, f.scheduler.endTick)
    }

    @Test
    fun whenMissedNoteIsTiedAcrossABarline_thenItIsOneErrorInItsFirstMeasure() {
        val tied = Fixture(score = scoreOf(Spec(60, 1440, Hand.RIGHT, tieStart = true), Spec(60, 1920, Hand.RIGHT, tieStop = true)))
        tied.controller.start(SessionMode.PLAY)

        tied.controller.tick(START + 6 * MEASURE_NANOS)

        val result = tied.output.results.single() as TakeResult.Play
        val measure = result.errors.single()
        assertEquals(1, measure.measureNumber)
        assertEquals(0, measure.errors.single().note.id)
    }

    @Test
    fun whenAccompanyIsOn_thenOnlyTheInactiveHandIsPlayedByTheApp() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.setAccompany(true)
        f.controller.start(SessionMode.PLAY)

        assertFalse(f.scheduler.playRightHand)
        assertTrue(f.scheduler.playLeftHand)
    }

    @Test
    fun whenAccompanyIsOff_thenTheAppPlaysNothing() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.start(SessionMode.PLAY)

        assertFalse(f.scheduler.playRightHand)
        assertFalse(f.scheduler.playLeftHand)
    }

    @Test
    fun whenBothHandsAreActive_thenAccompanyPlaysNothing() {
        f.controller.setAccompany(true)
        f.controller.start(SessionMode.PLAY)

        assertFalse(f.scheduler.playRightHand)
        assertFalse(f.scheduler.playLeftHand)
    }

    @Test
    fun whenPlayAlongIsOn_thenTheAppPlaysBothHandsEvenWithOneSelected() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.setPlayAlong(true)
        f.controller.start(SessionMode.PLAY)

        assertTrue(f.scheduler.playRightHand)
        assertTrue(f.scheduler.playLeftHand)
    }

    @Test
    fun whenPlayAlongIsOnWithBothHandsActive_thenTheAppPlaysBothHands() {
        f.controller.setPlayAlong(true)
        f.controller.start(SessionMode.PLAY)

        assertTrue(f.scheduler.playRightHand)
        assertTrue(f.scheduler.playLeftHand)
    }

    @Test
    fun whenPlayAlongChangesDuringATake_thenTheTakeStops() {
        f.controller.start(SessionMode.PLAY)

        f.controller.setPlayAlong(true)

        assertFalse(f.controller.isRunning)
        assertEquals(listOf(true, false), f.output.running)
    }

    @Test
    fun whenPlayTakeRuns_thenCursorFollowsWhatIsHeardAndNeverPrecedesTheTake() {
        f.controller.tapMeasure(1)
        assertNull(f.controller.playCursorTick(START))
        f.controller.start(SessionMode.PLAY)

        assertEquals(MEASURE_TICKS.toDouble(), f.controller.playCursorTick(START)!!, 1e-6)
        assertEquals(MEASURE_TICKS + 960.0, f.controller.playCursorTick(f.takeStartNanos + LATENCY + MEASURE_NANOS / 2)!!, 1e-6)
    }
}

class SessionControllerListenTest {
    private val f = Fixture()

    /** Wall time at which a take of the last measure, started at [START], is past its end. */
    private val lastMeasureEndNanos = f.takeStartNanos + MEASURE_NANOS + LATENCY + MATCH_WINDOW + MS

    init {
        f.controller.setListen(true)
    }

    @Test
    fun whenListenTakeStarts_thenTheAppPlaysTheSelectedHandsOnly() {
        f.controller.setHands(HandSelection.RIGHT)

        f.controller.start(SessionMode.PLAY)

        assertTrue(f.scheduler.playRightHand)
        assertFalse(f.scheduler.playLeftHand)
    }

    @Test
    fun whenListeningToOneHandWithAccompany_thenTheAppPlaysBothHands() {
        f.controller.setHands(HandSelection.LEFT)
        f.controller.setAccompany(true)

        f.controller.start(SessionMode.PLAY)

        assertTrue(f.scheduler.playRightHand)
        assertTrue(f.scheduler.playLeftHand)
    }

    @Test
    fun whenKeysArePressedOrNotesPassWhileListening_thenNothingIsJudged() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)

        f.controller.onNoteOn(67, f.takeStartNanos + LATENCY)
        f.controller.onNoteOn(61, f.takeStartNanos + LATENCY)
        f.controller.tick(f.takeStartNanos + LATENCY + MATCH_WINDOW + MS)

        assertTrue(f.output.progress.isEmpty())
        assertTrue(f.output.colors.isEmpty())
        assertTrue(f.output.wrongPresses.isEmpty())
    }

    @Test
    fun whenListenTakeEndsWithoutLoop_thenItStopsWithoutAResult() {
        f.controller.tapMeasure(3)
        f.controller.start(SessionMode.PLAY)

        f.controller.tick(lastMeasureEndNanos - 2 * MS)
        assertTrue(f.controller.isRunning)
        f.controller.tick(lastMeasureEndNanos)

        assertFalse(f.controller.isRunning)
        assertFalse(f.clock.isRunning)
        assertEquals(1, f.backing.stops)
        assertTrue(f.output.results.isEmpty())
        assertEquals(listOf(true, false), f.output.running)
    }

    @Test
    fun whenListenTakeEndsWithLoop_thenItRestartsWithNewCountInAndReportsNoPass() {
        f.controller.setLoop(LoopRange.Measures(3..3))
        f.controller.start(SessionMode.PLAY)
        f.nowNanos = lastMeasureEndNanos

        f.controller.tick(lastMeasureEndNanos)

        assertTrue(f.controller.isRunning)
        assertEquals(2.0 * MEASURE_TICKS, f.clock.tickAt(lastMeasureEndNanos), 1e-6)
        assertEquals(2, f.backing.starts.size)
        assertTrue(f.output.passes.isEmpty())
        assertTrue(f.output.results.isEmpty())
    }

    @Test
    fun whenListenTakeIsStopped_thenClockPausesAndSchedulerResets() {
        f.controller.start(SessionMode.PLAY)
        val silenced = f.sink.allNotesOffCount

        f.controller.stop()

        assertFalse(f.clock.isRunning)
        assertEquals(silenced + 1, f.sink.allNotesOffCount)
        assertEquals(1, f.backing.stops)
        assertTrue(f.output.results.isEmpty())
    }

    @Test
    fun whenListenTakeRuns_thenCursorFollowsWhatIsHeard() {
        f.controller.tapMeasure(1)
        val halfway = f.takeStartNanos + LATENCY + MEASURE_NANOS / 2

        f.controller.start(SessionMode.PLAY)

        assertEquals(MEASURE_TICKS.toDouble(), f.controller.playCursorTick(START)!!, 1e-6)
        assertEquals(MEASURE_TICKS + 960.0, f.controller.playCursorTick(halfway)!!, 1e-6)
    }

    @Test
    fun whenListenChangesDuringATake_thenTheTakeStops() {
        f.controller.start(SessionMode.PLAY)

        f.controller.setListen(false)

        assertFalse(f.controller.isRunning)
        assertEquals(listOf(true, false), f.output.running)
    }
}

class SessionControllerKeyColourTest {
    private val f = Fixture()

    @Test
    fun whenThereIsNoTake_thenAPressIsNotJudged() {
        assertEquals(NoteColor.DEFAULT, f.controller.onNoteOn(60, 0))
    }

    @Test
    fun whenPractising_thenTheColourTellsRightWrongAndRepeatedApart() {
        f.controller.start(SessionMode.PRACTICE)

        assertEquals(NoteColor.CORRECT, f.controller.onNoteOn(60, 0))
        assertEquals(NoteColor.WRONG, f.controller.onNoteOn(61, 0))
        assertEquals(NoteColor.DEFAULT, f.controller.onNoteOn(60, 0))
    }

    @Test
    fun whenPlaying_thenOnlyAPressOnTimeIsCorrect() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)

        assertEquals(NoteColor.CORRECT, f.controller.onNoteOn(67, f.takeStartNanos + LATENCY))
        assertEquals(NoteColor.WRONG, f.controller.onNoteOn(43, f.takeStartNanos + LATENCY + 200 * MS))
        assertEquals(NoteColor.WRONG, f.controller.onNoteOn(61, f.takeStartNanos + LATENCY))
    }

    @Test
    fun whenPlayingEarly_thenTheColourIsWrong() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)

        assertEquals(NoteColor.WRONG, f.controller.onNoteOn(67, f.takeStartNanos + LATENCY - 200 * MS))
    }

    @Test
    fun whenListening_thenAPressIsNotJudged() {
        f.controller.setListen(true)
        f.controller.start(SessionMode.PLAY)

        assertEquals(NoteColor.DEFAULT, f.controller.onNoteOn(60, f.takeStartNanos + LATENCY))
    }

    @Test
    fun whenReleaseIsLatched_thenTheNoteStaysGreenAndTheChordCanBeCompleted() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)

        f.controller.onNoteOff(60, latch = true)
        f.controller.onNoteOn(48, 0)

        assertEquals(listOf(listOf(1) to NoteColor.CORRECT, listOf(0) to NoteColor.CORRECT), f.output.colors)
        assertEquals(listOf(0, 960), f.output.cursors)
    }

    @Test
    fun whenReleaseIsNotLatched_thenTheChordIsNotCompleted() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)

        f.controller.onNoteOff(60)
        f.controller.onNoteOn(48, 0)

        assertEquals(listOf(1) to NoteColor.DEFAULT, f.output.colors[1])
        assertEquals(listOf(0), f.output.cursors)
    }

    @Test
    fun whenTheLastKeyOfALoopedChordIsReleasedLatched_thenItsNoteRevertsInTheNewPass() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.setLoop(LoopRange.Measures(3..3))
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)

        f.controller.onNoteOff(60, latch = true)

        assertEquals(listOf(6) to NoteColor.DEFAULT, f.lastColors)
    }
}

class SessionControllerExpectedKeysTest {
    private val f = Fixture()

    @Test
    fun whenPractising_thenTheKeysStillToPressAreExpected() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)
        f.controller.onNoteOff(60)
        f.controller.onNoteOn(60, 0)
        f.controller.onNoteOn(48, 0)

        assertEquals(listOf(setOf(48, 60), setOf(48), setOf(48, 60), setOf(48), setOf(64)), f.output.expected)
    }

    @Test
    fun whenReleaseIsLatched_thenTheKeyIsNotExpectedAgain() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)

        f.controller.onNoteOff(60, latch = true)

        assertEquals(listOf(setOf(48, 60), setOf(48)), f.output.expected)
    }

    @Test
    fun whenPracticeLoopStartsOver_thenItsFirstKeysAreExpected() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.setLoop(LoopRange.Measures(2..3))
        f.controller.start(SessionMode.PRACTICE)

        f.controller.onNoteOn(72, 0)
        f.controller.onNoteOn(60, 0)

        assertEquals(listOf(setOf(72), setOf(60), setOf(72)), f.output.expected)
    }

    @Test
    fun whenTakeIsStoppedOrFinishes_thenNoKeyIsExpected() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.stop()
        assertEquals(emptySet<Int>(), f.output.expected.last())

        f.controller.setHands(HandSelection.RIGHT)
        f.controller.tapMeasure(3)
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)

        assertFalse(f.controller.isRunning)
        assertEquals(emptySet<Int>(), f.output.expected.last())
    }

    @Test
    fun whenPlaying_thenTheDueKeysAreReportedOnlyWhenTheyChange() {
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)
        val due = f.takeStartNanos + LATENCY

        f.controller.tick(START)
        assertTrue(f.output.expected.isEmpty())
        f.controller.tick(due - 300 * MS)
        f.controller.tick(due - 200 * MS)
        f.controller.onNoteOn(67, due)
        f.controller.onNoteOn(43, due)

        assertEquals(listOf(setOf(43, 67), setOf(43), emptySet()), f.output.expected)
    }

    @Test
    fun whenPlayTakeFinishes_thenNoKeyIsExpected() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.tapMeasure(3)
        f.controller.start(SessionMode.PLAY)
        f.controller.tick(f.takeStartNanos + LATENCY)

        f.controller.tick(f.takeStartNanos + MEASURE_NANOS + LATENCY + MATCH_WINDOW + MS)

        assertEquals(listOf(setOf(60), emptySet()), f.output.expected)
    }

    @Test
    fun whenListening_thenTheSoundingKeysAreExpectedAfterTheCountIn() {
        f.controller.setListen(true)
        f.controller.tapMeasure(1)
        f.controller.start(SessionMode.PLAY)
        val heard = f.takeStartNanos + LATENCY

        // The count-in runs over the first measure, whose notes the app does not play.
        f.controller.tick(START + LATENCY + MS)
        assertTrue(f.output.expected.isEmpty())
        f.controller.tick(heard + MS)
        // Each note is a quarter: 500 ms.
        f.controller.tick(heard + 501 * MS)
        f.controller.stop()

        assertEquals(listOf(setOf(43, 67), emptySet()), f.output.expected)
    }

    @Test
    fun whenListeningIsStoppedWhileANoteSounds_thenNoKeyIsExpected() {
        f.controller.setListen(true)
        f.controller.start(SessionMode.PLAY)
        f.controller.tick(f.takeStartNanos + LATENCY + MS)

        f.controller.stop()

        assertEquals(listOf(setOf(48, 60), emptySet()), f.output.expected)
    }

    @Test
    fun whenListeningToATiedNote_thenItsKeyIsExpectedThroughTheWholeChain() {
        val chain = scoreOf(Spec(60, 1440, Hand.RIGHT, tieStart = true), Spec(60, 1920, Hand.RIGHT, tieStop = true))
        val tied = Fixture(score = chain)
        tied.controller.setListen(true)
        tied.controller.start(SessionMode.PLAY)

        // Tick 2160, in the second note of the chain.
        tied.controller.tick(tied.takeStartNanos + LATENCY + 2_250 * MS)

        assertEquals(listOf(setOf(60)), tied.output.expected)
    }
}

class SessionControllerBackingTest {
    private val f = Fixture()

    @Test
    fun whenPlayTakeStarts_thenBackingStartsAtTheFirstTickWhenTheCountInEnds() {
        f.controller.tapMeasure(1)

        f.controller.start(SessionMode.PLAY)

        val start = f.backing.starts.single()
        assertEquals(MEASURE_TICKS, start.tick)
        assertEquals(f.takeStartNanos.toDouble(), start.wallNanos.toDouble(), TOLERANCE.toDouble())
        assertEquals(1.0, start.tempoScale, 0.0)
    }

    @Test
    fun whenTempoScaleIsSet_thenBackingStartsWithItAndTheCountInTakesLonger() {
        f.controller.tempoScale = 0.5

        f.controller.start(SessionMode.PLAY)

        val start = f.backing.starts.single()
        assertEquals(0.5, start.tempoScale, 0.0)
        assertEquals((START + 2 * MEASURE_NANOS).toDouble(), start.wallNanos.toDouble(), TOLERANCE.toDouble())
    }

    @Test
    fun whenLoopPassRepeats_thenBackingRestartsAtTheLoopStartAfterTheNewCountIn() {
        f.controller.setHands(HandSelection.RIGHT)
        f.controller.setLoop(LoopRange.Measures(3..3))
        f.controller.start(SessionMode.PLAY)
        val endNanos = f.takeStartNanos + MEASURE_NANOS + LATENCY + MATCH_WINDOW + MS
        f.nowNanos = endNanos

        f.controller.tick(endNanos)

        assertEquals(2, f.backing.starts.size)
        val second = f.backing.starts.last()
        assertEquals(3 * MEASURE_TICKS, second.tick)
        assertEquals((endNanos + MEASURE_NANOS).toDouble(), second.wallNanos.toDouble(), TOLERANCE.toDouble())
        assertEquals(0, f.backing.stops)
    }

    @Test
    fun whenTakeIsStopped_thenBackingStops() {
        f.controller.start(SessionMode.PLAY)

        f.controller.stop()

        assertEquals(1, f.backing.stops)
    }

    @Test
    fun whenTakeFinishes_thenBackingStops() {
        f.controller.tapMeasure(3)
        f.controller.start(SessionMode.PLAY)

        f.controller.tick(f.takeStartNanos + MEASURE_NANOS + LATENCY + MATCH_WINDOW + MS)

        assertEquals(1, f.output.results.size)
        assertEquals(1, f.backing.stops)
    }

    @Test
    fun whenPracticeRuns_thenBackingIsNeverStarted() {
        f.controller.start(SessionMode.PRACTICE)
        f.controller.stop()

        assertTrue(f.backing.starts.isEmpty())
    }
}

class SessionControllerPositionTest {
    private val f = Fixture()

    @Test
    fun whenNextMeasure_thenStartMovesOneAndClampsAtTheEnd() {
        f.controller.nextMeasure()
        assertEquals(1, f.controller.startMeasure)

        repeat(5) { f.controller.nextMeasure() }

        assertEquals(3, f.controller.startMeasure)
        assertEquals(MEASURE_TICKS * 3, f.output.cursors.last())
    }

    @Test
    fun whenBackToStart_thenStartIsTheFirstMeasure() {
        f.controller.tapMeasure(2)

        f.controller.backToStart()

        assertEquals(0, f.controller.startMeasure)
    }

    @Test
    fun whenBackToStartWithLoop_thenStartIsTheLoopStart() {
        f.controller.setLoop(LoopRange.Measures(1..2))
        f.controller.tapMeasure(2)

        f.controller.backToStart()

        assertEquals(1, f.controller.startMeasure)
    }

    @Test
    fun whenMeasureIsTapped_thenItBecomesTheStart() {
        f.controller.tapMeasure(2)

        assertEquals(2, f.controller.startMeasure)
        assertEquals(2 to null, f.output.positions.last())
    }

    @Test
    fun whenMeasureOutsideLoopIsTapped_thenItIsIgnored() {
        f.controller.setLoop(LoopRange.Measures(1..2))

        f.controller.tapMeasure(3)

        assertEquals(1, f.controller.startMeasure)
    }

    @Test
    fun whenNextMeasureWithLoop_thenStartStopsAtTheLoopEnd() {
        f.controller.setLoop(LoopRange.Measures(1..2))

        repeat(3) { f.controller.nextMeasure() }

        assertEquals(2, f.controller.startMeasure)
    }

    @Test
    fun whenLoopIsToggledOn_thenItCoversFourMeasuresFromTheStart() {
        f.controller.toggleLoop()

        assertEquals(LoopRange.Measures(0..3), f.controller.loop)
    }

    @Test
    fun whenLoopIsToggledOnNearTheEnd_thenItIsClampedToThePiece() {
        f.controller.tapMeasure(2)

        f.controller.toggleLoop()

        assertEquals(LoopRange.Measures(2..3), f.controller.loop)
    }

    @Test
    fun whenLoopIsToggledTwice_thenItIsOff() {
        f.controller.toggleLoop()
        f.controller.toggleLoop()

        assertNull(f.controller.loop)
    }

    @Test
    fun whenLoopMovesPastTheStart_thenStartFollowsIntoTheLoop() {
        f.controller.setLoop(LoopRange.Measures(2..3))

        assertEquals(2, f.controller.startMeasure)
    }

    @Test
    fun whenTakeRuns_thenLoopChangeStopsItAndStartPositionIsLocked() {
        f.controller.start(SessionMode.PLAY)
        f.controller.nextMeasure()
        assertEquals(0, f.controller.startMeasure)

        f.controller.toggleLoop()

        assertFalse(f.controller.isRunning)
        assertFalse(f.clock.isRunning)
    }

    @Test
    fun whenHandsChangeDuringTake_thenTakeStops() {
        f.controller.start(SessionMode.PRACTICE)

        f.controller.setHands(HandSelection.RIGHT)

        assertFalse(f.controller.isRunning)
    }
}

class SessionControllerSegmentTest {
    private val f = Fixture()

    @Test
    fun whenPracticingASegment_thenOnlyItsChordsAreExpectedAndTheCursorReturnsToItsStart() {
        f.controller.setLoop(LoopRange.Notes(960, 1920))
        f.controller.start(SessionMode.PRACTICE)

        f.controller.onNoteOn(64, 0)
        f.controller.onNoteOn(43, 0)
        f.controller.onNoteOn(67, 0)

        assertEquals(listOf(960, 960, 1920, 960), f.output.cursors)
        assertTrue(f.output.results.isEmpty())
        assertTrue(f.controller.isRunning)
    }

    @Test
    fun whenWrongKeyIsPressedInASegment_thenItNeitherAdvancesNorRestarts() {
        f.controller.setLoop(LoopRange.Notes(960, 1920))
        f.controller.start(SessionMode.PRACTICE)

        f.controller.onNoteOn(72, 0)

        assertEquals(listOf(72 to 960.0), f.output.wrongPresses)
        assertEquals(listOf(960, 960), f.output.cursors)
    }

    @Test
    fun whenSegmentIsOneChord_thenEveryPassNeedsFreshKeyPresses() {
        f.controller.setLoop(LoopRange.Notes(0, 0))
        f.controller.start(SessionMode.PRACTICE)
        f.controller.onNoteOn(60, 0)
        f.controller.onNoteOn(48, 0)
        assertEquals(listOf(0, 0, 0), f.output.cursors)

        // 60 is still held from the last pass, so 48 alone does not complete the chord again.
        f.controller.onNoteOff(48)
        f.controller.onNoteOn(48, 0)
        assertEquals(listOf(0, 0, 0), f.output.cursors)

        f.controller.onNoteOff(60)
        f.controller.onNoteOn(60, 0)
        assertEquals(listOf(0, 0, 0, 0), f.output.cursors)
    }

    @Test
    fun whenSegmentPlays_thenItCountsInOneMeasureEndsAtTheSegmentEndAndRepeats() {
        f.controller.setLoop(LoopRange.Notes(960, 1920))
        f.controller.start(SessionMode.PLAY)
        assertEquals(960.0 - MEASURE_TICKS, f.clock.tickAt(START), 1e-6)
        assertEquals(960, f.scheduler.notesFromTick)
        assertEquals(2 * MEASURE_TICKS, f.scheduler.endTick)
        assertEquals(960, f.backing.starts.single().tick)

        // The segment is one and a half measures.
        val endNanos = f.takeStartNanos + 3 * MEASURE_NANOS / 2 + LATENCY + MATCH_WINDOW + MS
        f.nowNanos = endNanos
        f.controller.tick(endNanos)

        assertEquals(1, f.output.passes.size)
        assertTrue(f.controller.isRunning)
        assertEquals(960.0 - MEASURE_TICKS, f.clock.tickAt(endNanos), 1e-6)
    }

    @Test
    fun whenNextOnsetIsInTheSameMeasure_thenTheSegmentEndsThere() {
        f.controller.setLoop(LoopRange.Notes(0, 0))

        f.controller.start(SessionMode.PLAY)

        assertEquals(960, f.scheduler.endTick)
    }

    @Test
    fun whenTheMeasureEndsBeforeTheNextOnset_thenTheSegmentEndsWithTheMeasure() {
        val gap = Fixture(score = scoreOf(Spec(60, 0, Hand.RIGHT), Spec(62, 960, Hand.RIGHT), Spec(64, 2880, Hand.RIGHT)))
        gap.controller.setLoop(LoopRange.Notes(960, 960))

        gap.controller.start(SessionMode.PLAY)

        assertEquals(MEASURE_TICKS, gap.scheduler.endTick)
    }

    @Test
    fun whenSegmentIsSet_thenTapsAndNextMeasureAreIgnored() {
        f.controller.setLoop(LoopRange.Notes(1920, 3840))
        assertEquals(1, f.controller.startMeasure)

        f.controller.tapMeasure(2)
        f.controller.nextMeasure()
        f.controller.backToStart()

        assertEquals(1, f.controller.startMeasure)
        assertEquals(1920, f.output.cursors.last())
    }

    @Test
    fun whenLoopIsToggledWithASegment_thenItIsClearedAndTheStartStaysInItsMeasure() {
        f.controller.setLoop(LoopRange.Notes(2880, 3840))

        f.controller.toggleLoop()

        assertNull(f.controller.loop)
        assertEquals(1 to null, f.output.positions.last())
        assertEquals(MEASURE_TICKS, f.output.cursors.last())
    }

    @Test
    fun whenASegmentReplacesAMeasureLoopAndBack_thenTheTakeFollowsTheLatest() {
        f.controller.setLoop(LoopRange.Measures(1..2))
        f.controller.setLoop(LoopRange.Notes(0, 0))
        assertEquals(0 to LoopRange.Notes(0, 0), f.output.positions.last())

        f.controller.setLoop(LoopRange.Measures(1..2))
        f.controller.start(SessionMode.PLAY)

        assertEquals(MEASURE_TICKS, f.scheduler.notesFromTick)
        assertEquals(3 * MEASURE_TICKS, f.scheduler.endTick)
    }
}
