package com.openpiano.notation.layout

import com.openpiano.domain.model.Clef
import com.openpiano.domain.model.ClefChange
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.OctaveShift
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.StaffMarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SHARP = '\uE262'
private const val G_CLEF = '\uE050'
private const val F_CLEF = '\uE062'
private const val SMALL_G_CLEF = '\uE07A'
private const val SMALL_F_CLEF = '\uE07C'
private const val SMALL_G_WIDTH = 1.76f
private const val OTTAVA = '\uE511'
private const val OTTAVA_BASSA = '\uE51C'
private const val HALF_HEAD = 0.59f

class EngraverMarksTest {
    private fun Score.marked(clefs: List<ClefChange> = emptyList(), shifts: List<OctaveShift> = emptyList()) =
        copy(staffMarks = StaffMarks(clefs, shifts))

    private fun ottava(start: Int, end: Int) = OctaveShift(start, end, Hand.RIGHT, 1)

    private fun leftTreble(tick: Int) = ClefChange(tick, Hand.LEFT, Clef.TREBLE)

    private fun quarters(count: Int, step: Int = Step.C, octave: Int = 5, hand: Hand = Hand.RIGHT, from: Int = 0) =
        List(count) { note(step, octave, from + it * 480, hand = hand) }

    private fun single(score: Score) = engraveSingleLine(score).systems.single()

    private fun EngravedSystem.glyphXs(char: Char) = glyphs.chars.indices.filter { glyphs.chars[it] == char }.map { glyphs.x[it] }

    private fun EngravedSystem.glyphY(char: Char) = glyphs.y[glyphs.chars.indexOf(char)]

    private fun EngravedSystem.bracketLines() = (0 until lines.size).filter { lines.thickness[it] == 0.14f }

    private fun EngravedSystem.hooks() = bracketLines().filter { lines.x1[it] == lines.x2[it] }

    private fun EngravedSystem.dashes() = bracketLines().filter { lines.x1[it] != lines.x2[it] }

    @Test
    fun notesUnderAnOttavaAreWrittenAnOctaveLower_andReturnAfterIt() {
        val score = scoreOf(quarters(4, octave = 6)).marked(shifts = listOf(ottava(0, 960)))

        val system = single(score)

        val written = system.trebleTop + 1.5f // C5
        assertEquals(written, system.headY(0), 1e-4f)
        assertEquals(written, system.headY(1), 1e-4f)
        assertEquals(written - 3.5f, system.headY(2), 1e-4f) // C6 where it sounds
        assertEquals(written - 3.5f, system.headY(3), 1e-4f)
    }

    @Test
    fun notesUnderAnOttavaBassaAreWrittenAnOctaveHigher() {
        val score = scoreOf(quarters(4, octave = 1, hand = Hand.LEFT))
            .marked(shifts = listOf(OctaveShift(0, 1920, Hand.LEFT, -1)))

        val system = single(score)

        assertEquals(system.bassTop + 6f, system.headY(0), 1e-4f) // written C2
        assertEquals(1, system.glyphXs(OTTAVA_BASSA).size)
        assertTrue(system.glyphY(OTTAVA_BASSA) - 1.85f >= system.bassTop + 4f + 1.5f - 1e-4f)
        system.hooks().single().let { assertTrue(system.lines.y2[it] != system.lines.y1[it]) }
    }

    @Test
    fun keySignatureFollowsTheClefOfEachStaff() {
        val notes = quarters(4, octave = 5) + quarters(4, octave = 4, hand = Hand.LEFT)
        val system = single(scoreOf(notes, key = KeySignature(1)).marked(clefs = listOf(leftTreble(0))))

        val sharpYs = system.glyphs.chars.indices.filter { system.glyphs.chars[it] == SHARP }.map { system.glyphs.y[it] }
        assertEquals(setOf(system.trebleTop, system.bassTop), sharpYs.toSet())
        assertEquals(2, system.countHeaderGlyphs(G_CLEF))
        assertEquals(0, system.countHeaderGlyphs(F_CLEF))
    }

