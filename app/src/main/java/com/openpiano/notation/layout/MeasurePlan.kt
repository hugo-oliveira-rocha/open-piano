package com.openpiano.notation.layout

import com.openpiano.domain.model.Clef
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent

internal class HeadPlan(
    val note: NoteEvent,
    val position: Int,
    /** -1 = left of the stem, 0 = on it, 1 = right of it (notes a second apart share a stem). */
    val offset: Int,
    /** Alteration to print in front of the note, or null when the key signature or an earlier accidental covers it. */
    val accidental: Int?,
    /** 0 = nearest to the notehead. */
    val accidentalSlot: Int,
)

/** Notes of one hand and voice that start together and share a stem. */
internal class ChordPlan(
    val hand: Hand,
    val voice: Int,
    val tick: Int,
    /** End of the longest note, clamped to the measure; rests start from here. */
    val soundingEnd: Int,
    /** Sorted by ascending staff position. */
    val notes: List<NoteEvent>,
    /** Written staff position of each of [notes], under the clef and 8va in force. */
    val positions: IntArray,
    val duration: Duration,
) {
    // Assigned by MeasurePlanner once beam groups and voices are known.
    var stemUp = true
    var beamed = false

    /** Staff position of the stem tip, i.e. of the outer edge of the beam. */
    var stemEnd = 0f
    var heads: List<HeadPlan> = emptyList()
}

internal class RestPlan(
    val hand: Hand,
    val tick: Int,
    /** 1 = half .. 5 = 32nd. */
    val value: Int,
    /** Half spaces above the middle line; non-zero to separate the voices of one staff. */
    val shift: Int,
)

/** A small clef announcing that [hand] reads [clef] from here on. */
internal class ClefMark(
    val hand: Hand,
    val clef: Clef,
    /** The column it precedes, or the number of columns for one before the closing barline. */
    val column: Int,
    /** Distance from that column or barline back to the left edge of the glyph. */
    val offset: Float,
)

internal class MeasurePlan(
    val measure: Measure,
    val chords: List<ChordPlan>,
    /** Each group holds two or more consecutive chords of one hand and voice, in time order. */
    val beamGroups: List<List<ChordPlan>>,
    val rests: List<RestPlan>,
    /** Staves without notes, which show one centred whole-measure rest. */
    val measureRestHands: List<Hand>,
    /** Distinct onset ticks, never empty. */
    val columnTicks: IntArray,
    /** Natural distance of each column to the next one; the last one runs to the closing barline. */
    private val columnDistances: FloatArray,
    /** Fixed space between the content start and the first column. */
    val leadIn: Float,
    val clefMarks: List<ClefMark>,
    /** Fixed space before the closing barline for a clef change there, else 0. */
    val trailingRoom: Float,
) {
    /** The part of the width that justification may stretch. */
    val stretchableWidth: Float = columnDistances.sum()

    fun columnIndex(tick: Int): Int = columnTicks.binarySearch(tick)

    /** Column positions followed by the closing barline. */
    fun columnX(contentStart: Float, stretch: Float): FloatArray {
        val xs = FloatArray(columnTicks.size + 1)
        xs[0] = contentStart + leadIn
        for (i in columnDistances.indices) xs[i + 1] = xs[i] + columnDistances[i] * stretch
        xs[columnTicks.size] += trailingRoom
        return xs
    }

    companion object {
        /** Space between the barline (or the key and time signature) and the first notehead. */
        const val PAD_START = 0.8f
    }
}
