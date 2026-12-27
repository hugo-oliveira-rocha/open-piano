package com.openpiano.notation.render

import com.openpiano.domain.model.LoopRange
import com.openpiano.notation.layout.EngravedSystem

/** Where the loop handles of a system sit, in staff spaces; shared by drawing and hit testing. */
internal object LoopHandles {
    private const val CENTRE_ABOVE_STAFF = 3.8f

    /** From the notehead centre of a segment's first or last note to its edge, so that the edge clears the head. */
    private const val SEGMENT_PADDING = 1.2f

    fun centreY(system: EngravedSystem): Float = system.trebleTop - CENTRE_ABOVE_STAFF

    /**
     * X of the start handle, or NaN if it is not in [system]: the left barline of the first looped measure, or just
     * left of the first note of a segment.
     */
    fun startX(system: EngravedSystem, loop: LoopRange): Float = when (loop) {
        is LoopRange.Measures -> {
            val first = loop.measures.first
            if (first in system.firstMeasure until system.endMeasure) system.measureX[first - system.firstMeasure] else Float.NaN
        }
        is LoopRange.Notes -> noteX(system, loop.firstTick) - SEGMENT_PADDING
    }

    /**
     * X of the end handle, or NaN if it is not in [system]: the right barline of the last looped measure, or just
     * right of the last note of a segment.
     */
    fun endX(system: EngravedSystem, loop: LoopRange): Float = when (loop) {
        is LoopRange.Measures -> {
            val last = loop.measures.last
            if (last in system.firstMeasure until system.endMeasure) system.measureX[last - system.firstMeasure + 1] else Float.NaN
        }
        is LoopRange.Notes -> noteX(system, loop.lastTick) + SEGMENT_PADDING
    }

    private fun noteX(system: EngravedSystem, tick: Int): Float =
        if (tick >= system.startTick && tick < system.endTick) system.xAtTick(tick.toDouble()) else Float.NaN
}