    @Test
    fun clefChangeAtABarlineIsDrawnSmallBeforeIt() {
        val notes = quarters(8, octave = 3, hand = Hand.LEFT)
        val system = single(scoreOf(notes, measureCount = 2).marked(clefs = listOf(leftTreble(1920))))

        val x = system.glyphXs(SMALL_G_CLEF).single()
        assertTrue(x > system.headX(3) + HALF_HEAD)
        assertTrue(x + SMALL_G_WIDTH < system.measureX[1])
        assertEquals(system.bassTop + 3f, system.glyphY(SMALL_G_CLEF), 1e-4f)
    }

    @Test
    fun clefChangeAtALineBreakEndsTheOldSystemAndOpensTheNewOne() {
        val notes = quarters(8, octave = 3, hand = Hand.LEFT)
        val score = scoreOf(notes, measureCount = 2).marked(clefs = listOf(leftTreble(1920)))

        val (first, second) = engraveWrapped(score, 26f).systems

        assertEquals(1, first.countHeaderGlyphs(SMALL_G_CLEF))
        assertEquals(1, first.countHeaderGlyphs(F_CLEF))
        assertTrue(first.glyphXs(SMALL_G_CLEF).single() < first.measureX.last())
        assertEquals(0, second.countHeaderGlyphs(SMALL_G_CLEF))
        assertEquals(2, second.countHeaderGlyphs(G_CLEF))
    }

    @Test
    fun clefChangeInsideAMeasureClearsItsNeighbours() {
        val notes = quarters(2, octave = 3, hand = Hand.LEFT) +
            note(Step.F, 4, 960, alter = 1, hand = Hand.LEFT) + note(Step.G, 4, 1440, hand = Hand.LEFT)
        val system = single(scoreOf(notes).marked(clefs = listOf(leftTreble(960))))

        val x = system.glyphXs(SMALL_G_CLEF).single()
        assertTrue(x > system.headX(1) + HALF_HEAD)
        assertTrue(x + SMALL_G_WIDTH < system.glyphXs(SHARP).single())
    }

    @Test
    fun changingBackToTheBassClefUsesTheSmallBassClef_andOnlyTheLastOfAGapShows() {
        val notes = quarters(2, octave = 4, hand = Hand.LEFT)
        val clefs = listOf(leftTreble(0), ClefChange(100, Hand.LEFT, Clef.BASS), leftTreble(200), ClefChange(300, Hand.LEFT, Clef.BASS))

        val system = single(scoreOf(notes).marked(clefs = clefs))

        assertEquals(1, system.countHeaderGlyphs(SMALL_F_CLEF))
        assertEquals(0, system.countHeaderGlyphs(SMALL_G_CLEF))
    }

    @Test
    fun cursorStaysMonotonicAcrossClefChanges() {
        val notes = quarters(12, octave = 4, hand = Hand.LEFT)
        val clefs = listOf(leftTreble(960), ClefChange(1920, Hand.LEFT, Clef.BASS), leftTreble(4500))
        val score = scoreOf(notes, measureCount = 3).marked(clefs = clefs)
        val system = single(score)

        var previous = system.xAtTick(0.0)
        var tick = 0
        while (tick <= score.totalTicks) {
            val x = system.xAtTick(tick.toDouble())
            assertTrue("x at $tick", x >= previous && x - previous < 1f)
            previous = x
            tick += 10
        }
    }

    @Test
    fun measuresWithoutMarksKeepTheirGeometry() {
        val notes = quarters(12, octave = 3, hand = Hand.LEFT)
        val plain = single(scoreOf(notes, measureCount = 3).marked())
        val changed = single(scoreOf(notes, measureCount = 3).marked(clefs = listOf(leftTreble(2 * 1920))))

        assertEquals(plain.measureX[1], changed.measureX[1], 0f)
        for (id in 0 until 4) assertEquals(plain.headX(id), changed.headX(id), 0f)
    }

    @Test
    fun accidentalIsRepeatedWhenAShiftMovesTheNote() {
        val notes = List(2) { note(Step.F, 5, it * 480, alter = 1) }

        assertEquals(1, single(scoreOf(notes).marked()).countNoteGlyphs(SHARP))
        assertEquals(2, single(scoreOf(notes).marked(shifts = listOf(ottava(480, 960)))).countNoteGlyphs(SHARP))
    }

