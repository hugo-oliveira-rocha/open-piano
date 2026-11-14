package com.openpiano.notation.layout

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.TimeSignature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SHARP = '\uE262'
private const val FLAT = '\uE260'
private const val NATURAL = '\uE261'
private const val DOT = '\uE1E7'
private const val TUPLET_THREE = '\uE883'
private const val WHOLE_REST = '\uE4E3'
private const val HALF_REST = '\uE4E4'
private const val QUARTER_REST = '\uE4E5'
private const val HALF_NOTEHEAD = '\uE0A3'
private const val BLACK_NOTEHEAD = '\uE0A4'
private val FLAGS = '\uE240'..'\uE245'
private val TIME_DIGITS = '\uE080'..'\uE089'

class EngraverNotationTest {
    private fun systemOf(vararg notes: NoteSpec, measureCount: Int = 1, time: TimeSignature = TimeSignature(4, 4), key: Int = 0) =
        engraveSingleLine(scoreOf(notes.toList(), measureCount, time, KeySignature(key))).systems.single()

    // --- Vertical position ---

    @Test
    fun trebleNotesSitOnTheirStaffPositions() {
        val system = systemOf(note(Step.E, 4, 0), note(Step.B, 4, 480), note(Step.C, 4, 960))

        assertEquals(system.trebleTop + 4f, system.headY(0), 1e-4f) // E4 on the bottom line
        assertEquals(system.trebleTop + 2f, system.headY(1), 1e-4f) // B4 on the middle line
        assertEquals(system.trebleTop + 5f, system.headY(2), 1e-4f) // C4 one ledger line below
    }

    @Test
    fun bassNotesSitOnTheirStaffPositions() {
        val system = systemOf(
            note(Step.G, 2, 0, hand = Hand.LEFT),
            note(Step.C, 4, 480, hand = Hand.LEFT),
        )

        assertEquals(system.bassTop + 4f, system.headY(0), 1e-4f) // G2 on the bottom line
        assertEquals(system.bassTop - 1f, system.headY(1), 1e-4f) // middle C one ledger line above
    }

    @Test
    fun ledgerLinesCoverEveryLineBetweenTheStaffAndTheNote() {
        val middleC = systemOf(note(Step.C, 4, 0))
        val lowA = systemOf(note(Step.A, 3, 0))
        val highC = systemOf(note(Step.C, 6, 0))
        val bassMiddleC = systemOf(note(Step.C, 4, 0, hand = Hand.LEFT))
        val inSpace = systemOf(note(Step.D, 4, 0))

        assertEquals(listOf(middleC.trebleTop + 5f), middleC.ledgerYs(Hand.RIGHT))
        assertEquals(setOf(5f, 6f), lowA.ledgerYs(Hand.RIGHT).map { it - lowA.trebleTop }.toSet())
        assertEquals(setOf(-1f, -2f), highC.ledgerYs(Hand.RIGHT).map { it - highC.trebleTop }.toSet())
        assertEquals(listOf(bassMiddleC.bassTop - 1f), bassMiddleC.ledgerYs(Hand.LEFT))
        assertTrue(inSpace.ledgerYs(Hand.RIGHT).isEmpty())
    }

    // --- Key and time signature ---

    @Test
    fun keySignatureGlyphCountIsTheNumberOfAccidentalsPerStaff() {
        val expected = mapOf(0 to 0, 1 to 2, 2 to 4, 7 to 14)
        for ((fifths, count) in expected) {
            assertEquals("sharps for $fifths", count, systemOf(note(Step.C, 5, 0), key = fifths).countHeaderGlyphs(SHARP))
        }
        assertEquals(6, systemOf(note(Step.C, 5, 0), key = -3).countHeaderGlyphs(FLAT))
        assertEquals(14, systemOf(note(Step.C, 5, 0), key = -7).countHeaderGlyphs(FLAT))
    }

    @Test
    fun sharpKeySignatureStartsWithFSharpOnTheTopLineOfTreble() {
        val system = systemOf(note(Step.C, 5, 0), key = 1)

        val sharpYs = system.glyphs.chars.indices.filter { system.glyphs.chars[it] == SHARP }.map { system.glyphs.y[it] }
        assertEquals(setOf(system.trebleTop, system.bassTop + 1f), sharpYs.toSet())
    }

