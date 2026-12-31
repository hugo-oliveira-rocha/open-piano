package com.openpiano.notation.layout

import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.OctaveShift

private const val BRACKET_THICKNESS = 0.14f // unlike any stem, ledger line, barline or beam
private const val DASH_LENGTH = 0.6f
private const val DASH_GAP = 0.45f
private const val HOOK_LENGTH = 1f
private const val LABEL_GAP = 0.25f
private const val END_OVERSHOOT = 0.4f

/** Height of the label glyphs above their baseline. */
private const val LABEL_HEIGHT = 1.85f

/** The dashes run level with the top of the label above a staff, and with its foot below one. */
private const val DASH_ABOVE_BASELINE = 1.5f
private const val DASH_BELOW_BASELINE = 0.15f
private const val MIN_STAFF_DISTANCE = 1.5f
private const val CLEARANCE = 0.4f

/** Kept free above a label, so that it does not touch the edge of the system. */
private const val LABEL_MARGIN = 0.25f

/** The covered heads of one system. */
private class Segment(var left: Float = Float.MAX_VALUE, var right: Float = -Float.MAX_VALUE)

/**
 * Draws each of [shifts] on every system from its first covered note to its last. [headOf] and [systemOf] are
 * indexed by note id. Must run after everything else is drawn, since a bracket keeps clear of it.
 */
internal fun addOctaveBrackets(
    shifts: List<OctaveShift>,
    notes: List<NoteEvent>,
    builders: List<SystemBuilder>,
    headOf: Array<SystemBuilder.Head?>,
    systemOf: IntArray,
) {
    for (shift in shifts) {
        // Notes are sorted by start tick, so their systems only ever increase.
        val segments = LinkedHashMap<Int, Segment>()
        var i = partitionPoint(notes.size) { notes[it].startTick >= shift.startTick }
        while (i < notes.size && notes[i].startTick < shift.endTick) {
            val note = notes[i++]
            val head = headOf[note.id]
            if (note.hand != shift.hand || head == null) continue
            val segment = segments.getOrPut(systemOf[note.id]) { Segment() }
            val halfWidth = Metrics.headWidth(Duration.fromTicks(note.durationTicks).value) / 2
            segment.left = minOf(segment.left, head.x - halfWidth)
            segment.right = maxOf(segment.right, head.x + halfWidth)
        }
        if (segments.isEmpty()) continue
        val first = segments.keys.first()
        val last = segments.keys.last()
        for (system in first..last) {
            val builder = builders[system]
            val segment = segments[system] ?: Segment()
            val labelX = if (system == first) segment.left else builder.contentStartX
            builder.addBracket(shift, labelX, segment.right, continues = system < last)
        }
    }
}

private fun SystemBuilder.addBracket(shift: OctaveShift, labelX: Float, lastHeadRight: Float, continues: Boolean) {
    val hand = shift.hand
    val above = shift.octaves > 0
    val label = Smufl.ottava(shift.octaves)
    val dashStart = labelX + Smufl.ottavaWidth(shift.octaves) + LABEL_GAP
    // A label longer than its notes pushes the hook along rather than leaving a line that runs backwards.
    val end = if (continues) endX else maxOf(lastHeadRight + END_OVERSHOOT, dashStart)

    val staffTop = Staff.top(hand)
    val baseline = if (above) {
        minOf(inkTop(hand, labelX, end) - CLEARANCE, staffTop - MIN_STAFF_DISTANCE)
    } else {
        maxOf(inkBottom(hand, labelX, end) + CLEARANCE, staffTop + 4f + MIN_STAFF_DISTANCE) + LABEL_HEIGHT
    }
    glyph(label, labelX, baseline, hand)
    includeY(baseline - LABEL_HEIGHT - LABEL_MARGIN)

    val dashY = baseline - if (above) DASH_ABOVE_BASELINE else DASH_BELOW_BASELINE
    addDashes(shift, dashStart, end, dashY)
    if (!continues) line(end, dashY, end, dashY + if (above) HOOK_LENGTH else -HOOK_LENGTH, BRACKET_THICKNESS, hand)
}

/** Spaces the dashes so that the last one ends exactly at [end], where the hook hangs. */
private fun SystemBuilder.addDashes(shift: OctaveShift, start: Float, end: Float, y: Float) {
    val length = end - start
    if (length <= 0f) return
    val count = ((length + DASH_GAP) / (DASH_LENGTH + DASH_GAP)).toInt().coerceAtLeast(1)
    val dash = minOf(DASH_LENGTH, length)
    val step = if (count == 1) 0f else (length - dash) / (count - 1)
    for (i in 0 until count) {
        val x = if (count == 1) end - dash else start + i * step
        line(x, y, x + dash, y, BRACKET_THICKNESS, shift.hand)
    }
}
