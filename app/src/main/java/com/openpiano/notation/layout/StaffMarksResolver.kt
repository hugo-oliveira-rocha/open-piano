package com.openpiano.notation.layout

import com.openpiano.domain.model.Clef
import com.openpiano.domain.model.ClefChange
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.OctaveShift
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.StaffMarks
import com.openpiano.domain.model.defaultClef

/**
 * Completes the marks of a score so that the engraver never has to guess: the source's own marks win, and what it
 * does not say is chosen to keep notes near the staff. Both choices are two-state Viterbi searches, so a mark is
 * only changed when the ledger lines it saves outweigh the cost of reading another one.
 */
internal object StaffMarksResolver {
    // Costs are integers so that equally good paths compare as exactly equal.

    /** Clef choice: cost of one ledger line on one note. */
    private const val CLEF_LEDGER_COST = 2

    /** Clef choice: extra cost per non-empty measure outside the hand's normal clef. */
    private const val OTHER_CLEF_BIAS = 1

    /** Clef choice: a change is worth it from 12 saved ledger lines, so a round trip needs 24. */
    private const val CLEF_CHANGE_COST = 24

    /**
     * Clef choice: extra cost of opening in the other clef, so that a few low right-hand or high left-hand notes
     * are read on ledger lines: it has to save more than three.
     */
    private const val OTHER_CLEF_OPENING_COST = 6

    /** Ledger lines that are still comfortable to read; only those beyond are a reason to shift. */
    private const val READABLE_LEDGERS = 3

    /** 8va choice: cost per onset of each ledger line beyond [READABLE_LEDGERS]. */
    private const val EXCESS_LEDGER_COST = 20

    /** 8va choice: cost per onset of each ledger line, which lets a shift that is open cover high neighbours. */
    private const val SHIFT_LEDGER_COST = 2

    /**
     * 8va choice: cost of each shifted onset. Above [READABLE_LEDGERS] times [SHIFT_LEDGER_COST], so that readable
     * notes alone never start a shift, however many there are.
     */
    private const val SHIFTED_BIAS = 7

    /**
     * 8va choice: cost of starting and of ending a shift. The pair is repaid by four onsets on four ledger lines,
     * and not by two on five.
     */
    private const val SHIFT_SWITCH_COST = 41

    private const val UNREACHABLE = Int.MAX_VALUE

    fun resolve(score: Score): StaffMarks {
        val notesByHand = score.notes.groupBy { it.hand }
        val clefs = ArrayList<ClefChange>()
        val shifts = ArrayList<OctaveShift>()
        for (hand in Hand.entries) {
            val notes = notesByHand[hand].orEmpty()
            val marks = score.staffMarks
            val handClefs = if (marks != null) {
                fileClefs(hand, marks.clefs)
            } else {
                automaticClefs(hand, notes, score)
            }
            clefs += handClefs
            shifts += marks?.octaveShifts?.filter { it.hand == hand }.orEmpty()
                .ifEmpty { automaticShifts(hand, notes, handClefs) }
        }
        return StaffMarks(clefs.sortedBy { it.tick }, shifts.sortedBy { it.startTick })
    }

    private fun fileClefs(hand: Hand, clefs: List<ClefChange>): List<ClefChange> {
        val own = clefs.filter { it.hand == hand }
        return if (own.firstOrNull()?.tick == 0) own else listOf(ClefChange(0, hand, hand.defaultClef)) + own
    }

    /** One clef per measure; state 0 is the hand's normal clef. */
    private fun automaticClefs(hand: Hand, notes: List<NoteEvent>, score: Score): List<ClefChange> {
        val normal = hand.defaultClef
        val choices = arrayOf(normal, if (normal == Clef.TREBLE) Clef.BASS else Clef.TREBLE)
        val measureNotes = score.measures.map { measure -> measure.notes.filter { it.hand == hand } }
        val tieEnds = notes.filter { it.tieStart }.mapTo(HashSet()) { it.startTick + it.durationTicks }
        val tied = BooleanArray(score.measures.size) { i ->
            val barline = score.measures[i].startTick
            barline in tieEnds || measureNotes[i].any { it.tieStop && it.startTick == barline }
        }

        // The first measure with notes sets the opening clef, also when empty measures precede it.
        val path = cheapestPath(
            size = score.measures.size,
            cost = { i, state ->
                val ledgers = measureNotes[i].sumOf { ledgerLines(Staff.position(it.spelling, choices[state])) }
                val bias = if (state != 0 && measureNotes[i].isNotEmpty()) OTHER_CLEF_BIAS else 0
                ledgers * CLEF_LEDGER_COST + bias
            },
            transition = { i, from, to ->
                when {
                    from == to -> 0
                    tied[i] -> UNREACHABLE
                    else -> CLEF_CHANGE_COST
                }
            },
            startCost = { state -> state * OTHER_CLEF_OPENING_COST },
        )

        val changes = arrayListOf(ClefChange(0, hand, choices[path.firstOrNull() ?: 0]))
        for (i in 1 until path.size) {
            if (path[i] != path[i - 1]) changes += ClefChange(score.measures[i].startTick, hand, choices[path[i]])
        }
        return changes
    }

