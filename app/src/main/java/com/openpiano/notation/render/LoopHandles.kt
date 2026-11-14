package com.openpiano.notation.render

import com.openpiano.notation.layout.EngravedSystem

/** Where the loop handles of a system sit, in staff spaces; shared by drawing and hit testing. */
internal object LoopHandles {
    const val RADIUS = 1.6f
    private const val CENTRE_ABOVE_STAFF = 3.8f

    fun centreY(system: EngravedSystem): Float = system.trebleTop - CENTRE_ABOVE_STAFF

    /** X of the start handle (left barline of the first looped measure), or NaN if it is not in [system]. */
    fun startX(system: EngravedSystem, loop: IntRange): Float =
        if (loop.first in system.firstMeasure until system.endMeasure) system.measureX[loop.first - system.firstMeasure] else Float.NaN

    /** X of the end handle (right barline of the last looped measure), or NaN if it is not in [system]. */
    fun endX(system: EngravedSystem, loop: IntRange): Float =
        if (loop.last in system.firstMeasure until system.endMeasure) system.measureX[loop.last - system.firstMeasure + 1] else Float.NaN
}