    @Test
    fun keyChangeIsShownAtTheMeasureWhereItOccurs() {
        val score = scoreOf(listOf(note(Step.C, 5, 0)), measureCount = 3).withMeasure(2) { it.copy(key = KeySignature(2)) }
        val system = engraveSingleLine(score).systems.single()

        val keyXs = system.glyphs.chars.indices.filter { system.glyphs.chars[it] == SHARP && system.glyphs.hand[it] < 0 }
            .map { system.glyphs.x[it] }
        assertEquals(4, keyXs.size)
        assertTrue(keyXs.all { it > system.measureX[2] })
    }

    @Test
    fun timeSignatureIsShownAtTheStartAndAtChanges() {
        val unchanged = systemOf(note(Step.C, 5, 0), measureCount = 3)
        val changed = engraveSingleLine(
            scoreOf(listOf(note(Step.C, 5, 0)), measureCount = 3).withMeasure(2) { it.copy(time = TimeSignature(3, 4), lengthTicks = 1440) },
        ).systems.single()
        val compound = systemOf(note(Step.C, 5, 0), time = TimeSignature(12, 8))

        assertEquals(4, unchanged.glyphs.chars.count { it in TIME_DIGITS }) // two digits per staff
        assertEquals(8, changed.glyphs.chars.count { it in TIME_DIGITS })
        assertEquals(6, compound.glyphs.chars.count { it in TIME_DIGITS }) // "12" over "8" on both staves
    }

    @Test
    fun clefAndKeyRepeatAtTheStartOfEverySystem() {
        val engraved = engraveWrapped(scoreOf(List(8) { note(Step.C, 5, it * 1920) }, measureCount = 8, key = KeySignature(2)), 40f)

        assertTrue(engraved.systems.size > 1)
        engraved.systems.forEach {
            assertEquals(1, it.countHeaderGlyphs('\uE050'))
            assertEquals(1, it.countHeaderGlyphs('\uE062'))
            assertEquals(4, it.countHeaderGlyphs(SHARP))
        }
        assertEquals(4, engraved.systems.first().glyphs.chars.count { it in TIME_DIGITS })
        assertEquals(0, engraved.systems.last().glyphs.chars.count { it in TIME_DIGITS })
    }

    // --- Accidentals ---

    @Test
    fun sharpIsShownOncePerMeasureAndAgainInTheNextMeasure() {
        val system = systemOf(
            note(Step.F, 4, 0, alter = 1),
            note(Step.F, 4, 480, alter = 1),
            note(Step.F, 4, 1920, alter = 1),
            measureCount = 2,
        )

        assertEquals(2, system.countNoteGlyphs(SHARP))
    }

    @Test
    fun naturalCancelsAnEarlierSharpOnTheSameStepAndOctave() {
        val system = systemOf(
            note(Step.F, 4, 0, alter = 1),
            note(Step.F, 4, 480),
            note(Step.F, 5, 960),
        )

        assertEquals(1, system.countNoteGlyphs(SHARP))
        assertEquals(1, system.countNoteGlyphs(NATURAL)) // F4 cancels the sharp; F5 is a different octave
    }

    @Test
    fun tiedContinuationShowsNoAccidentalButLaterNotesStillDo() {
        val tied = listOf(note(Step.F, 4, 1440, alter = 1, tieStart = true), note(Step.F, 4, 1920, alter = 1, tieStop = true))
        val alone = systemOf(*tied.toTypedArray(), measureCount = 2)
        val withLater = systemOf(*(tied + note(Step.F, 4, 2400, alter = 1)).toTypedArray(), measureCount = 2)

        assertEquals(1, alone.countNoteGlyphs(SHARP)) // the first note only
        assertEquals(2, withLater.countNoteGlyphs(SHARP)) // the later F sharp is printed as if the tied note were absent
    }

    @Test
    fun tiedContinuationReservesNoRoomForAnAccidental() {
        val tied = systemOf(
            note(Step.F, 4, 1440, alter = 1, tieStart = true),
            note(Step.F, 4, 1920, alter = 1, tieStop = true),
            measureCount = 2,
        )
        val plain = systemOf(note(Step.F, 4, 1440), note(Step.F, 4, 1920), measureCount = 2)

        assertEquals(plain.headX(1) - plain.measureX[1], tied.headX(1) - tied.measureX[1], 1e-4f)
    }

