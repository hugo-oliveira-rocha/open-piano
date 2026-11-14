package com.openpiano.domain.eval

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.Score
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChordTimelineTest {
    private fun build(
        score: Score,
        hands: HandSelection = HandSelection.BOTH,
        startTick: Int = 0,
        endTick: Int = Int.MAX_VALUE,
    ) = ChordTimeline.build(score, hands, startTick, endTick)

    private fun ChordTimeline.pitchesPerChord() = chords.map { chord -> chord.notes.map { it.pitch } }

    @Test
    fun notes_areGroupedByOnsetAscendingWithPitchesAscending() {
        val timeline = build(scoreOf(NoteSpec(67, 480), NoteSpec(64, 0), NoteSpec(60, 0)))

        assertEquals(listOf(0, 480), timeline.chords.map { it.tick })
        assertEquals(listOf(listOf(60, 64), listOf(67)), timeline.pitchesPerChord())
        assertEquals(listOf(0), timeline.chords[0].notes[0].noteIds.toList())
        assertEquals(listOf(1), timeline.chords[0].notes[1].noteIds.toList())
        assertEquals(listOf(2), timeline.chords[1].notes[0].noteIds.toList())
    }

    @Test
    fun noteCount_countsKeyPresses() {
        val timeline = build(scoreOf(NoteSpec(60, 0), NoteSpec(64, 0), NoteSpec(67, 480)))

        assertEquals(3, timeline.noteCount)
    }

    @Test
    fun handSelection_filtersNotes() {
        val score = scoreOf(
            NoteSpec(60, 0, hand = Hand.RIGHT),
            NoteSpec(48, 0, hand = Hand.LEFT),
            NoteSpec(62, 480, hand = Hand.RIGHT),
        )

        assertEquals(listOf(listOf(48, 60), listOf(62)), build(score, HandSelection.BOTH).pitchesPerChord())
        assertEquals(listOf(listOf(60), listOf(62)), build(score, HandSelection.RIGHT).pitchesPerChord())
        assertEquals(listOf(listOf(48)), build(score, HandSelection.LEFT).pitchesPerChord())
    }

    @Test
    fun range_isHalfOpen() {
        val score = scoreOf(NoteSpec(60, 0), NoteSpec(62, 480), NoteSpec(64, 960))

        val timeline = build(score, startTick = 480, endTick = 960)

        assertEquals(listOf(480), timeline.chords.map { it.tick })
    }

    @Test
    fun twoNoteTie_colorsBothNotesOfTheChain() {
        val score = scoreOf(NoteSpec(60, 0, tieStart = true), NoteSpec(60, 480, tieStop = true))

        val timeline = build(score)

        assertEquals(1, timeline.noteCount)
        assertEquals(listOf(0, 1), timeline.chords.single().notes.single().noteIds.toList())
    }

    @Test
    fun threeNoteTieAcrossMeasures_followsTheWholeChain() {
        val score = scoreOf(
            NoteSpec(60, 1440, tieStart = true),
            NoteSpec(60, 1920, tieStart = true, tieStop = true),
            NoteSpec(60, 2400, tieStop = true),
        )

        val timeline = build(score)

        assertEquals(1, timeline.noteCount)
        assertEquals(listOf(0, 1, 2), timeline.chords.single().notes.single().noteIds.toList())
    }

    @Test
    fun tieChain_includesContinuationsBeyondEndTick() {
        val score = scoreOf(NoteSpec(60, 0, tieStart = true), NoteSpec(60, 480, tieStop = true))

        val timeline = build(score, endTick = 480)

        assertEquals(listOf(0, 1), timeline.chords.single().notes.single().noteIds.toList())
    }

    @Test
    fun tieStop_isNeverExpectedWhenItsChainStartsBeforeTheRange() {
        val score = scoreOf(NoteSpec(60, 0, tieStart = true), NoteSpec(60, 480, tieStop = true))

        assertTrue(build(score, startTick = 480).chords.isEmpty())
    }

    @Test
    fun tie_doesNotJoinNotesOfAnotherHandOrGap() {
        val score = scoreOf(
            NoteSpec(60, 0, tieStart = true, hand = Hand.RIGHT),
            NoteSpec(60, 480, tieStop = true, hand = Hand.LEFT),
            NoteSpec(62, 0, tieStart = true),
            NoteSpec(62, 600, tieStop = true),
        )

        val timeline = build(score, HandSelection.RIGHT)

        assertEquals(listOf(listOf(60, 62)), timeline.pitchesPerChord())
        assertEquals(listOf(listOf(0), listOf(1)), timeline.chords.single().notes.map { it.noteIds.toList() })
    }

    @Test
    fun samePitchAndOnsetInTwoVoices_isOneKeyPressWithBothIds() {
        val score = scoreOf(NoteSpec(60, 0, voice = 1), NoteSpec(60, 0, voice = 2))

        val timeline = build(score)

        assertEquals(1, timeline.noteCount)
        assertEquals(listOf(0, 1), timeline.chords.single().notes.single().noteIds.toList())
    }

    @Test
    fun samePitchAndOnsetInBothHands_isOneKeyPressWithBothIds() {
        val score = scoreOf(NoteSpec(60, 0, hand = Hand.RIGHT), NoteSpec(60, 0, hand = Hand.LEFT))

        val timeline = build(score)

        assertEquals(1, timeline.noteCount)
        assertEquals(listOf(0, 1), timeline.chords.single().notes.single().noteIds.toList())
    }
}
