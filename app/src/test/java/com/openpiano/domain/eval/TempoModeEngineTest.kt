package com.openpiano.domain.eval

import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureTimeMillis

class TempoModeEngineTest {
    private fun engineOf(
        vararg specs: NoteSpec,
        scale: Double = 1.0,
        tempoMap: TempoMap = TEMPO_120,
    ): TempoModeEngine {
        val score = scoreOf(*specs, tempoMap = tempoMap)
        val timeline = ChordTimeline.build(score, HandSelection.BOTH, 0, Int.MAX_VALUE)
        return TempoModeEngine(timeline, tempoMap, scale)
    }

    /** At 120 bpm one millisecond is 0.96 ticks. */
    private fun ticksAt(ms: Double) = ms * 0.96

    private fun assertOffsetMs(expectedMs: Double, judgement: Judgement) =
        assertEquals(expectedMs * 1e6, judgement.offsetNanos.toDouble(), 1_000.0)

    @Test
    fun pressAtExactTick_isCorrectWithZeroOffset() {
        val engine = engineOf(NoteSpec(60, 480))

        val judgement = engine.onNoteOn(60, 480.0)

        assertEquals(Verdict.CORRECT, judgement.verdict)
        assertArrayEquals(intArrayOf(0), judgement.noteIds)
        assertEquals(0L, judgement.offsetNanos)
    }

    @Test
    fun pressWithin99Ms_isCorrectWithTheOffset() {
        val early = engineOf(NoteSpec(60, 480)).onNoteOn(60, 480.0 - ticksAt(99.0))
        val late = engineOf(NoteSpec(60, 480)).onNoteOn(60, 480.0 + ticksAt(99.0))

        assertEquals(Verdict.CORRECT, early.verdict)
        assertOffsetMs(-99.0, early)
        assertEquals(Verdict.CORRECT, late.verdict)
        assertOffsetMs(99.0, late)
    }

    @Test
    fun pressBeforeTheOnTimeWindow_isEarly() {
        val judgement = engineOf(NoteSpec(60, 480)).onNoteOn(60, 480.0 - ticksAt(150.0))

        assertEquals(Verdict.EARLY, judgement.verdict)
        assertArrayEquals(intArrayOf(0), judgement.noteIds)
        assertOffsetMs(-150.0, judgement)
    }

    @Test
    fun pressAfterTheOnTimeWindow_isLate() {
        val judgement = engineOf(NoteSpec(60, 480)).onNoteOn(60, 480.0 + ticksAt(150.0))

        assertEquals(Verdict.LATE, judgement.verdict)
        assertOffsetMs(150.0, judgement)
    }

    @Test
    fun samePitchBeyondTheMatchWindow_isExtraAndTheNoteLaterMissesAsLate() {
        val engine = engineOf(NoteSpec(60, 480))

        val extra = engine.onNoteOn(60, 480.0 + ticksAt(400.0))
        val misses = engine.advanceTo(480.0 + ticksAt(400.0))

        assertEquals(Verdict.WRONG_NOTE, extra.verdict)
        assertEquals(0, extra.noteIds.size)
        assertEquals(0L, extra.offsetNanos)
        assertEquals(listOf(Verdict.LATE), misses.map { it.verdict })
        assertArrayEquals(intArrayOf(0), misses.single().noteIds)
    }

    @Test
    fun wrongPitchNearAnExpectedNote_consumesThatNote() {
        val engine = engineOf(NoteSpec(60, 480))

        val judgement = engine.onNoteOn(62, 480.0 + ticksAt(50.0))

        assertEquals(Verdict.WRONG_NOTE, judgement.verdict)
        assertArrayEquals(intArrayOf(0), judgement.noteIds)
        assertOffsetMs(50.0, judgement)
        assertTrue(engine.advanceTo(10_000.0).isEmpty())
        assertEquals(Verdict.WRONG_NOTE, engine.report().verdictOf(0))
        assertEquals(Verdict.WRONG_NOTE, engine.onNoteOn(60, 480.0).verdict)
        assertEquals(1, engine.report().extraNotes)
    }