    /** One decision per onset; state 1 is shifted, 8va in a treble clef and 8vb in a bass clef. */
    private fun automaticShifts(hand: Hand, notes: List<NoteEvent>, clefs: List<ClefChange>): List<OctaveShift> {
        // Notes come sorted by start tick, so the groups are in time order.
        val onsets = notes.groupBy { it.startTick }.entries.toList()
        val ticks = IntArray(onsets.size) { onsets[it].key }

        // The index in [clefs] of the clef in force at each onset.
        val segment = IntArray(onsets.size)
        var clef = 0
        for (i in ticks.indices) {
            while (clef + 1 < clefs.size && clefs[clef + 1].tick <= ticks[i]) clef++
            segment[i] = clef
        }
        fun octaves(i: Int) = if (clefs[segment[i]].clef == Clef.TREBLE) 1 else -1

        // True where a tie, possibly held under other voices' notes, joins an onset to the one before it.
        val tied = BooleanArray(onsets.size)
        var tiedUntil = -1
        for (i in ticks.indices) {
            tied[i] = tiedUntil >= ticks[i]
            for (note in onsets[i].value) {
                if (note.tieStart) tiedUntil = maxOf(tiedUntil, note.startTick + note.durationTicks)
            }
        }

        val path = cheapestPath(
            size = onsets.size,
            cost = { i, state ->
                val written = clefs[segment[i]].clef
                // A written octave is seven staff positions.
                val shift = state * octaves(i) * 7
                val ledgers = onsets[i].value.maxOf { ledgerLines(Staff.position(it.spelling, written) - shift) }
                (ledgers - READABLE_LEDGERS).coerceAtLeast(0) * EXCESS_LEDGER_COST +
                    ledgers * SHIFT_LEDGER_COST + state * SHIFTED_BIAS
            },
            transition = { i, from, to ->
                val newClef = segment[i] != segment[i - 1]
                when {
                    // A shift never extends over a clef change, so a tie across one leaves both sides unshifted.
                    newClef && tied[i] -> if (from == 0 && to == 0) 0 else UNREACHABLE
                    newClef -> (from + to) * SHIFT_SWITCH_COST
                    from == to -> 0
                    tied[i] -> UNREACHABLE
                    else -> SHIFT_SWITCH_COST
                }
            },
            startCost = { state -> state * SHIFT_SWITCH_COST },
            endCost = { state -> state * SHIFT_SWITCH_COST },
        )

        val shifts = ArrayList<OctaveShift>()
        var first = 0
        while (first < onsets.size) {
            if (path[first] == 0) {
                first++
                continue
            }
            var next = first
            var end = 0
            while (next < onsets.size && path[next] == 1 && segment[next] == segment[first]) {
                end = maxOf(end, onsets[next].value.maxOf { it.startTick + it.durationTicks })
                next++
            }
            val nextOnset = ticks.getOrNull(next) ?: end
            val nextClef = clefs.getOrNull(segment[first] + 1)?.tick ?: end
            shifts += OctaveShift(ticks[first], minOf(end, nextOnset, nextClef), hand, octaves(first))
            first = next
        }
        return shifts
    }

    private fun ledgerLines(position: Int): Int = when {
        position >= 10 -> (position - 8) / 2
        position <= -2 -> -position / 2
        else -> 0
    }

    /**
     * The cheapest sequence of [size] states, each 0 or 1. [transition] prices the step into item `i`,
     * [startCost] the state of the first item and [endCost] that of the last. Of equally cheap paths, the one that changes state latest
     * is taken, which puts a change after empty measures on the measure that needs it.
     */
    private fun cheapestPath(
        size: Int,
        cost: (i: Int, state: Int) -> Int,
        transition: (i: Int, from: Int, to: Int) -> Int,
        startCost: (state: Int) -> Int,
        endCost: (state: Int) -> Int = { 0 },
    ): IntArray {
        if (size == 0) return IntArray(0)
        var total = IntArray(2) { startCost(it) + cost(0, it) }
        val previous = Array(size) { IntArray(2) }
        for (i in 1 until size) {
            total = IntArray(2) { to ->
                fun via(from: Int): Int {
                    val step = transition(i, from, to)
                    return if (step == UNREACHABLE || total[from] == UNREACHABLE) UNREACHABLE else total[from] + step
                }
                val stay = via(to)
                val change = via(1 - to)
                val from = if (change != UNREACHABLE && change <= stay) 1 - to else to
                previous[i][to] = from
                val best = if (from == to) stay else change
                if (best == UNREACHABLE) UNREACHABLE else best + cost(i, to)
            }
        }
        fun finished(state: Int) = if (total[state] == UNREACHABLE) UNREACHABLE else total[state] + endCost(state)
        val path = IntArray(size)
        path[size - 1] = if (finished(1) < finished(0)) 1 else 0
        for (i in size - 1 downTo 1) path[i - 1] = previous[i][path[i]]
        return path
    }
}
