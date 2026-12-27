package com.openpiano.notation.view

import com.openpiano.domain.model.PPQ
import com.openpiano.notation.layout.Step
import com.openpiano.notation.layout.engraveSingleLine
import com.openpiano.notation.layout.note
import com.openpiano.notation.layout.scoreOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NearestOnsetTest {
    private val onsets = intArrayOf(0, PPQ, PPQ * 2)
    private val system = engraveSingleLine(scoreOf(onsets.map { note(Step.C, 5, it) })).systems.single()

    private fun x(tick: Int) = system.xAtTick(tick.toDouble())

    @Test
    fun whenXIsBetweenTwoNotes_thenTheCloserOnsetIsReturned() {
        val gap = x(PPQ * 2) - x(PPQ)

        assertEquals(PPQ, nearestOnset(system, onsets, x(PPQ) + 0.4f * gap))
        assertEquals(PPQ * 2, nearestOnset(system, onsets, x(PPQ) + 0.6f * gap))
    }

    @Test
    fun whenXIsPastAnEnd_thenTheOutermostOnsetIsReturned() {
        assertEquals(0, nearestOnset(system, onsets, -10f))
        assertEquals(PPQ * 2, nearestOnset(system, onsets, system.width + 10f))
    }

    @Test
    fun whenTheSystemHasNoOnsets_thenThereIsNone() {
        assertNull(nearestOnset(system, intArrayOf(system.endTick), x(0)))
        assertNull(nearestOnset(system, intArrayOf(), x(0)))
    }
}