    @Test
    fun wrongPitchWithNothingNearby_isAnExtraNote() {
        val engine = engineOf(NoteSpec(60, 480))

        val judgement = engine.onNoteOn(62, 0.0)

        assertEquals(Verdict.WRONG_NOTE, judgement.verdict)
        assertEquals(0, judgement.noteIds.size)
        assertEquals(0L, judgement.offsetNanos)
        assertNull(engine.report().verdictOf(0))
    }

    @Test
    fun wrongPitch_prefersTheNearestInTimeThenTheClosestInPitch() {
        val engine = engineOf(NoteSpec(60, 480), NoteSpec(72, 480), NoteSpec(65, 720))

        val sameTime = engine.onNoteOn(70, 480.0)
        val nearerInTime = engine.onNoteOn(50, 720.0 - ticksAt(20.0))

        assertArrayEquals(intArrayOf(1), sameTime.noteIds)
        assertArrayEquals(intArrayOf(2), nearerInTime.noteIds)
    }

    @Test
    fun wrongPitchBeyondTheOnTimeWindow_isExtraAndLeavesTheNoteAvailable() {
        val engine = engineOf(NoteSpec(60, 480))

        val extra = engine.onNoteOn(62, 480.0 - ticksAt(300.0))
        val correct = engine.onNoteOn(60, 480.0)

        assertEquals(Verdict.WRONG_NOTE, extra.verdict)
        assertEquals(0, extra.noteIds.size)
        assertEquals(Verdict.CORRECT, correct.verdict)
        val report = engine.report()
        assertEquals(1, report.correct)
        assertEquals(1, report.extraNotes)
    }

    @Test
    fun wrongPitchWithinTheOnTimeWindow_consumesTheNoteSoTheRightKeyLaterIsExtra() {
        val engine = engineOf(NoteSpec(60, 480))

        val wrong = engine.onNoteOn(62, 480.0 - ticksAt(80.0))
        val later = engine.onNoteOn(60, 480.0 + ticksAt(100.0))

        assertArrayEquals(intArrayOf(0), wrong.noteIds)
        assertEquals(Verdict.WRONG_NOTE, later.verdict)
        assertEquals(0, later.noteIds.size)
        assertEquals(1, engine.report().extraNotes)
    }

    @Test
    fun wrongPitchEquidistantFromTwoNotes_consumesTheClosestInPitch() {
        val engine = engineOf(NoteSpec(60, 480), NoteSpec(70, 480))

        val judgement = engine.onNoteOn(67, 480.0)
        val other = engine.onNoteOn(61, 480.0)

        assertArrayEquals(intArrayOf(1), judgement.noteIds)
        assertArrayEquals(intArrayOf(0), other.noteIds)
    }

    @Test
    fun chord_judgesEachPitchSeparately() {
        val engine = engineOf(NoteSpec(60, 480), NoteSpec(64, 480))

        val first = engine.onNoteOn(64, 480.0)
        val second = engine.onNoteOn(60, 480.0 + ticksAt(150.0))

        assertEquals(Verdict.CORRECT, first.verdict)
        assertArrayEquals(intArrayOf(1), first.noteIds)
        assertEquals(Verdict.LATE, second.verdict)
        assertArrayEquals(intArrayOf(0), second.noteIds)
    }

    @Test
    fun repeatedPitch_eachPressMatchesTheNearestUnmatchedNote() {
        val notes = arrayOf(NoteSpec(60, 480), NoteSpec(60, 720))

        val earlyFirst = engineOf(*notes)
        val tick = 570.0
        assertArrayEquals(intArrayOf(0), earlyFirst.onNoteOn(60, tick).noteIds)
        assertArrayEquals(intArrayOf(1), earlyFirst.onNoteOn(60, tick).noteIds)

        val lateFirst = engineOf(*notes)
        val laterTick = 650.0
        assertArrayEquals(intArrayOf(1), lateFirst.onNoteOn(60, laterTick).noteIds)
        assertArrayEquals(intArrayOf(0), lateFirst.onNoteOn(60, laterTick).noteIds)
    }

