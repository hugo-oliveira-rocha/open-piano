package com.openpiano.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val SECOND = 1_000_000_000L

class TapTempoTest {
    private val tapTempo = TapTempo()

    @Test
    fun whenFirstTap_thenThereIsNoTempoYet() {
        assertNull(tapTempo.tap(0))
    }

    @Test
    fun whenTapsAreHalfASecondApart_thenTempoIs120() {
        tapTempo.tap(0)
        tapTempo.tap(SECOND / 2)

        assertEquals(120, tapTempo.tap(SECOND))
    }

    @Test
    fun whenIntervalsVary_thenTempoUsesTheirAverage() {
        tapTempo.tap(0)
        tapTempo.tap(SECOND * 9 / 10)

        assertEquals(60, tapTempo.tap(SECOND * 11 / 10 + SECOND * 9 / 10))
    }

    @Test
    fun whenMoreThanFiveTaps_thenOnlyTheLastOnesCount() {
        tapTempo.tap(0)
        tapTempo.tap(SECOND * 3 / 2)
        repeat(4) { tapTempo.tap(SECOND * 3 / 2 + (it + 1) * SECOND / 2) }

        assertEquals(120, tapTempo.tap(SECOND * 3 / 2 + 5 * SECOND / 2))
    }

    @Test
    fun whenSilenceExceedsTwoSeconds_thenCountStartsOver() {
        tapTempo.tap(0)
        tapTempo.tap(SECOND)

        assertNull(tapTempo.tap(SECOND + 2 * SECOND + 1))
    }

    @Test
    fun whenPauseIsExactlyTwoSeconds_thenCountContinues() {
        tapTempo.tap(0)

        assertEquals(30, tapTempo.tap(2 * SECOND))
    }

    @Test
    fun whenTappingVeryFast_thenTempoIsClampedToTheMaximum() {
        tapTempo.tap(0)

        assertEquals(MAX_BPM, tapTempo.tap(SECOND / 10))
    }
}
