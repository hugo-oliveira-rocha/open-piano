package com.openpiano.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeSignatureTest {
    @Test
    fun fourFour_hasQuarterNoteBeats() {
        val time = TimeSignature(4, 4)

        assertEquals(480, time.ticksPerBeat)
        assertEquals(1920, time.ticksPerMeasure)
    }

    @Test
    fun threeFour_hasThreeQuarterNoteBeats() {
        val time = TimeSignature(3, 4)

        assertEquals(480, time.ticksPerBeat)
        assertEquals(1440, time.ticksPerMeasure)
    }

    @Test
    fun sixEight_hasEighthNoteBeats() {
        val time = TimeSignature(6, 8)

        assertEquals(240, time.ticksPerBeat)
        assertEquals(1440, time.ticksPerMeasure)
    }
}
