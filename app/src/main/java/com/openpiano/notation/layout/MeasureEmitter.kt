package com.openpiano.notation.layout

import com.openpiano.domain.model.Clef
import com.openpiano.domain.model.Hand

internal const val LEDGER_THICKNESS = 0.16f
internal const val LEDGER_OVERHANG = 0.4f
internal const val FIRST_LEDGER_BELOW = -2
internal const val FIRST_LEDGER_ABOVE = 10
private const val STUB_LENGTH = 1f
private const val TUPLET_SCALE = 0.8f
private const val TUPLET_DIGIT_WIDTH = 0.98f * TUPLET_SCALE
private const val TUPLET_DIGIT_HEIGHT = 1.5f * TUPLET_SCALE
private const val TUPLET_GAP = 0.4f
private const val MEASURE_REST_OFFSET = 1f // the whole rest hangs from the second line

/**
 * Adds the notation of [plan] to this system. [xs] holds the x of every column followed by the closing
 * barline; [contentStart] is the x where the measure's own notation begins.
 */
internal fun SystemBuilder.addMeasure(plan: MeasurePlan, contentStart: Float, xs: FloatArray) {
    val measure = plan.measure
    for (chord in plan.chords) addChord(chord, xs[plan.columnIndex(chord.tick)])
    for (group in plan.beamGroups) addBeams(group, group.map { stemX(it, xs[plan.columnIndex(it.tick)]) })
    for (rest in plan.rests) {
        val y = Staff.y(rest.hand, Staff.MIDDLE_POSITION + rest.shift)
        glyph(Smufl.rest(rest.value), xs[plan.columnIndex(rest.tick)] - Metrics.REST_WIDTH / 2, y, rest.hand)
    }
    for (mark in plan.clefMarks) addClef(mark.hand, mark.clef, xs[mark.column] - mark.offset, small = true)
    for (hand in plan.measureRestHands) {
        val centre = (contentStart + xs.last() - plan.trailingRoom) / 2
        glyph(Smufl.rest(0), centre - Metrics.REST_WIDTH / 2, Staff.top(hand) + MEASURE_REST_OFFSET, hand)
    }
    addMeasureMap(measure.startTick, measure.startTick + measure.lengthTicks, plan.columnTicks, xs, contentStart)
}

/** Clefs have their origin on the line they name: G on the second from the bottom, F on the fourth. */
internal fun SystemBuilder.addClef(hand: Hand, clef: Clef, x: Float, small: Boolean) {
    val line = if (clef == Clef.TREBLE) 3f else 1f
    glyph(Smufl.clef(clef, small), x, Staff.top(hand) + line, null)
}

private fun stemX(chord: ChordPlan, x: Float): Float {
    val halfWidth = Metrics.headWidth(chord.duration.value) / 2
    return if (chord.stemUp) x + halfWidth - Metrics.STEM_THICKNESS / 2 else x - halfWidth + Metrics.STEM_THICKNESS / 2
}

private fun SystemBuilder.addChord(chord: ChordPlan, x: Float) {
    val hand = chord.hand
    val value = chord.duration.value
    val width = Metrics.headWidth(value)
    val headsLeft = x - width / 2 - if (chord.heads.any { it.offset < 0 }) width else 0f
    val headsRight = x + width / 2 + if (chord.heads.any { it.offset > 0 }) width else 0f
    for (head in chord.heads) {
        val y = Staff.y(hand, head.position)
        val centre = x + head.offset * width
        val noteId = head.note.id
        glyph(Smufl.notehead(value), centre - width / 2, y, hand, noteId)
        recordHead(noteId, centre, y, chord.stemUp)
        head.accidental?.let {
            val accidentalX = headsLeft - Metrics.ACCIDENTAL_GAP - (head.accidentalSlot + 1) * Metrics.ACCIDENTAL_SLOT
            glyph(Smufl.accidental(it), accidentalX, y, hand)
        }
        // A dot on a line would be hidden by it, so it moves up into the space above.
        val dotY = if (head.position % 2 == 0) y - 0.5f else y
        repeat(chord.duration.dots) {
            glyph(Smufl.AUGMENTATION_DOT, headsRight + Metrics.DOT_GAP + it * Metrics.DOT_STEP, dotY, hand)
        }
    }
    for (position in FIRST_LEDGER_BELOW downTo chord.positions.first() step 2) addLedgerLine(hand, position, headsLeft, headsRight)
    for (position in FIRST_LEDGER_ABOVE..chord.positions.last() step 2) addLedgerLine(hand, position, headsLeft, headsRight)

    if (value >= 1) {
        val stem = stemX(chord, x)
        val startPosition = if (chord.stemUp) chord.positions.first() else chord.positions.last()
        val tipY = Staff.y(hand, chord.stemEnd)
        line(stem, Staff.y(hand, startPosition), stem, tipY, Metrics.STEM_THICKNESS, hand)
        if (chord.duration.beamCount > 0 && !chord.beamed) {
            glyph(Smufl.flag(value, chord.stemUp), stem - Metrics.STEM_THICKNESS / 2, tipY, hand)
        }
        if (chord.duration.triplet && !chord.beamed) addTupletThree(stem, tipY, chord.stemUp, hand)
    }
}

private fun SystemBuilder.addLedgerLine(hand: Hand, position: Int, headsLeft: Float, headsRight: Float) {
    val y = Staff.y(hand, position)
    line(headsLeft - LEDGER_OVERHANG, y, headsRight + LEDGER_OVERHANG, y, LEDGER_THICKNESS, hand)
}

/** [stemXs] are the stem positions of [group]; all chords of a group share direction and stem tip. */
private fun SystemBuilder.addBeams(group: List<ChordPlan>, stemXs: List<Float>) {
    val first = group.first()
    val hand = first.hand
    val direction = if (first.stemUp) 1 else -1
    val tipY = Staff.y(hand, first.stemEnd)
    val halfStem = Metrics.STEM_THICKNESS / 2
    for (level in 1..group.maxOf { it.duration.beamCount }) {
        val y = tipY + direction * (Metrics.BEAM_THICKNESS / 2 + (level - 1) * Metrics.BEAM_PITCH)
        var start = 0
        while (start < group.size) {
            if (group[start].duration.beamCount < level) {
                start++
                continue
            }
            var end = start
            while (end + 1 < group.size && group[end + 1].duration.beamCount >= level) end++
            val (left, right) = when {
                end > start -> stemXs[start] to stemXs[end]
                start == group.lastIndex -> stemXs[start] - STUB_LENGTH to stemXs[start]
                else -> stemXs[start] to stemXs[start] + STUB_LENGTH
            }
            line(left - halfStem, y, right + halfStem, y, Metrics.BEAM_THICKNESS, hand)
            start = end + 1
        }
    }
    if (first.duration.triplet) addTupletThree((stemXs.first() + stemXs.last()) / 2, tipY, first.stemUp, hand)
}

private fun SystemBuilder.addTupletThree(centreX: Float, tipY: Float, stemUp: Boolean, hand: Hand) {
    val baseline = if (stemUp) tipY - TUPLET_GAP else tipY + TUPLET_GAP + TUPLET_DIGIT_HEIGHT
    glyph(Smufl.tupletDigit(3), centreX - TUPLET_DIGIT_WIDTH / 2, baseline, hand, scale = TUPLET_SCALE)
}
