package com.openpiano.notation.layout

import com.openpiano.domain.model.Clef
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
        val marks = StaffMarkIndex(StaffMarksResolver.resolve(score))
        val plans = measures.mapIndexed { i, measure -> MeasurePlanner.plan(measure, marks, measures.getOrNull(i + 1)?.startTick) }
        val limit = widthInSpaces.takeIf { it.isFinite() } ?: 0f
        val builders = ArrayList<SystemBuilder>()
        var first = 0
        while (first < measures.size) {
            val end = if (layout == ScoreLayout.SINGLE_LINE) measures.size else systemEnd(measures, plans, marks, first, limit)
            val justifyTo = (limit - RIGHT_MARGIN).takeIf { layout == ScoreLayout.WRAPPED && end < measures.size }
            builders += buildSystem(measures, plans, marks, first, end, justifyTo)
            first = end
        }
        val headOf = arrayOfNulls<SystemBuilder.Head>(score.notes.size)
        val systemOf = IntArray(score.notes.size)
        builders.forEachIndexed { system, builder ->
            for (head in builder.heads) {
                headOf[head.noteId] = head
                systemOf[head.noteId] = system
            }
        }
        addTies(score, builders, headOf, systemOf)
        addOctaveBrackets(marks.shifts, score.notes, builders, headOf, systemOf)
        return EngravedScore(builders.map { it.build(it.endX + RIGHT_MARGIN, marks) })
    }

    private fun systemEnd(measures: List<Measure>, plans: List<MeasurePlan>, marks: StaffMarkIndex, first: Int, limit: Float): Int {
        fun widthOf(index: Int): Float {
            val prefix = prefixFor(measures, marks, index, index == first)?.width ?: 0f
            return prefix + plans[index].let { it.leadIn + it.stretchableWidth + it.trailingRoom }
        }
        var x = STAFF_LEFT + widthOf(first)
        var end = first + 1
        while (end < measures.size && x + widthOf(end) + RIGHT_MARGIN <= limit) {
            x += widthOf(end)
            end++
        }
        return end
    }

    /** Stretches the column spacing so that the system's last barline lands on [justifyTo]; never compresses. */
    private fun buildSystem(
        measures: List<Measure>,
        plans: List<MeasurePlan>,
        marks: StaffMarkIndex,
        first: Int,
        end: Int,
        justifyTo: Float?,
    ): SystemBuilder {
        val prefixes = (first until end).map { prefixFor(measures, marks, it, it == first) }
        val stretch = if (justifyTo == null) {
            1f
        } else {
            val fixed = prefixes.sumOf { (it?.width ?: 0f).toDouble() } + (first until end).sumOf { (plans[it].leadIn + plans[it].trailingRoom).toDouble() }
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

    private fun prefixFor(measures: List<Measure>, marks: StaffMarkIndex, index: Int, systemStart: Boolean): Prefix? {
        val measure = measures[index]
        val previous = measures.getOrNull(index - 1)
        val keyChanged = systemStart || previous?.key != measure.key
        val time = measure.time.takeIf { it != previous?.time }
        val shownFifths = if (keyChanged) measure.key.fifths else 0
        if (!systemStart && shownFifths == 0 && time == null) return null
        val clefs = Hand.entries.map { marks.clefAt(it, measure.startTick) }
        return Prefix(systemStart, clefs, shownFifths, time)
    }

    /** Clef, key signature and time signature at the start of a system or after a change. */
    private class Prefix(
        val showClefs: Boolean,
        /** In force at the start of the measure, by Hand.ordinal; also places the key signature. */
        val clefs: List<Clef>,
        val fifths: Int,
        val time: TimeSignature?,
    ) {
        val width: Float = layout(null, 0f)

        /** Draws into [builder] unless it is null; returns the width used. */
        fun layout(builder: SystemBuilder?, x0: Float): Float {
            var x = x0 + PADDING
            if (showClefs) {
                for (hand in Hand.entries) builder?.addClef(hand, clefs[hand.ordinal], x, small = false)
                x += CLEF_WIDTH + GAP
            }
            val keyCount = KeyAccidentals.count(fifths)
            if (keyCount > 0) {
                builder?.addKeySignature(fifths, clefs, x)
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

    private fun SystemBuilder.addKeySignature(fifths: Int, clefs: List<Clef>, x: Float) {
        val accidental = Smufl.accidental(if (fifths > 0) 1 else -1)
        for (hand in Hand.entries) {
            for (i in 0 until KeyAccidentals.count(fifths)) {
                glyph(accidental, x + i * 1.1f, Staff.y(hand, KeyAccidentals.position(clefs[hand.ordinal], fifths, i)), null)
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
    private fun addTies(score: Score, builders: List<SystemBuilder>, headOf: Array<SystemBuilder.Head?>, systemOf: IntArray) {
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
                    if (systemOf[from] == systemOf[note.id] && start.y == stop.y) {
                        startSystem.addTie(start.x + TIE_INSET, stop.x - TIE_INSET, start, hand)
                    } else if (systemOf[from] == systemOf[note.id]) {
                        // An 8va or clef change between the two writes them at different heights.
                        val middle = (start.x + stop.x) / 2
                        startSystem.addTie(start.x + TIE_INSET, middle, start, hand)
                        startSystem.addTie(middle, stop.x - TIE_INSET, stop, hand)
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
