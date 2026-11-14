package com.openpiano.notation.layout

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationTest {
    private fun assertDuration(ticks: Int, value: Int, dots: Int, triplet: Boolean) {
        val duration = Duration.fromTicks(ticks)
        assertEquals("value of $ticks", value, duration.value)
        assertEquals("dots of $ticks", dots, duration.dots)
        assertEquals("triplet of $ticks", triplet, duration.triplet)
    }

    @Test
    fun plainValues() {
        assertDuration(1920, 0, 0, false)
        assertDuration(960, 1, 0, false)
        assertDuration(480, 2, 0, false)
        assertDuration(240, 3, 0, false)
        assertDuration(120, 4, 0, false)
        assertDuration(60, 5, 0, false)
    }

    @Test
    fun dottedValues() {
        assertDuration(720, 2, 1, false)
        assertDuration(360, 3, 1, false)
        assertDuration(840, 2, 2, false)
    }

    @Test
    fun tripletsAreDrawnAsTheNextLongerPlainValue() {
        assertDuration(320, 2, 0, true)
        assertDuration(160, 3, 0, true)
        assertDuration(80, 4, 0, true)
    }

    @Test
    fun nonNotatableDurationsUseTheLargestValueNotLongerThanTheDuration() {
        assertDuration(600, 2, 0, false)
        assertDuration(1000, 1, 0, false)
        assertDuration(130, 4, 0, false)
    }

    @Test
    fun veryShortDurationsFallBackToThe32nd() {
        assertDuration(10, 5, 0, false)
    }

    @Test
    fun beamCountIsZeroUpToTheQuarter() {
        assertEquals(0, Duration.fromTicks(1920).beamCount)
        assertEquals(0, Duration.fromTicks(480).beamCount)
        assertEquals(1, Duration.fromTicks(240).beamCount)
        assertEquals(3, Duration.fromTicks(60).beamCount)
    }
}
