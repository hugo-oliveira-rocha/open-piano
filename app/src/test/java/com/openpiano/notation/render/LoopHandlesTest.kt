package com.openpiano.notation.render

import com.openpiano.domain.model.LoopRange
import com.openpiano.domain.model.PPQ
import com.openpiano.notation.layout.Step
import com.openpiano.notation.layout.engraveSingleLine
import com.openpiano.notation.layout.engraveWrapped
import com.openpiano.notation.layout.note
import com.openpiano.notation.layout.scoreOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopHandlesTest {
    private val score = scoreOf(List(16) { note(Step.C, 5, it * PPQ) }, measureCount = 4)

    @Test
    fun whenSegmentIsInOneSystem_thenBothHandlesSitJustOutsideItsNotes() {
        val system = engraveSingleLine(score).systems.single()
        val segment = LoopRange.Notes(PPQ, PPQ * 2)

        assertEquals(system.xAtTick(PPQ.toDouble()) - 1.2f, LoopHandles.startX(system, segment), 1e-3f)
        assertEquals(system.xAtTick(PPQ * 2.0) + 1.2f, LoopHandles.endX(system, segment), 1e-3f)
    }

    @Test
    fun whenSegmentSpansTwoSystems_thenEachHasOnlyItsOwnHandle() {
        val systems = engraveWrapped(score, 30f).systems
        assertTrue(systems.size >= 2)
        val (first, second) = systems
        val segment = LoopRange.Notes(PPQ, second.startTick + PPQ)

        assertTrue(!LoopHandles.startX(first, segment).isNaN())
        assertTrue(LoopHandles.endX(first, segment).isNaN())
        assertTrue(LoopHandles.startX(second, segment).isNaN())
        assertTrue(!LoopHandles.endX(second, segment).isNaN())
    }
}
