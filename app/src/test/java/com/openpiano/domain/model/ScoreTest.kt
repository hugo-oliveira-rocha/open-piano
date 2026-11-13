package com.openpiano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ScoreTest {
    private val time = TimeSignature(4, 4)
    private val key = KeySignature(0)

    private fun note(id: Int, pitch: Int, startTick: Int) = NoteEvent(
        id = id,
        pitch = pitch,
        spelling = Spelling.fromMidi(pitch, key),
        startTick = startTick,
        durationTicks = PPQ,
        hand = Hand.RIGHT,
        voice = 1,
    )

    private fun measure(index: Int, startTick: Int, lengthTicks: Int, notes: List<NoteEvent>) =
        Measure(index, startTick, lengthTicks, time, key, notes)

    // A one-beat pickup measure followed by two full 4/4 measures.
    private val score = Score(
        title = "Test",
        measures = listOf(
            measure(0, 0, 480, listOf(note(0, 67, 0))),
            measure(1, 480, 1920, listOf(note(1, 60, 480), note(2, 64, 480), note(3, 62, 960))),
            measure(2, 2400, 1920, emptyList()),
        ),
        tempoMap = TempoMap(emptyList()),
    )

    @Test
    fun totalTicks_isEndOfLastMeasure() {
        assertEquals(4320, score.totalTicks)
    }

    @Test
    fun totalTicks_isZeroWithoutMeasures() {
        assertEquals(0, Score("Empty", emptyList(), TempoMap(emptyList())).totalTicks)
    }

    @Test
    fun notes_areFlattenedWithIdEqualToIndex() {
        assertEquals(listOf(0, 1, 2, 3), score.notes.map { it.id })
        assertEquals(listOf(67, 60, 64, 62), score.notes.map { it.pitch })
    }

    @Test(expected = IllegalArgumentException::class)
    fun init_rejectsNoteIdsThatAreNotDenseAndInOrder() {
        Score(
            title = "Bad ids",
            measures = listOf(measure(0, 0, 1920, listOf(note(0, 60, 0), note(2, 64, 480)))),
            tempoMap = TempoMap(emptyList()),
        )
    }

    @Test
    fun measureAt_returnsContainingMeasure() {
        assertEquals(0, score.measureAt(0).index)
        assertEquals(0, score.measureAt(479).index)
        assertEquals(1, score.measureAt(1000).index)
    }

    @Test
    fun measureAt_boundaryTickBelongsToNextMeasure() {
        assertEquals(1, score.measureAt(480).index)
        assertEquals(2, score.measureAt(2400).index)
    }

    @Test
    fun measureAt_clampsOutsideScore() {
        assertEquals(0, score.measureAt(-100).index)
        assertEquals(2, score.measureAt(10_000).index)
    }
}