    @Test
    fun notesInTheKeySignatureGetNoAccidental() {
        val inKey = systemOf(note(Step.F, 4, 0, alter = 1), key = 1)
        val cancelled = systemOf(note(Step.F, 4, 0), key = 1)

        assertEquals(0, inKey.countNoteGlyphs(SHARP))
        assertEquals(1, cancelled.countNoteGlyphs(NATURAL))
    }

    @Test
    fun accidentalsOfAChordDoNotShareAColumnWhenTheyWouldCollide() {
        val system = systemOf(
            note(Step.C, 4, 0, alter = 1),
            note(Step.E, 4, 0, alter = 1),
            note(Step.G, 4, 0, alter = 1),
        )

        val xs = system.glyphs.chars.indices.filter { system.glyphs.chars[it] == SHARP }
            .map { system.glyphs.x[it] }
        assertEquals(3, xs.size)
        assertTrue("accidentals are staggered", xs.distinct().size >= 2)
        assertTrue(xs.all { it < system.headX(0) })
    }

    // --- Chords and stems ---

    @Test
    fun chordNotesASecondApartSitOnOppositeSidesOfTheStem() {
        val up = systemOf(note(Step.C, 4, 0), note(Step.D, 4, 0))
        val down = systemOf(note(Step.B, 4, 0), note(Step.C, 5, 0))

        assertEquals(1.18f, up.headX(1) - up.headX(0), 1e-3f)
        assertTrue(down.headX(0) < down.headX(1))
        assertEquals(1, up.stemIndices().size)
        assertEquals(1, down.stemIndices().size)
    }

    @Test
    fun singleVoiceStemFollowsTheAveragePositionAgainstTheMiddleLine() {
        val system = systemOf(note(Step.E, 4, 0), note(Step.B, 4, 480), note(Step.D, 5, 960), note(Step.A, 5, 1440))

        assertEquals(-1, system.stemDirection(0))
        assertEquals(1, system.stemDirection(1))
        assertEquals(1, system.stemDirection(2))
        assertEquals(1, system.stemDirection(3))
    }

    @Test
    fun twoVoicesStemUpForTheLowestNumberedVoiceAndDownForTheOther() {
        val system = systemOf(
            note(Step.C, 5, 0, voice = 1), // would stem down on its own
            note(Step.E, 4, 0, voice = 2), // would stem up on its own
        )

        assertEquals(-1, system.stemDirection(1))
        assertEquals(1, system.stemDirection(0))
    }

    @Test
    fun wholeNotesHaveNoStem() {
        val system = systemOf(note(Step.C, 5, 0, duration = 1920))

        assertNull(system.stemDirection(0))
        assertEquals(1, system.glyphs.chars.count { it == '\uE0A2' })
    }

    // --- Beams and flags ---

    @Test
    fun fourEighthsInTwoFourFormTwoBeamsOfTwo() {
        val system = systemOf(
            *Array(4) { note(Step.C, 5, it * 240, duration = 240) },
            measureCount = 1,
            time = TimeSignature(2, 4),
        )

        val beams = system.beamIndices()
        assertEquals(2, beams.size)
        beams.forEach { assertTrue(system.lines.x2[it] > system.lines.x1[it]) }
        assertEquals(0, system.countNoteGlyphsIn(FLAGS))
        assertEquals(4, system.stemIndices().size)
    }

    @Test
    fun sixteenthsGetASecondaryBeam() {
        val system = systemOf(*Array(4) { note(Step.C, 5, it * 120, duration = 120) })

        val beams = system.beamIndices()
        assertEquals(2, beams.size)
        assertTrue(system.lines.y1[beams[0]] != system.lines.y1[beams[1]])
        assertEquals(system.lines.x1[beams[0]], system.lines.x1[beams[1]], 1e-4f)
    }

    @Test
    fun noBeamCrossesARest() {
        val system = systemOf(note(Step.C, 5, 0, duration = 240), note(Step.C, 5, 360, duration = 120))

        assertTrue(system.beamIndices().isEmpty())
        assertEquals(2, system.countNoteGlyphsIn(FLAGS))
    }

