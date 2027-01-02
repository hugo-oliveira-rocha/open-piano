package com.openpiano.domain.eval

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WaitModeEngineTest {
    /** One chord per argument at ticks 0, 480, ...; note ids count up from 0 in argument order. */
    private fun engineOf(vararg chords: List<Int>): WaitModeEngine {
        var nextId = 0
        val expected = chords.mapIndexed { i, pitches ->
            ExpectedChord(i * 480, pitches.map { ExpectedNote(it, intArrayOf(nextId++)) })
        }
        return WaitModeEngine(ChordTimeline(expected))
    }

    private fun WaitEvent.asMatched() = this as WaitEvent.Matched

    @Test
    fun singleNotes_advanceOnePressAtATime() {
        val engine = engineOf(listOf(60), listOf(62))

        val first = engine.onNoteOn(60).asMatched()
        assertArrayEquals(intArrayOf(0), first.noteIds)
        assertTrue(first.chordCompleted)
        assertEquals(480, engine.currentTick)

        assertTrue(engine.onNoteOn(62).asMatched().chordCompleted)
        assertTrue(engine.isFinished)
        assertNull(engine.currentChord)
        assertNull(engine.currentTick)
    }

    @Test
    fun chord_requiresAllPitchesHeldAtTheSameTime() {
        val engine = engineOf(listOf(60, 64))

        assertFalse(engine.onNoteOn(60).asMatched().chordCompleted)
        assertArrayEquals(intArrayOf(0), (engine.onNoteOff(60) as WaitEvent.Released).noteIds)
        assertFalse(engine.onNoteOn(64).asMatched().chordCompleted)
        assertFalse(engine.isFinished)

        assertTrue(engine.onNoteOn(60).asMatched().chordCompleted)
        assertTrue(engine.isFinished)
    }

    @Test
    fun chord_orderOfPressesIsFree() {
        val engine = engineOf(listOf(60, 64))

        assertFalse(engine.onNoteOn(64).asMatched().chordCompleted)
        assertTrue(engine.onNoteOn(60).asMatched().chordCompleted)
    }

    @Test
    fun wrongPress_returnsPendingIdsAndDoesNotAdvance() {
        val engine = engineOf(listOf(60, 64, 67))
        engine.onNoteOn(64)

        val wrong = engine.onNoteOn(62) as WaitEvent.Wrong

        assertEquals(62, wrong.pitch)
        assertArrayEquals(intArrayOf(0, 2), wrong.pendingNoteIds)
        assertEquals(0, engine.currentTick)
    }

    @Test
    fun release_ofSatisfiedKeyOfIncompleteChord_isReported() {
        val engine = engineOf(listOf(60, 64))
        engine.onNoteOn(64)

        assertArrayEquals(intArrayOf(1), (engine.onNoteOff(64) as WaitEvent.Released).noteIds)
        assertFalse(engine.onNoteOn(60).asMatched().chordCompleted)
    }

    @Test
    fun release_ofIrrelevantOrUnsatisfiedKey_isIgnored() {
        val engine = engineOf(listOf(60, 64))

        assertSame(WaitEvent.Ignored, engine.onNoteOff(60))
        assertSame(WaitEvent.Ignored, engine.onNoteOff(30))
    }

    @Test
    fun heldKeyFromPreviousChord_mustBePressedAgain() {
        val engine = engineOf(listOf(60), listOf(60, 64))
        engine.onNoteOn(60)

        assertFalse(engine.onNoteOn(64).asMatched().chordCompleted)
        assertSame(WaitEvent.Ignored, engine.onNoteOff(60))
        assertTrue(engine.onNoteOn(60).asMatched().chordCompleted)
    }

    @Test
    fun repeatedNote_needsTwoPresses() {
        val engine = engineOf(listOf(60), listOf(60))

        assertTrue(engine.onNoteOn(60).asMatched().chordCompleted)
        assertFalse(engine.isFinished)
        assertTrue(engine.onNoteOn(60).asMatched().chordCompleted)
        assertTrue(engine.isFinished)
    }

    @Test
    fun repress_ofSatisfiedPitch_isIgnored() {
        val engine = engineOf(listOf(60, 64))
        engine.onNoteOn(60)

        assertSame(WaitEvent.Ignored, engine.onNoteOn(60))
    }

    @Test
    fun afterTheEnd_everythingIsIgnored() {
        val engine = engineOf(listOf(60))
        engine.onNoteOn(60)

        assertSame(WaitEvent.Ignored, engine.onNoteOn(60))
        assertSame(WaitEvent.Ignored, engine.onNoteOn(61))
        assertSame(WaitEvent.Ignored, engine.onNoteOff(60))
        assertEquals(0, engine.report().wrongPresses)
    }

    @Test
    fun reset_returnsToTheFirstChordWithNothingHeld() {
        val engine = engineOf(listOf(60, 64), listOf(62))
        engine.onNoteOn(60)
        engine.onNoteOn(61)

        engine.reset()

        assertEquals(0, engine.currentTick)
        assertNotNull(engine.currentChord)
        assertFalse(engine.onNoteOn(60).asMatched().chordCompleted)
        assertTrue(engine.onNoteOn(64).asMatched().chordCompleted)
        val report = engine.report()
        assertEquals(1, report.completedChords)
        assertEquals(0, report.wrongPresses)
    }

    @Test
    fun report_countsCompletedWrongAndCleanChords() {
        val engine = engineOf(listOf(60), listOf(62), listOf(64))
        engine.onNoteOn(60)
        engine.onNoteOn(61)
        engine.onNoteOn(62)

        val report = engine.report()

        assertEquals(3, report.totalChords)
        assertEquals(2, report.completedChords)
        assertEquals(1, report.wrongPresses)
        assertEquals(1, report.cleanChords)
        assertEquals(1f / 3f, report.accuracy, 1e-6f)
    }

    @Test
    fun report_withNoChords_hasZeroAccuracy() {
        val report = WaitModeEngine(ChordTimeline(emptyList())).report()

        assertEquals(0, report.totalChords)
        assertEquals(0f, report.accuracy, 0f)
    }

    @Test
    fun whenKeysSatisfyPartOfAChord_thenOnlyTheOthersArePending() {
        val engine = engineOf(listOf(60, 64), listOf(62))

        engine.onNoteOn(60)
        assertEquals(setOf(64), engine.pendingPitches)
        assertTrue(engine.isSatisfied(60))
        engine.onNoteOff(60)

        assertEquals(setOf(60, 64), engine.pendingPitches)
        assertFalse(engine.isSatisfied(60))
    }

    @Test
    fun whenChordsAreCompleted_thenTheNextIsPendingAndNothingAfterTheLast() {
        val engine = engineOf(listOf(60), listOf(60))

        engine.onNoteOn(60)
        assertEquals(setOf(60), engine.pendingPitches)
        engine.onNoteOn(60)

        assertEquals(emptySet<Int>(), engine.pendingPitches)
    }
}
