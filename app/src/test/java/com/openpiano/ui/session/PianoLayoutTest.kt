package com.openpiano.ui.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val DELTA = 1e-4f

/** The lowest keys are A0 (21, white), A#0 (22, black) and B0 (23, white). */
class PianoLayoutTest {
    private val high = 0.9f
    private val low = 0.1f

    @Test
    fun whenKeysAreCounted_thenThereAre52WhiteAnd36Black() {
        val (black, white) = PianoLayout.pitches.partition(PianoLayout::isBlack)

        assertEquals(52, white.size)
        assertEquals(36, black.size)
    }

    @Test
    fun whenTouchIsBelowTheBlackKeys_thenWhiteKeysMeetAtWholePositions() {
        assertEquals(21, PianoLayout.pitchAt(0.999f, high))
        assertEquals(23, PianoLayout.pitchAt(1f, high))
    }

    @Test
    fun whenTouchIsAmongTheBlackKeys_thenABlackKeyLiesOnTopOfTheBoundary() {
        assertEquals(22, PianoLayout.pitchAt(0.75f, low))
        assertEquals(22, PianoLayout.pitchAt(1.25f, low))
        assertEquals(21, PianoLayout.pitchAt(0.65f, low))
        assertEquals(23, PianoLayout.pitchAt(1.35f, low))
    }

    @Test
    fun whenTouchCrossesTheBottomOfABlackKey_thenTheWhiteKeyUnderItIsHit() {
        assertEquals(22, PianoLayout.pitchAt(0.9f, PianoLayout.BLACK_KEY_HEIGHT - 0.01f))
        assertEquals(21, PianoLayout.pitchAt(0.9f, PianoLayout.BLACK_KEY_HEIGHT))
    }

    @Test
    fun whenTouchIsAtTheEnds_thenTheOutermostKeysAreHit() {
        assertEquals(PianoLayout.LOWEST_PITCH, PianoLayout.pitchAt(0f, low))
        assertEquals(PianoLayout.HIGHEST_PITCH, PianoLayout.pitchAt(51.99f, low))
    }

    @Test
    fun whenTouchIsOutside_thenThereIsNoKey() {
        assertNull(PianoLayout.pitchAt(-0.01f, high))
        assertNull(PianoLayout.pitchAt(52f, high))
        assertNull(PianoLayout.pitchAt(10f, -0.01f))
        assertNull(PianoLayout.pitchAt(10f, 1f))
    }

    @Test
    fun whenKeyIsCentred_thenItIsInTheMiddleOfTheWindow() {
        val scroll = PianoLayout.scrollCentredOn(PianoLayout.centreOf(60), 8f)

        assertEquals(PianoLayout.left(60) + 0.5f - 4f, scroll, DELTA)
    }

    @Test
    fun whenWindowWouldPassAnEnd_thenItStopsThere() {
        assertEquals(0f, PianoLayout.scrollCentredOn(PianoLayout.centreOf(21), 8f), DELTA)
        assertEquals(44f, PianoLayout.scrollCentredOn(PianoLayout.centreOf(108), 8f), DELTA)
    }

    @Test
    fun whenEveryKeyFits_thenThereIsNoScroll() {
        assertEquals(0f, PianoLayout.scrollCentredOn(40f, 52f), DELTA)
        assertEquals(0f, PianoLayout.scrollCentredOn(40f, 60f), DELTA)
    }
}
