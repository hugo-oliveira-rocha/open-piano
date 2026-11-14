package com.openpiano.notation.layout

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.TimeSignature
import kotlin.math.max
import kotlin.math.min

/** Turns a [Score] into positioned notation in staff-space units. */
object Engraver {
    private const val STAFF_LEFT = 2f // room for the brace
    private const val BRACE_X = 0.2f
    private const val RIGHT_MARGIN = 0.4f
    private const val BARLINE_THICKNESS = 0.16f
    private const val FINAL_BARLINE_THICKNESS = 0.5f
    private const val FINAL_BARLINE_GAP = 0.5f
    private const val MEASURE_NUMBER_X = 1.8f
    private const val MEASURE_NUMBER_BASELINE = -1.6f
    private const val MEASURE_NUMBER_SCALE = 0.7f
    private const val MEASURE_NUMBER_DIGIT_WIDTH = 0.98f * MEASURE_NUMBER_SCALE

    private const val TIE_INSET = 0.7f
    private const val TIE_OFFSET = 0.5f
    private const val TIE_BASE_BULGE = 0.4f
    private const val TIE_BULGE_PER_SPACE = 0.05f
    private const val TIE_MAX_BULGE = 1f
    private const val TIE_END_INSET = 0.4f

    /** [widthInSpaces] is ignored for [ScoreLayout.SINGLE_LINE]. */
    fun engrave(score: Score, layout: ScoreLayout, widthInSpaces: Float): EngravedScore {
        val measures = score.measures
        val plans = measures.map(MeasurePlanner::plan)
        val limit = widthInSpaces.takeIf { it.isFinite() } ?: 0f
        val builders = ArrayList<SystemBuilder>()
        var first = 0
        while (first < measures.size) {
            val end = if (layout == ScoreLayout.SINGLE_LINE) measures.size else systemEnd(measures, plans, first, limit)
            val justifyTo = (limit - RIGHT_MARGIN).takeIf { layout == ScoreLayout.WRAPPED && end < measures.size }
            builders += buildSystem(measures, plans, first, end, justifyTo)
            first = end
        }
        addTies(score, builders)
        return EngravedScore(builders.map { it.build(it.endX + RIGHT_MARGIN) })
    }

    private fun systemEnd(measures: List<Measure>, plans: List<MeasurePlan>, first: Int, limit: Float): Int {
        fun widthOf(index: Int) = (prefixFor(measures, index, index == first)?.width ?: 0f) + plans[index].let { it.leadIn + it.stretchableWidth }
        var x = STAFF_LEFT + widthOf(first)
        var end = first + 1
        while (end < measures.size && x + widthOf(end) + RIGHT_MARGIN <= limit) {
            x += widthOf(end)
            end++
        }
        return end
    }

    /** Stretches the column spacing so that the system's last barline lands on [justifyTo]; never compresses. */
    private fun buildSystem(measures: List<Measure>, plans: List<MeasurePlan>, first: Int, end: Int, justifyTo: Float?): SystemBuilder {
        val prefixes = (first until end).map { prefixFor(measures, it, it == first) }
        val stretch = if (justifyTo == null) {
            1f
        } else {
            val fixed = prefixes.sumOf { (it?.width ?: 0f).toDouble() } + (first until end).sumOf { plans[it].leadIn.toDouble() }
            val stretchable = (first until end).sumOf { plans[it].stretchableWidth.toDouble() }
            max(1f, ((justifyTo - STAFF_LEFT - fixed) / stretchable).toFloat())
        }

        val builder = SystemBuilder(first)
        builder.startAt(STAFF_LEFT)
        builder.addConnectingBarline(STAFF_LEFT)
        builder.addBrace()
        builder.addMeasureNumber(first + 1)
        var barlineX = STAFF_LEFT
        for (index in first until end) {
            val plan = plans[index]
            val prefix = prefixes[index - first]
            prefix?.layout(builder, barlineX)
            val contentStart = barlineX + (prefix?.width ?: 0f)
            val xs = plan.columnX(contentStart, stretch)
            builder.addMeasure(plan, contentStart, xs)
            barlineX = xs.last()
            if (index == measures.lastIndex) builder.addFinalBarline(barlineX) else builder.addConnectingBarline(barlineX)
        }
        return builder
    }

    private fun prefixFor(measures: List<Measure>, index: Int, systemStart: Boolean): Prefix? {
        val measure = measures[index]
        val previous = measures.getOrNull(index - 1)
        val keyChanged = systemStart || previous?.key != measure.key
        val time = measure.time.takeIf { it != previous?.time }
        val shownFifths = if (keyChanged) measure.key.fifths else 0
        return if (systemStart || shownFifths != 0 || time != null) Prefix(systemStart, shownFifths, time) else null
    }

    /** Clef, key signature and time signature at the start of a system or after a change. */
    private class Prefix(val clef: Boolean, val fifths: Int, val time: TimeSignature?) {
        val width: Float = layout(null, 0f)

        /** Draws into [builder] unless it is null; returns the width used. */
        fun layout(builder: SystemBuilder?, x0: Float): Float {
            var x = x0 + PADDING
            if (clef) {
                builder?.addClefs(x)
                x += CLEF_WIDTH + GAP
            }
            val keyCount = KeyAccidentals.count(fifths)
            if (keyCount > 0) {
                builder?.addKeySignature(fifths, x)
                x += keyCount * KEY_ACCIDENTAL_WIDTH + GAP
            }
            if (time != null) {
                builder?.addTimeSignature(time, x)
                x += timeSignatureWidth(time) + GAP
            }
            return x - x0
        }

