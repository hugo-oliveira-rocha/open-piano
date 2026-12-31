package com.openpiano.notation.layout

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.Spelling

enum class ScoreLayout { WRAPPED, SINGLE_LINE }

/** Constants shared between the engraver output and the renderer. All lengths are in staff spaces. */
object NotationMetrics {
    /** SMuFL glyphs are designed for a font size of four staff spaces. */
    const val GLYPH_FONT_SIZE = 4f

    /** Upper bound of the horizontal extent of any glyph, used to cull glyphs that start left of the clip. */
    const val MAX_GLYPH_WIDTH = 5.5f // the 15ma label
    const val STAFF_LINE_THICKNESS = 0.13f
    const val TIE_THICKNESS = 0.22f
    const val STAFF_LINE_COUNT = 5
}

/** Glyphs sorted by [x]. [hand] is [com.openpiano.domain.model.Hand.ordinal], or -1 for glyphs that belong to no hand. */
class Glyphs(
    val chars: CharArray,
    val x: FloatArray,
    val y: FloatArray,
    val scale: FloatArray,
    /** Id of the note whose notehead this is, or -1. */
    val noteId: IntArray,
    val hand: IntArray,
) {
    val size: Int get() = chars.size
}

/** Straight strokes with flat caps (stems, beams, barlines, ledger lines) sorted by [x1]; always x1 <= x2. */
class Segments(
    val x1: FloatArray,
    val y1: FloatArray,
    val x2: FloatArray,
    val y2: FloatArray,
    val thickness: FloatArray,
    val hand: IntArray,
) {
    val size: Int get() = x1.size

    /** Longest horizontal extent of any segment, so that a visible range can be found from [x1] alone. */
    val maxSpan: Float = x1.indices.maxOfOrNull { x2[it] - x1[it] } ?: 0f
}

/** Tie crescents sorted by [x1]. [bulge] is the signed apex offset from [y]; negative curves upwards. */
class Ties(
    val x1: FloatArray,
    val x2: FloatArray,
    val y: FloatArray,
    val bulge: FloatArray,
    val hand: IntArray,
) {
    val size: Int get() = x1.size
    val maxSpan: Float = x1.indices.maxOfOrNull { x2[it] - x1[it] } ?: 0f
}

/** Smallest index in [0, size] for which [isPast] is true, given that it is false up to some index and true from there on. */
internal inline fun partitionPoint(size: Int, isPast: (Int) -> Boolean): Int {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (isPast(mid)) high = mid else low = mid + 1
    }
    return low
}

/** One grand-staff system, positioned in staff-space units with the origin at its top-left corner. */
class EngravedSystem internal constructor(
    val firstMeasure: Int,
    /** Exclusive. */
    val endMeasure: Int,
    val startTick: Int,
    val endTick: Int,
    val width: Float,
    val height: Float,
    /** Y of the top line of each staff; the staff lines run from [staffLeft] to [width]. */
    val trebleTop: Float,
    val bassTop: Float,
    /** Barline positions: measure [firstMeasure] + i spans measureX[i]..measureX[i + 1]. */
    val measureX: FloatArray,
    val glyphs: Glyphs,
    val lines: Segments,
    val ties: Ties,
    /** Notehead centres of every note drawn in this system, ordered by note id. */
    val noteIds: IntArray,
    val noteX: FloatArray,
    val noteY: FloatArray,
    /** Strictly increasing from [startTick] to [endTick]; the tick-to-x mapping interpolates between these points. */
    private val pointTicks: IntArray,
    private val pointX: FloatArray,
    private val marks: StaffMarkIndex,
) {
    val measureCount: Int get() = endMeasure - firstMeasure
    val staffLeft: Float get() = measureX[0]

    /**
     * Continuous, monotonic and piecewise-linear through the rhythmic columns. Across a barline it runs from the
     * last column of one measure straight to the first point of the next (its first column, or the start of its
     * content when no column sits on the downbeat), reached exactly at the boundary tick. Only [endTick] ends
     * at the closing barline of the last measure.
     */
    fun xAtTick(tick: Double): Float {
        val t = tick.coerceIn(startTick.toDouble(), endTick.toDouble())
        val next = partitionPoint(pointTicks.size) { pointTicks[it] > t }
        if (next == 0) return pointX.first()
        if (next == pointTicks.size) return pointX.last()
        val fraction = ((t - pointTicks[next - 1]) / (pointTicks[next] - pointTicks[next - 1])).toFloat()
        return pointX[next - 1] + fraction * (pointX[next] - pointX[next - 1])
    }

    /** Where [spelling] is written at [tick] on the staff of [hand], under the clef and 8va in force; see [Staff]. */
    internal fun staffPosition(hand: Hand, spelling: Spelling, tick: Int): Int = marks.position(hand, spelling, tick)

    /** Absolute index of the measure under [x], clamped to this system's measures. */
    fun measureAtX(x: Float): Int =
        firstMeasure + partitionPoint(measureCount) { measureX[it + 1] > x }.coerceAtMost(measureCount - 1)

    /** Absolute index of the barline nearest to [x]; barline i is the left barline of measure i. */
    fun barlineAtX(x: Float): Int {
        val measure = measureAtX(x)
        val local = measure - firstMeasure
        return if (x - measureX[local] > measureX[local + 1] - x) measure + 1 else measure
    }
}

/** Smallest index in [0, size) of a value that is at least [value] in this sorted array, or [size]. */
internal fun FloatArray.lowerBound(value: Float): Int = partitionPoint(size) { this[it] >= value }

class EngravedScore internal constructor(val systems: List<EngravedSystem>) {
    /** Clamped to the first and last system; 0 when there are no systems. */
    fun systemIndexForTick(tick: Double): Int =
        (partitionPoint(systems.size) { systems[it].startTick > tick } - 1).coerceAtLeast(0)

    fun systemIndexForMeasure(measureIndex: Int): Int =
        (partitionPoint(systems.size) { systems[it].firstMeasure > measureIndex } - 1).coerceAtLeast(0)

    /**
     * Groups consecutive systems into pages whose heights add up to at most [heightInSpaces]. Every page
     * holds at least one system, even if that system alone is taller.
     */
    fun paginate(heightInSpaces: Float): List<IntRange> {
        val pages = ArrayList<IntRange>()
        var first = 0
        var used = 0f
        systems.forEachIndexed { index, system ->
            if (index > first && used + system.height > heightInSpaces) {
                pages += first until index
                first = index
                used = 0f
            }
            used += system.height
        }
        if (systems.isNotEmpty()) pages += first..systems.lastIndex
        return pages
    }
}