    @Test
    fun bracketClearsStemsAndBeamsAndStaysAwayFromTheStaff() {
        // Written below the middle line, so the stems point up into the bracket's space.
        val notes = List(8) { note(Step.A, 5, it * 240, duration = 240) } + note(Step.E, 6, 1920)
        val system = single(scoreOf(notes, measureCount = 2).marked(shifts = listOf(ottava(0, 2400))))

        val stemTop = system.stemIndices().minOf { minOf(system.lines.y1[it], system.lines.y2[it]) }
        assertTrue(system.glyphY(OTTAVA) < stemTop)
        system.dashes().forEach { assertTrue(system.lines.y1[it] < stemTop - 1f) }
        assertTrue(system.glyphY(OTTAVA) <= system.trebleTop - 1.5f + 1e-4f)
        assertTrue(system.glyphY(OTTAVA) - 1.85f >= 0f)
    }

    @Test
    fun bracketRunsFromTheFirstCoveredNoteToJustPastTheLast() {
        val system = single(scoreOf(quarters(8, octave = 6), measureCount = 2).marked(shifts = listOf(ottava(480, 2400))))

        assertEquals(system.headX(1) - HALF_HEAD, system.glyphXs(OTTAVA).single(), 1e-4f)
        val hook = system.hooks().single()
        assertEquals(system.headX(4) + HALF_HEAD + 0.4f, system.lines.x1[hook], 1e-4f)
        assertEquals(system.lines.x1[hook], system.dashes().maxOf { system.lines.x2[it] }, 1e-4f)
    }

    @Test
    fun bracketOverOneNoteStillHasLabelAndHook() {
        val system = single(scoreOf(quarters(4, octave = 6)).marked(shifts = listOf(ottava(0, 480))))

        assertEquals(1, system.glyphXs(OTTAVA).size)
        assertTrue(system.lines.x1[system.hooks().single()] > system.glyphXs(OTTAVA).single())
        system.dashes().forEach { assertTrue(system.lines.x2[it] > system.lines.x1[it]) }
    }

    @Test
    fun bracketOnTwoSystemsRepeatsTheLabelAndHooksOnlyTheEnd() {
        val score = scoreOf(quarters(8, octave = 6), measureCount = 2).marked(shifts = listOf(ottava(0, 3840)))

        val (first, second) = engraveWrapped(score, 26f).systems

        assertEquals(1, first.glyphXs(OTTAVA).size)
        assertEquals(1, second.glyphXs(OTTAVA).size)
        assertEquals(0, first.hooks().size)
        assertEquals(1, second.hooks().size)
        assertEquals(first.measureX.last(), first.dashes().maxOf { first.lines.x2[it] }, 1e-4f)
        assertTrue(second.glyphXs(OTTAVA).single() < second.headX(4))
    }

    @Test
    fun tieIntoAShiftedNoteIsDrawnAsTwoHalves() {
        val notes = listOf(note(Step.C, 6, 0, tieStart = true), note(Step.C, 6, 480, tieStop = true))

        val system = single(scoreOf(notes).marked(shifts = listOf(ottava(480, 960))))

        assertEquals(2, system.ties.size)
        assertTrue(system.allCoordinatesFinite())
    }

    @Test
    fun wrongPressesAreWrittenUnderTheClefAndOttavaInForce() {
        val score = scoreOf(quarters(8), measureCount = 2)
            .marked(clefs = listOf(leftTreble(1920)), shifts = listOf(ottava(0, 960)))
        val system = single(score)
        val c6 = Spelling(Step.C, 0, 6)
        val c4 = Spelling(Step.C, 0, 4)

        assertEquals(5, system.staffPosition(Hand.RIGHT, c6, 0))
        assertEquals(12, system.staffPosition(Hand.RIGHT, c6, 960))
        assertEquals(10, system.staffPosition(Hand.LEFT, c4, 1919))
        assertEquals(-2, system.staffPosition(Hand.LEFT, c4, 1920))
    }
}