    @Test
    fun sixEightGroupsEighthsInThrees() {
        val system = systemOf(
            *Array(6) { note(Step.C, 5, it * 240, duration = 240) },
            time = TimeSignature(6, 8),
        )

        val beams = system.beamIndices().sortedBy { system.lines.x1[it] }
        assertEquals(2, beams.size)
        val stems = system.stemIndices().map { system.lines.x1[it] }.sorted()
        assertEquals(6, stems.size)
        assertEquals(stems[0], system.lines.x1[beams[0]] + 0.06f, 1e-3f)
        assertEquals(stems[2], system.lines.x2[beams[0]] - 0.06f, 1e-3f)
        assertEquals(stems[3], system.lines.x1[beams[1]] + 0.06f, 1e-3f)
        assertEquals(stems[5], system.lines.x2[beams[1]] - 0.06f, 1e-3f)
    }

    @Test
    fun isolatedEighthGetsAFlagInsteadOfABeam() {
        val system = systemOf(note(Step.C, 5, 0, duration = 240), note(Step.C, 5, 960))

        assertEquals(1, system.countNoteGlyphsIn(FLAGS))
        assertTrue(system.beamIndices().isEmpty())
    }

    @Test
    fun allStemsOfABeamGroupShareADirectionAndTip() {
        val system = systemOf(note(Step.C, 4, 0, duration = 240), note(Step.A, 5, 240, duration = 240))

        val directions = listOf(system.stemDirection(0), system.stemDirection(1))
        assertEquals(1, directions.distinct().size)
        val tips = system.stemIndices().map { system.lines.y2[it] }
        assertEquals(tips[0], tips[1], 1e-4f)
    }

    // --- Rests ---

    @Test
    fun gapsAreFilledWithBeatAlignedRestsAndEmptyStavesGetAWholeMeasureRest() {
        val system = systemOf(note(Step.C, 5, 0))

        assertEquals(1, system.countNoteGlyphs(QUARTER_REST)) // beat 2
        assertEquals(1, system.countNoteGlyphs(HALF_REST)) // beats 3-4
        assertEquals(1, system.countNoteGlyphs(WHOLE_REST)) // the empty bass staff
        val wholeRest = system.glyphs.chars.indexOf(WHOLE_REST)
        assertEquals(Hand.LEFT.ordinal, system.glyphs.hand[wholeRest])
        val centre = system.glyphs.x[wholeRest] + Metrics.REST_WIDTH / 2
        assertTrue(centre > system.measureX[0] && centre < system.measureX[1])
    }

    @Test
    fun noRestIsDrawnWhileAnotherNoteOfTheSameVoiceStillSounds() {
        val system = systemOf(
            note(Step.C, 5, 0, duration = 960),
            note(Step.E, 5, 240, duration = 240),
            note(Step.G, 5, 480, duration = 120),
        )

        assertEquals(1, system.countNoteGlyphs(HALF_REST)) // only from 960 on
        assertEquals(0, system.countNoteGlyphs(QUARTER_REST))
    }

    @Test
    fun voicesOfOneStaffGetTheirOwnRests() {
        val system = systemOf(
            note(Step.C, 5, 0, duration = 1920, voice = 1),
            note(Step.E, 4, 0, duration = 960, voice = 2),
        )

        assertEquals(1, system.countNoteGlyphs(HALF_REST)) // voice 2 only
        assertEquals(1, system.countNoteGlyphs(WHOLE_REST)) // the empty bass staff
    }

    // --- Dots, triplets, odd durations ---

    @Test
    fun dotsAreDrawnForDottedAndDoubleDottedNotes() {
        assertEquals(1, systemOf(note(Step.C, 5, 0, duration = 720)).countNoteGlyphs(DOT))
        assertEquals(2, systemOf(note(Step.C, 5, 0, duration = 840)).countNoteGlyphs(DOT))
        assertEquals(0, systemOf(note(Step.C, 5, 0, duration = 480)).countNoteGlyphs(DOT))
    }

    @Test
    fun dotOnALineMovesIntoTheSpaceAbove() {
        val onLine = systemOf(note(Step.G, 4, 0, duration = 720)) // second line
        val inSpace = systemOf(note(Step.A, 4, 0, duration = 720))

        val lineDot = onLine.glyphs.y[onLine.glyphs.chars.indexOf(DOT)]
        val spaceDot = inSpace.glyphs.y[inSpace.glyphs.chars.indexOf(DOT)]
        assertEquals(onLine.headY(0) - 0.5f, lineDot, 1e-4f)
        assertEquals(inSpace.headY(0), spaceDot, 1e-4f)
    }

