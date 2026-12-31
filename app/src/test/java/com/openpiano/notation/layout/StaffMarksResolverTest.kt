package com.openpiano.notation.layout

import com.openpiano.domain.model.Clef
import com.openpiano.domain.model.ClefChange
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.OctaveShift
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.StaffMarks
import com.openpiano.domain.model.TempoMap
import org.junit.Assert.assertEquals
import org.junit.Test

class StaffMarksResolverTest {
    private val defaultClefs = listOf(ClefChange(0, Hand.RIGHT, Clef.TREBLE), ClefChange(0, Hand.LEFT, Clef.BASS))

    private fun resolve(score: Score) = StaffMarksResolver.resolve(score)

    private fun StaffMarks.clefsOf(hand: Hand) = clefs.filter { it.hand == hand }

    /** Consecutive notes of one length, each given as step to octave. */
    private fun run(
        from: Int,
        vararg pitches: Pair<Int, Int>,
        duration: Int = 480,
        hand: Hand = Hand.RIGHT,
    ) = pitches.mapIndexed { i, (step, octave) -> note(step, octave, from + i * duration, duration, hand = hand) }

    private val middle = arrayOf(Step.C to 5, Step.E to 5, Step.G to 5, Step.E to 5)

    // A6 to C7 need four and five ledger lines above the treble staff.
    private val high = arrayOf(Step.A to 6, Step.B to 6, Step.C to 7, Step.B to 6)

    @Test
    fun sustainedHighRun_getsExactlyOneOttava() {
        val score = scoreOf(run(0, *middle) + run(1920, *high) + run(3840, *middle), measureCount = 3)

        assertEquals(listOf(OctaveShift(1920, 3840, Hand.RIGHT, 1)), resolve(score).octaveShifts)
    }

    @Test
    fun loneNoteOnFourLedgerLines_getsNoShift() {
        val notes = run(0, *middle) + run(1920, Step.C to 5, Step.G to 6, Step.E to 5, Step.C to 5)

        assertEquals(emptyList<OctaveShift>(), resolve(scoreOf(notes, measureCount = 2)).octaveShifts)
    }

    @Test
    fun manyNotesOnThreeLedgerLines_getNoShift() {
        val notes = (0 until 8).flatMap { measure -> run(measure * 1920, *Array(4) { Step.E to 6 }) }

        assertEquals(emptyList<OctaveShift>(), resolve(scoreOf(notes, measureCount = 8)).octaveShifts)
    }

    @Test
    fun shiftIsNeverSwitchedUnderATie() {
        // The second voice holds a C5 over the barline while the high notes begin, so the shift cannot start with
        // them and has to cover the tied note from its beginning.
        val held = listOf(
            note(Step.C, 5, 0, 1920, voice = 2, tieStart = true),
            note(Step.C, 5, 1920, 1920, voice = 2, tieStop = true),
        )
        val melody = run(0, Step.E to 5, Step.E to 5, Step.A to 6, Step.B to 6) +
            run(1920, *high, *high, duration = 240)

        val shifts = resolve(scoreOf(held + melody, measureCount = 2)).octaveShifts

        assertEquals(listOf(OctaveShift(0, 3840, Hand.RIGHT, 1)), shifts)
    }

    @Test
    fun highLeftHand_readsTrebleFromTheStart() {
        val high = arrayOf(Step.C to 4, Step.E to 4, Step.G to 4, Step.A to 4)
        // The hand only enters in the second measure.
        val notes = (1 until 4).flatMap { run(it * 1920, *high, hand = Hand.LEFT) }

        val marks = resolve(scoreOf(notes, measureCount = 4))

        assertEquals(listOf(ClefChange(0, Hand.LEFT, Clef.TREBLE)), marks.clefsOf(Hand.LEFT))
        assertEquals(emptyList<OctaveShift>(), marks.octaveShifts)
    }

    @Test
    fun ordinaryPianoRange_keepsDefaultClefsAndNeedsNoShift() {
        val bass = arrayOf(Step.C to 3, Step.G to 3, Step.E to 3, Step.G to 3)
        val poking = arrayOf(Step.C to 4, Step.E to 4, Step.G to 4, Step.C to 4)
        val notes = run(0, *middle) + run(0, *bass, hand = Hand.LEFT) +
            run(1920, Step.C to 4, Step.D to 4, Step.A to 5, Step.G to 4) + run(1920, *poking, hand = Hand.LEFT) +
            run(3840, *middle) + run(3840, *bass, hand = Hand.LEFT)

        val marks = resolve(scoreOf(notes, measureCount = 3))

        assertEquals(defaultClefs, marks.clefs)
        assertEquals(emptyList<OctaveShift>(), marks.octaveShifts)
    }