        private companion object {
            const val PADDING = 0.8f
            const val GAP = 0.6f
            const val CLEF_WIDTH = 2.8f
            const val KEY_ACCIDENTAL_WIDTH = 1.1f
        }
    }

    private const val TIME_DIGIT_WIDTH = 1.88f

    private fun digitCount(number: Int) = number.toString().length

    private fun timeSignatureWidth(time: TimeSignature) = max(digitCount(time.beats), digitCount(time.beatType)) * TIME_DIGIT_WIDTH

    private fun SystemBuilder.addClefs(x: Float) {
        glyph(Smufl.G_CLEF, x, Staff.TREBLE_TOP + 3f, null) // origin on the G line
        glyph(Smufl.F_CLEF, x, Staff.BASS_TOP + 1f, null) // origin on the F line
    }

    private fun SystemBuilder.addKeySignature(fifths: Int, x: Float) {
        val accidental = Smufl.accidental(if (fifths > 0) 1 else -1)
        for (hand in Hand.entries) {
            for (i in 0 until KeyAccidentals.count(fifths)) {
                glyph(accidental, x + i * 1.1f, Staff.y(hand, KeyAccidentals.position(hand, fifths, i)), null)
            }
        }
    }

    /** SMuFL time signature digits have their origin at their vertical centre. */
    private fun SystemBuilder.addTimeSignature(time: TimeSignature, x: Float) {
        val width = timeSignatureWidth(time)
        for (hand in Hand.entries) {
            addDigits(time.beats, x, width, Staff.top(hand) + 1f)
            addDigits(time.beatType, x, width, Staff.top(hand) + 3f)
        }
    }

    private fun SystemBuilder.addDigits(number: Int, x: Float, width: Float, y: Float) {
        val digits = number.toString()
        val start = x + (width - digits.length * TIME_DIGIT_WIDTH) / 2
        digits.forEachIndexed { i, digit -> glyph(Smufl.timeSigDigit(digit - '0'), start + i * TIME_DIGIT_WIDTH, y, null) }
    }

    private fun SystemBuilder.addBrace() {
        // The brace glyph is four spaces tall; scaling it makes it span both staves.
        glyph(Smufl.BRACE, BRACE_X, Staff.BOTTOM, null, scale = Staff.BOTTOM / NotationMetrics.GLYPH_FONT_SIZE)
    }

    private fun SystemBuilder.addMeasureNumber(number: Int) {
        number.toString().forEachIndexed { i, digit ->
            val x = STAFF_LEFT + MEASURE_NUMBER_X + i * MEASURE_NUMBER_DIGIT_WIDTH
            glyph(Smufl.tupletDigit(digit - '0'), x, MEASURE_NUMBER_BASELINE, null, scale = MEASURE_NUMBER_SCALE)
        }
    }

    private fun SystemBuilder.addConnectingBarline(x: Float) = line(x, Staff.TREBLE_TOP, x, Staff.BOTTOM, BARLINE_THICKNESS, null)

    private fun SystemBuilder.addFinalBarline(x: Float) {
        val thickCentre = x - FINAL_BARLINE_THICKNESS / 2
        line(thickCentre, Staff.TREBLE_TOP, thickCentre, Staff.BOTTOM, FINAL_BARLINE_THICKNESS, null)
        val thinX = thickCentre - FINAL_BARLINE_THICKNESS / 2 - FINAL_BARLINE_GAP
        line(thinX, Staff.TREBLE_TOP, thinX, Staff.BOTTOM, BARLINE_THICKNESS, null)
    }

    /** A tie that crosses a system break is drawn as a partial tie at the end of one system and the start of the next. */
    private fun addTies(score: Score, builders: List<SystemBuilder>) {
        val headOf = arrayOfNulls<SystemBuilder.Head>(score.notes.size)
        val systemOf = IntArray(score.notes.size)
        builders.forEachIndexed { system, builder ->
            for (head in builder.heads) {
                headOf[head.noteId] = head
                systemOf[head.noteId] = system
            }
        }
        val openTies = HashMap<Int, Int>()
        for (note in score.notes) {
            val key = note.hand.ordinal * 128 + note.pitch
            if (note.tieStop) {
                val from = openTies.remove(key)
                val start = from?.let { headOf[it] }
                val stop = headOf[note.id]
                if (from != null && start != null && stop != null) {
                    val hand = note.hand
                    val startSystem = builders[systemOf[from]]
                    if (systemOf[from] == systemOf[note.id]) {
                        startSystem.addTie(start.x + TIE_INSET, stop.x - TIE_INSET, start, hand)
                    } else {
                        startSystem.addTie(start.x + TIE_INSET, startSystem.endX - TIE_END_INSET, start, hand)
                        val stopSystem = builders[systemOf[note.id]]
                        stopSystem.addTie(stopSystem.contentStartX, stop.x - TIE_INSET, stop, hand)
                    }
                }
            }
            if (note.tieStart) openTies[key] = note.id
        }
    }

    /** The curve opens away from the stem, so it hangs below stem-up notes. */
    private fun SystemBuilder.addTie(x1: Float, x2: Float, head: SystemBuilder.Head, hand: Hand) {
        val side = if (head.stemUp) 1f else -1f
        val bulge = min(TIE_MAX_BULGE, TIE_BASE_BULGE + TIE_BULGE_PER_SPACE * (x2 - x1))
        tie(x1, x2, head.y + side * TIE_OFFSET, side * bulge, hand)
    }
}