    @Test
    fun eighthTripletsAreBeamedWithOneThree() {
        val system = systemOf(*Array(3) { note(Step.C, 5, it * 160, duration = 160) })

        assertEquals(1, system.countNoteGlyphs(TUPLET_THREE))
        assertEquals(1, system.beamIndices().size)
    }

    @Test
    fun quarterTripletsGetAThreeEach() {
        val system = systemOf(*Array(3) { note(Step.C, 5, it * 320, duration = 320) })

        assertEquals(3, system.countNoteGlyphs(TUPLET_THREE))
    }

    @Test
    fun nonNotatableDurationsUseTheLargestNotatableValueNotLongerThanTheNote() {
        val sixHundred = systemOf(note(Step.C, 5, 0, duration = 600))
        val thousand = systemOf(note(Step.C, 5, 0, duration = 1000))

        assertEquals(1, sixHundred.countNoteGlyphs(BLACK_NOTEHEAD))
        assertEquals(0, sixHundred.countNoteGlyphs(DOT))
        assertEquals(1, thousand.countNoteGlyphs(HALF_NOTEHEAD))
    }

    // --- Ties ---

    private val tiedNotes = listOf(
        note(Step.C, 5, 1440, tieStart = true),
        note(Step.C, 5, 1920, tieStop = true),
    )

    @Test
    fun tieInsideASystemIsOneCurveBetweenTheNoteheads() {
        val system = engraveWrapped(scoreOf(tiedNotes, measureCount = 2), 200f).systems.single()

        assertEquals(1, system.ties.size)
        assertTrue(system.ties.x1[0] > system.headX(0))
        assertTrue(system.ties.x2[0] < system.headX(1))
    }

    @Test
    fun tieAcrossASystemBreakIsSplitIntoTwoPartialTies() {
        val engraved = engraveWrapped(scoreOf(tiedNotes, measureCount = 2), 20f)

        assertEquals(2, engraved.systems.size)
        val (first, second) = engraved.systems
        assertEquals(1, first.ties.size)
        assertEquals(1, second.ties.size)
        assertTrue(first.ties.x1[0] > first.headX(0))
        assertTrue(first.ties.x2[0] <= first.measureX.last())
        assertTrue(second.ties.x2[0] < second.headX(1))
        assertTrue(second.ties.x1[0] < second.headX(1))
    }

    @Test
    fun tieCurvesAwayFromTheStem() {
        val stemUp = engraveWrapped(scoreOf(listOf(note(Step.C, 4, 1440, tieStart = true), note(Step.C, 4, 1920, tieStop = true)), 2), 200f)
        val stemDown = engraveWrapped(scoreOf(listOf(note(Step.A, 5, 1440, tieStart = true), note(Step.A, 5, 1920, tieStop = true)), 2), 200f)

        assertTrue(stemUp.systems.single().ties.bulge[0] > 0f)
        assertTrue(stemDown.systems.single().ties.bulge[0] < 0f)
    }

    @Test
    fun onlyNotesOfTheSamePitchAndHandAreTied() {
        val notes = listOf(
            note(Step.C, 5, 0, tieStart = true),
            note(Step.D, 5, 480),
            note(Step.C, 3, 480, hand = Hand.LEFT, tieStop = true),
            note(Step.C, 5, 960, tieStop = true),
        )
        val system = engraveSingleLine(scoreOf(notes)).systems.single()

        assertEquals(1, system.ties.size)
        assertEquals(Hand.RIGHT.ordinal, system.ties.hand[0])
    }

    @Test
    fun tieChainsLinkEachNoteToTheNext() {
        val notes = listOf(
            note(Step.C, 5, 0, duration = 960, tieStart = true),
            note(Step.C, 5, 960, duration = 480, tieStart = true, tieStop = true),
            note(Step.C, 5, 1440, duration = 480, tieStop = true),
        )

        assertEquals(2, engraveSingleLine(scoreOf(notes)).systems.single().ties.size)
    }

    @Test
    fun finalBarlineIsThickAndTheSystemEndsRightAfterIt() {
        val system = engraveSingleLine(scoreOf(listOf(note(Step.C, 5, 0)))).systems.single()

        val thick = (0 until system.lines.size).filter { system.lines.thickness[it] == 0.5f }
        assertEquals(1, thick.size)
        assertTrue(system.lines.x1[thick.single()] < system.measureX.last())
        assertTrue(system.width - system.measureX.last() < 1f)
    }
}