    @Test
    fun clefChangeAfterEmptyMeasures_landsOnTheMeasureThatNeedsIt() {
        val low = arrayOf(Step.C to 2, Step.G to 2, Step.C to 3, Step.G to 2)
        val high = arrayOf(Step.C to 5, Step.E to 5, Step.G to 5, Step.E to 5)
        val notes = run(0, *low, hand = Hand.LEFT) + run(3 * 1920, *high, hand = Hand.LEFT)

        val clefs = resolve(scoreOf(notes, measureCount = 4)).clefsOf(Hand.LEFT)

        assertEquals(
            listOf(ClefChange(0, Hand.LEFT, Clef.BASS), ClefChange(3 * 1920, Hand.LEFT, Clef.TREBLE)),
            clefs,
        )
    }

    @Test
    fun clefNeverChangesAtABarlineCrossedByATie() {
        val notes = run(0, Step.C to 2, Step.G to 2, Step.C to 3, hand = Hand.LEFT) +
            note(Step.E, 4, 1440, hand = Hand.LEFT, tieStart = true) +
            note(Step.E, 4, 1920, hand = Hand.LEFT, tieStop = true) +
            run(2400, Step.G to 5, Step.A to 5, Step.G to 5, hand = Hand.LEFT)

        val clefs = resolve(scoreOf(notes, measureCount = 2)).clefsOf(Hand.LEFT)

        assertEquals(emptyList<ClefChange>(), clefs.filter { it.tick == 1920 })
    }

    @Test
    fun veryLowLeftHand_getsOttavaBassa() {
        val low = arrayOf(Step.C to 1, Step.D to 1, Step.E to 1, Step.D to 1)
        val notes = run(0, *low, hand = Hand.LEFT) + run(1920, *low, hand = Hand.LEFT)

        val marks = resolve(scoreOf(notes, measureCount = 2))

        assertEquals(listOf(ClefChange(0, Hand.LEFT, Clef.BASS)), marks.clefsOf(Hand.LEFT))
        assertEquals(listOf(OctaveShift(0, 3840, Hand.LEFT, -1)), marks.octaveShifts)
    }

    @Test
    fun marksOfTheFileWin() {
        val file = StaffMarks(
            listOf(ClefChange(0, Hand.LEFT, Clef.TREBLE)),
            listOf(OctaveShift(0, 480, Hand.RIGHT, 1)),
        )
        val notes = run(0, *high) + run(1920, *high) + run(0, Step.C to 2, Step.G to 2, hand = Hand.LEFT)

        val marks = resolve(scoreOf(notes, measureCount = 2).copy(staffMarks = file))

        assertEquals(
            listOf(ClefChange(0, Hand.RIGHT, Clef.TREBLE), ClefChange(0, Hand.LEFT, Clef.TREBLE)),
            marks.clefs,
        )
        assertEquals(file.octaveShifts, marks.octaveShifts.filter { it.hand == Hand.RIGHT })
    }

    @Test
    fun handWithoutShiftsInTheFile_getsAutomaticOnes() {
        val file = StaffMarks(emptyList(), listOf(OctaveShift(0, 480, Hand.LEFT, -1)))
        val notes = run(0, *high) + run(1920, *high)

        val marks = resolve(scoreOf(notes, measureCount = 2).copy(staffMarks = file))

        assertEquals(defaultClefs, marks.clefs)
        assertEquals(
            listOf(OctaveShift(0, 480, Hand.LEFT, -1), OctaveShift(0, 3840, Hand.RIGHT, 1)),
            marks.octaveShifts.sortedByDescending { it.hand },
        )
    }

    @Test
    fun automaticShift_stopsAtAClefChange() {
        val file = StaffMarks(listOf(ClefChange(1920, Hand.RIGHT, Clef.BASS)), emptyList())
        val notes = run(0, *high) + run(1920, *high)

        val marks = resolve(scoreOf(notes, measureCount = 2).copy(staffMarks = file))

        assertEquals(listOf(OctaveShift(0, 1920, Hand.RIGHT, 1)), marks.octaveShifts)
    }

    @Test
    fun emptyScore_hasOnlyTheDefaultClefs() {
        val marks = resolve(Score("Empty", emptyList(), TempoMap(emptyList())))

        assertEquals(StaffMarks(defaultClefs, emptyList()), marks)
    }
}
