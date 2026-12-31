package com.openpiano.notation.render

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.Spelling
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteColorStateTest {
    private val state = NoteColorState(0)
    private val cMajor = KeySignature(0)

    @Test
    fun whenPitchIsOutsideTheKey_thenTheAccidentalIsDrawnOnTheTrebleStaff() {
        state.addWrongPress(66, 480.0, cMajor)

        val press = state.wrongPresses.single()
        assertEquals(480.0, press.tick, 0.0)
        assertEquals(Hand.RIGHT, press.hand)
        assertEquals(1, press.accidental)
    }

    @Test
    fun whenKeySignatureImpliesTheAccidental_thenNoneIsDrawn() {
        state.addWrongPress(66, 0.0, KeySignature(1))

        assertNull(state.wrongPresses.single().accidental)
    }

    @Test
    fun whenPitchIsBelowMiddleC_thenItIsOnTheBassStaff() {
        state.addWrongPress(45, 0.0, cMajor)

        val press = state.wrongPresses.single()
        assertEquals(Hand.LEFT, press.hand)
        assertEquals(Spelling(5, 0, 2), press.spelling)
    }

    @Test
    fun whenPitchIsMiddleC_thenItIsOnTheTrebleStaff() {
        state.addWrongPress(60, 0.0, cMajor)

        val press = state.wrongPresses.single()
        assertEquals(Hand.RIGHT, press.hand)
        assertEquals(Spelling(0, 0, 4), press.spelling)
    }

    @Test
    fun whenSamePitchIsMarkedAgainWhileHeld_thenOnlyOneMarkerIsKept() {
        state.addWrongPress(61, 0.0, cMajor)
        state.addWrongPress(61, 480.0, cMajor)

        assertEquals(1, state.wrongPresses.size)
    }

    @Test
    fun whenTwoPitchesShareASpot_thenEachHasItsOwnMarker() {
        state.addWrongPress(65, 0.0, cMajor)
        state.addWrongPress(66, 0.0, cMajor)

        assertEquals(2, state.wrongPresses.size)
    }

    @Test
    fun whenKeyIsReleased_thenOnlyItsMarkerIsRemoved() {
        state.addWrongPress(61, 0.0, cMajor)
        state.addWrongPress(63, 0.0, cMajor)

        state.removeWrongPress(61)

        assertEquals(63, state.wrongPresses.single().pitch)
    }

    @Test
    fun whenCleared_thenNoMarkersRemain() {
        state.addWrongPress(61, 0.0, cMajor)

        state.clear()

        assertTrue(state.wrongPresses.isEmpty())
    }
}