    @Test
    fun note_isNeverMatchedTwice() {
        val engine = engineOf(NoteSpec(60, 480))

        assertEquals(Verdict.CORRECT, engine.onNoteOn(60, 480.0).verdict)
        val again = engine.onNoteOn(60, 480.0)

        assertEquals(Verdict.WRONG_NOTE, again.verdict)
        assertEquals(0, again.noteIds.size)
    }

    @Test
    fun advanceTo_finalisesOnlyNotesOlderThanTheMatchWindowAndOnlyOnce() {
        val engine = engineOf(NoteSpec(60, 480), NoteSpec(62, 960))

        assertTrue(engine.advanceTo(ticksAt(800.0)).isEmpty())
        val misses = engine.advanceTo(ticksAt(900.0))
        assertEquals(listOf(Verdict.LATE), misses.map { it.verdict })
        assertArrayEquals(intArrayOf(0), misses.single().noteIds)
        assertEquals(0L, misses.single().offsetNanos)
        assertTrue(engine.advanceTo(ticksAt(900.0)).isEmpty())
    }

    @Test
    fun finish_finalisesTheRemainingNotesAsLate() {
        val engine = engineOf(NoteSpec(60, 480), NoteSpec(62, 960))
        engine.onNoteOn(60, 480.0)

        val misses = engine.finish()

        assertEquals(listOf(Verdict.LATE), misses.map { it.verdict })
        assertArrayEquals(intArrayOf(1), misses.single().noteIds)
        assertTrue(engine.finish().isEmpty())
    }

    @Test
    fun tempoScale_stretchesRealTimeSoTheWindowsDoNotWidenMusically() {
        val note = NoteSpec(60, 480)
        val tick = ticksAt(425.0) // 75 ms early at scale 1.0, 150 ms early at scale 0.5

        val normal = engineOf(note).onNoteOn(60, tick)
        val half = engineOf(note, scale = 0.5).onNoteOn(60, tick)

        assertEquals(Verdict.CORRECT, normal.verdict)
        assertOffsetMs(-75.0, normal)
        assertEquals(Verdict.EARLY, half.verdict)
        assertOffsetMs(-150.0, half)
    }

    @Test
    fun tempoChange_isRespected() {
        val tempoMap = TempoMap(listOf(TempoChange(0, 120.0), TempoChange(480, 60.0)))
        val note = NoteSpec(60, 960) // 0.5 s + 1 s = 1.5 s

        val onTime = engineOf(note, tempoMap = tempoMap).onNoteOn(60, 960.0)
        val late = engineOf(note, tempoMap = tempoMap).onNoteOn(60, 960.0 + 72.0) // 480 ticks/s => 150 ms

        assertEquals(Verdict.CORRECT, onTime.verdict)
        assertEquals(0L, onTime.offsetNanos)
        assertEquals(Verdict.LATE, late.verdict)
        assertOffsetMs(150.0, late)
    }

    @Test
    fun reset_forgetsEverything() {
        val engine = engineOf(NoteSpec(60, 480))
        engine.onNoteOn(60, 480.0)
        engine.onNoteOn(62, 0.0)

        engine.reset()

        assertNull(engine.report().verdictOf(0))
        assertEquals(0, engine.report().correct + engine.report().extraNotes)
        assertEquals(Verdict.CORRECT, engine.onNoteOn(60, 480.0).verdict)
        assertTrue(engine.finish().isEmpty())
    }

