package com.openpiano.notation.layout

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.OctaveShift
import com.openpiano.domain.model.PPQ
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.StaffMarks
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngraverRobustnessTest {
    private fun assertSound(score: Score, expectedNotes: Int = score.notes.size) {
        for (layout in ScoreLayout.entries) {
            val engraved = Engraver.engrave(score, layout, 60f)
            engraved.systems.forEach { assertTrue("$layout: non-finite coordinate", it.allCoordinatesFinite()) }
            assertEquals(expectedNotes, engraved.systems.sumOf { it.noteIds.size })
        }
    }

    @Test
    fun scoreWithoutMeasuresHasNoSystems() {
        val empty = Score("Empty", emptyList(), TempoMap(emptyList()))

        for (layout in ScoreLayout.entries) {
            val engraved = Engraver.engrave(empty, layout, 60f)
            assertTrue(engraved.systems.isEmpty())
            assertEquals(0, engraved.systemIndexForTick(10.0))
            assertEquals(0, engraved.systemIndexForMeasure(3))
        }
    }

    @Test
    fun measuresWithoutNotesShowWholeMeasureRestsOnBothStaves() {
        val score = scoreOf(emptyList(), measureCount = 3)

        assertSound(score)
        val system = engraveSingleLine(score).systems.single()
        assertEquals(6, system.countNoteGlyphs('\uE4E3'))
    }

    @Test
    fun pickupMeasureIsShorterThanTheTimeSignature() {
        val time = TimeSignature(4, 4)
        val pickup = scoreOf(listOf(note(Step.G, 4, 0)), measureCount = 1)
        val score = Score(
            "Pickup",
            listOf(
                Measure(0, 0, PPQ, time, KeySignature(0), pickup.notes),
                Measure(1, PPQ, PPQ * 4, time, KeySignature(0), emptyList()),
            ),
            TempoMap(emptyList()),
        )

        assertSound(score)
        val system = engraveSingleLine(score).systems.single()
        assertEquals(PPQ * 5, system.endTick)
        assertEquals(system.headX(0), system.xAtTick(0.0), 1e-3f)
    }

    @Test
    fun veryDenseMeasuresStayFiniteAndOrdered() {
        val notes = List(64) { note(Step.C + it % 7, 4 + it % 2, it * 30, duration = 30) } +
            List(64) { note(Step.C + it % 7, 2, it * 30, duration = 30, hand = Hand.LEFT) }
        val score = scoreOf(notes)

        assertSound(score)
        val system = engraveSingleLine(score).systems.single()
        var previous = Float.NEGATIVE_INFINITY
        for (tick in 0 until 1920 step 30) {
            val x = system.xAtTick(tick.toDouble())
            assertTrue(x >= previous)
            previous = x
        }
    }

    @Test
    fun extremePitchesGetManyLedgerLinesWithoutBreakingTheLayout() {
        val score = scoreOf(
            listOf(
                note(Step.C, 8, 0),
                note(Step.C, 0, 480, hand = Hand.RIGHT),
                note(Step.C, 8, 960, hand = Hand.LEFT),
                note(Step.C, 0, 1440, hand = Hand.LEFT),
            ),
        )
            // Shifts of the file's own, after the last note, keep every note written where it sounds.
            .copy(staffMarks = StaffMarks(emptyList(), Hand.entries.map { OctaveShift(PPQ * 4, PPQ * 5, it, 1) }))

        assertSound(score)
        val system = engraveSingleLine(score).systems.single()
        assertTrue(system.ledgerYs(Hand.RIGHT).size > 20)
        assertTrue(system.height > 30f)
    }

    @Test
    fun midiStyleOverlappingNotesOfDifferentLengthsAreEngraved() {
        val notes = listOf(
            note(Step.C, 5, 0, duration = 600),
            note(Step.E, 5, 0, duration = 120),
            note(Step.G, 5, 120, duration = 840),
            note(Step.C, 3, 0, duration = 1920, hand = Hand.LEFT),
            note(Step.G, 3, 360, duration = 90, hand = Hand.LEFT),
        )

        assertSound(scoreOf(notes))
    }

    @Test
    fun notesLongerThanTheirMeasureAreClamped() {
        val score = scoreOf(listOf(note(Step.C, 5, 1440, duration = 4000)))

        assertSound(score)
    }

    @Test
    fun unusualWidthsDoNotProduceInvalidSystems() {
        val score = scoreOf(List(8) { note(Step.C, 5, it * PPQ) }, measureCount = 2)

        for (width in listOf(Float.NaN, Float.POSITIVE_INFINITY, -5f, 0f, 1f)) {
            val engraved = Engraver.engrave(score, ScoreLayout.WRAPPED, width)
            engraved.systems.forEach { assertTrue("width $width", it.allCoordinatesFinite()) }
            assertEquals(listOf(0, 1), engraved.systems.flatMap { it.firstMeasure until it.endMeasure })
        }
    }

    @Test
    fun allCompoundAndSimpleMetersEngrave() {
        for (time in listOf(TimeSignature(2, 2), TimeSignature(3, 8), TimeSignature(6, 8), TimeSignature(9, 8), TimeSignature(12, 8), TimeSignature(5, 4))) {
            val notes = List(time.beats) { note(Step.D, 5, it * time.ticksPerBeat, duration = time.ticksPerBeat / 2) }

            assertSound(scoreOf(notes, measureCount = 2, time = time))
        }
    }
}
