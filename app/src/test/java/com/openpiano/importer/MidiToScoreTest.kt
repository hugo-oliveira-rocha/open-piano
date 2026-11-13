package com.openpiano.importer

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.TimeSignature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MidiToScoreTest {
    private data class N(
        val pitch: Int,
        val start: Int,
        val duration: Int,
        val hand: Hand,
        val tieStart: Boolean = false,
        val tieStop: Boolean = false,
    )

    private fun NoteEvent.summary() = N(pitch, startTick, durationTicks, hand, tieStart, tieStop)

    private fun on(tick: Int, pitch: Int, channel: Int = 0) = MidiEvent.NoteOn(tick, channel, pitch, 64)

    private fun off(tick: Int, pitch: Int, channel: Int = 0) = MidiEvent.NoteOff(tick, channel, pitch)

    /** One note as a NoteOn / NoteOff pair. */
    private fun note(start: Int, end: Int, pitch: Int, channel: Int = 0) = listOf(on(start, pitch, channel), off(end, pitch, channel))

    private fun convert(vararg tracks: List<MidiEvent>, ticksPerQuarter: Int = 480) =
        MidiToScore.convert(MidiFile(1, ticksPerQuarter, tracks.toList()), "Fallback")

    @Test
    fun otherResolutions_areRescaledToPpq480() {
        val score = convert(note(0, 96, 60) + note(384, 480, 62), ticksPerQuarter = 96)

        assertEquals(
            listOf(N(60, 0, 480, Hand.RIGHT), N(62, 1920, 480, Hand.RIGHT)),
            score.notes.map { it.summary() },
        )
        assertEquals(2, score.measures.size)
        assertEquals(listOf(1, 1), score.measures.map { it.notes.size })
    }

    @Test
    fun notes_areQuantisedToSixteenthGrid() {
        val score = convert(note(70, 500, 60))

        assertEquals(listOf(N(60, 120, 360, Hand.RIGHT)), score.notes.map { it.summary() })
    }

    @Test
    fun veryShortNotes_getMinimumDuration() {
        val score = convert(note(0, 10, 60))

        assertEquals(120, score.notes.single().durationTicks)
    }

    @Test
    fun unclosedNotes_endAtTheEndOfTheTrack() {
        val score = convert(listOf(on(0, 60), on(480, 62)))

        assertEquals(listOf(480, 120), score.notes.map { it.durationTicks })
    }

    @Test
    fun duplicatesWithSamePitchAndQuantisedStart_areDropped() {
        val score = convert(note(0, 480, 60) + note(10, 480, 60) + note(0, 480, 64))

        assertEquals(listOf(60, 64), score.notes.map { it.pitch })
    }

    @Test
    fun twoNoteTracks_areAssignedByMeanPitch() {
        val low = note(0, 480, 48) + note(480, 960, 52)
        val high = note(0, 480, 72) + note(480, 960, 76)
        val conductor = listOf<MidiEvent>(MidiEvent.Tempo(0, 500_000))

        val score = convert(conductor, low, high)

        assertEquals(
            listOf(
                N(48, 0, 480, Hand.LEFT),
                N(72, 0, 480, Hand.RIGHT),
                N(52, 480, 480, Hand.LEFT),
                N(76, 480, 480, Hand.RIGHT),
            ),
            score.notes.map { it.summary() },
        )
    }

    @Test
    fun twoNoteTracks_higherTrackIsRightRegardlessOfOrder() {
        val low = note(0, 480, 40)
        val high = note(0, 480, 80)

        assertEquals(listOf(Hand.LEFT, Hand.RIGHT), convert(low, high).notes.map { it.hand })
        assertEquals(listOf(Hand.LEFT, Hand.RIGHT), convert(high, low).notes.map { it.hand })
    }

    @Test
    fun singleTrack_isSplitAtMiddleC() {
        val score = convert(note(0, 480, 59) + note(480, 960, 60) + note(960, 1440, 72))

        assertEquals(listOf(Hand.LEFT, Hand.RIGHT, Hand.RIGHT), score.notes.map { it.hand })
    }

    @Test
    fun moreThanTwoNoteTracks_areMergedAndSplitAtMiddleC() {
        val score = convert(note(0, 480, 50), note(0, 480, 62), note(0, 480, 74))

        assertEquals(listOf(Hand.LEFT, Hand.RIGHT, Hand.RIGHT), score.notes.map { it.hand })
    }

    @Test
    fun noteCrossingABarline_isSplitIntoTiedNotes() {
        val score = convert(note(1440, 2400, 60))

        assertEquals(
            listOf(
                N(60, 1440, 480, Hand.RIGHT, tieStart = true),
                N(60, 1920, 480, Hand.RIGHT, tieStop = true),
            ),
            score.notes.map { it.summary() },
        )
        assertEquals(listOf(1, 1), score.measures.map { it.notes.size })
    }

    @Test
    fun noteEndingOnABarline_isNotSplit() {
        val score = convert(note(1440, 1920, 60))

        assertEquals(listOf(N(60, 1440, 480, Hand.RIGHT)), score.notes.map { it.summary() })
        assertEquals(1, score.measures.size)
    }

    @Test
    fun noteSpanningSeveralMeasures_chainsTies_andNoNoteLeavesItsMeasure() {
        val score = convert(note(0, 3960, 60))

        assertEquals(
            listOf(
                N(60, 0, 1920, Hand.RIGHT, tieStart = true),
                N(60, 1920, 1920, Hand.RIGHT, tieStart = true, tieStop = true),
                N(60, 3840, 120, Hand.RIGHT, tieStop = true),
            ),
            score.notes.map { it.summary() },
        )
        assertTrue(score.measures.all { m -> m.notes.all { it.startTick + it.durationTicks <= m.startTick + m.lengthTicks } })
    }

    @Test
    fun timeSignature_definesMeasureLengths() {
        val score = convert(listOf(MidiEvent.TimeSig(0, 3, 4)) + note(0, 3000, 60))

        assertEquals(listOf(0, 1440, 2880), score.measures.map { it.startTick })
        assertEquals(listOf(1440, 1440, 1440), score.measures.map { it.lengthTicks })
        assertTrue(score.measures.all { it.time == TimeSignature(3, 4) })
    }

    @Test
    fun timeSignatureChange_appliesFromItsBarline() {
        val score = convert(listOf(MidiEvent.TimeSig(1920, 3, 4)) + note(0, 3000, 60))

        assertEquals(listOf(0, 1920), score.measures.map { it.startTick })
        assertEquals(listOf(TimeSignature(4, 4), TimeSignature(3, 4)), score.measures.map { it.time })
    }

    @Test
    fun keySignature_drivesSpelling() {
        val score = convert(listOf(MidiEvent.KeySig(0, 2)) + note(0, 480, 61))

        assertEquals(2, score.measures.single().key.fifths)
        assertEquals(0, score.notes.single().spelling.step)
        assertEquals(1, score.notes.single().spelling.alter)
    }

    @Test
    fun percussionChannel_isIgnored() {
        val score = convert(note(0, 480, 36, channel = 9) + note(0, 480, 62, channel = 0))

        assertEquals(listOf(62), score.notes.map { it.pitch })
    }

    @Test
    fun fileWithoutNotes_hasOneEmptyMeasure() {
        val score = convert(note(0, 480, 36, channel = 9))

        assertEquals(0, score.notes.size)
        assertEquals(1, score.measures.size)
        assertEquals(1920, score.totalTicks)
    }

    @Test
    fun tempoEvents_buildTheTempoMap_inScoreTicks() {
        val score = convert(
            listOf(MidiEvent.Tempo(0, 500_000), MidiEvent.Tempo(96, 1_000_000)) + note(0, 96, 60),
            ticksPerQuarter = 96,
        )

        assertEquals(120.0, score.tempoMap.bpmAt(0), 0.0)
        assertEquals(120.0, score.tempoMap.bpmAt(479), 0.0)
        assertEquals(60.0, score.tempoMap.bpmAt(480), 0.0)
    }

    @Test
    fun noTempoEvents_defaultTo120() {
        assertEquals(120.0, convert(note(0, 480, 60)).tempoMap.initialBpm, 0.0)
    }

    @Test
    fun title_isFirstNonBlankTrackName_elseFallback() {
        val named = convert(
            listOf(MidiEvent.TrackName(0, "  ")),
            listOf(MidiEvent.TrackName(0, "Prelude ")) + note(0, 480, 60),
        )

        assertEquals("Prelude", named.title)
        assertEquals("Fallback", convert(note(0, 480, 60)).title)
    }

    @Test
    fun noteIds_areDenseAndSorted() {
        val score = convert(note(480, 960, 64) + note(0, 480, 67) + note(0, 480, 60))

        assertEquals(listOf(60, 67, 64), score.notes.map { it.pitch })
        assertEquals(listOf(0, 1, 2), score.notes.map { it.id })
    }
}