    @Test
    fun report_countsVerdictsAndComputesAccuracyWithExtras() {
        val engine = engineOf(NoteSpec(60, 480), NoteSpec(62, 960), NoteSpec(64, 1440), NoteSpec(65, 1920))
        engine.onNoteOn(60, 480.0)
        engine.onNoteOn(62, 960.0 + ticksAt(150.0))
        engine.onNoteOn(70, 0.0)
        assertNull(engine.report().verdictOf(2))
        engine.finish()

        val report = engine.report()

        assertEquals(4, report.totalNotes)
        assertEquals(1, report.correct)
        assertEquals(0, report.early)
        assertEquals(3, report.late)
        assertEquals(1, report.wrongNotes)
        assertEquals(1, report.extraNotes)
        assertEquals(1f / 5f, report.accuracy, 1e-6f)
        assertEquals(75_000_000.0, report.meanOffsetNanos.toDouble(), 1_000.0)
        assertEquals(Verdict.CORRECT, report.verdictOf(0))
        assertEquals(Verdict.LATE, report.verdictOf(1))
        assertEquals(Verdict.LATE, report.verdictOf(3))
        assertNull(report.verdictOf(99))
    }

    @Test
    fun report_meanOffsetIsNegativeForEarlyPresses() {
        val engine = engineOf(NoteSpec(60, 480))
        engine.onNoteOn(60, 480.0 - ticksAt(150.0))

        assertEquals(-150_000_000.0, engine.report().meanOffsetNanos.toDouble(), 1_000.0)
    }

    @Test
    fun report_withNoNotes_hasZeroAccuracy() {
        val engine = TempoModeEngine(ChordTimeline(emptyList()), TEMPO_120, 1.0)

        assertEquals(0f, engine.report().accuracy, 0f)
    }

    @Test
    fun largeTimeline_isProcessedWithoutQuadraticScans() {
        val specs = Array(5_000) { NoteSpec(40 + it % 40, it * 240, duration = 240) }
        val engine = engineOf(*specs)

        val elapsedMs = measureTimeMillis {
            for (spec in specs) {
                engine.onNoteOn(spec.pitch, spec.start.toDouble())
                engine.advanceTo(spec.start.toDouble())
            }
        }

        assertEquals(5_000, engine.report().correct)
        assertTrue("took $elapsedMs ms", elapsedMs < 1_000)
    }

    @Test
    fun whenAnOnsetIsWithinTheMatchWindowAhead_thenItIsDue() {
        val engine = engineOf(NoteSpec(60, 960))

        assertEquals(emptySet<Int>(), engine.duePitches(960.0 - ticksAt(351.0)))
        assertEquals(setOf(60), engine.duePitches(960.0 - ticksAt(350.0)))
    }

    @Test
    fun whenAnUnplayedOnsetIsMoreThanTheOnTimeWindowPast_thenItIsNoLongerDue() {
        val engine = engineOf(NoteSpec(60, 960))

        assertEquals(setOf(60), engine.duePitches(960.0 + ticksAt(100.0)))
        assertEquals(emptySet<Int>(), engine.duePitches(960.0 + ticksAt(101.0)))
    }

    @Test
    fun whenPartOfAChordIsPlayed_thenTheRestStaysDueBeforeALaterOnset() {
        val engine = engineOf(NoteSpec(60, 960), NoteSpec(64, 960), NoteSpec(67, 1200))

        assertEquals(setOf(60, 64), engine.duePitches(960.0))
        engine.onNoteOn(60, 960.0)
        assertEquals(setOf(64), engine.duePitches(960.0))
        engine.onNoteOn(64, 960.0)

        assertEquals(setOf(67), engine.duePitches(960.0))
    }

    @Test
    fun whenAPitchRepeats_thenItIsDueAgainAfterThePress() {
        val engine = engineOf(NoteSpec(60, 960), NoteSpec(60, 1200))
        engine.onNoteOn(60, 960.0)

        assertEquals(setOf(60), engine.duePitches(960.0))
        engine.onNoteOn(60, 1200.0)

        assertEquals(emptySet<Int>(), engine.duePitches(1200.0))
    }
}
