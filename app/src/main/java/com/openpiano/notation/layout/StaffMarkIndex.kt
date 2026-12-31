package com.openpiano.notation.layout

import com.openpiano.domain.model.Clef
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.OctaveShift
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.StaffMarks
import com.openpiano.domain.model.defaultClef

/**
 * The resolved [marks] arranged for lookup by hand and tick. The painter asks while drawing, so lookups are binary
 * searches that allocate nothing.
 */
internal class StaffMarkIndex(marks: StaffMarks) {
    val shifts: List<OctaveShift> = marks.octaveShifts

    // All indexed by Hand.ordinal, each in tick order.
    private val clefTicks: Array<IntArray>
    private val clefs: Array<Array<Clef>>
    private val shiftStarts: Array<IntArray>
    private val shiftEnds: Array<IntArray>
    private val shiftOctaves: Array<IntArray>

    init {
        val clefsOf = Hand.entries.map { hand -> marks.clefs.filter { it.hand == hand }.sortedBy { it.tick } }
        val shiftsOf = Hand.entries.map { hand -> marks.octaveShifts.filter { it.hand == hand }.sortedBy { it.startTick } }
        clefTicks = Array(clefsOf.size) { hand -> IntArray(clefsOf[hand].size) { clefsOf[hand][it].tick } }
        clefs = Array(clefsOf.size) { hand -> Array(clefsOf[hand].size) { clefsOf[hand][it].clef } }
        shiftStarts = Array(shiftsOf.size) { hand -> IntArray(shiftsOf[hand].size) { shiftsOf[hand][it].startTick } }
        shiftEnds = Array(shiftsOf.size) { hand -> IntArray(shiftsOf[hand].size) { shiftsOf[hand][it].endTick } }
        shiftOctaves = Array(shiftsOf.size) { hand -> IntArray(shiftsOf[hand].size) { shiftsOf[hand][it].octaves } }
    }

    fun clefAt(hand: Hand, tick: Int): Clef {
        val ticks = clefTicks[hand.ordinal]
        val index = partitionPoint(ticks.size) { ticks[it] > tick } - 1
        return if (index < 0) hand.defaultClef else clefs[hand.ordinal][index]
    }

    /** Octaves by which notes starting at [tick] sound above where they are written; 0 outside every shift. */
    fun octavesAt(hand: Hand, tick: Int): Int {
        val starts = shiftStarts[hand.ordinal]
        val index = partitionPoint(starts.size) { starts[it] > tick } - 1
        return if (index < 0 || tick >= shiftEnds[hand.ordinal][index]) 0 else shiftOctaves[hand.ordinal][index]
    }

    /** Where a note of [spelling] at [tick] is written on the staff of [hand]; see [Staff]. */
    fun position(hand: Hand, spelling: Spelling, tick: Int): Int =
        Staff.position(spelling, clefAt(hand, tick)) - 7 * octavesAt(hand, tick)
}
