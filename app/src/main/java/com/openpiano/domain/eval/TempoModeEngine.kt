package com.openpiano.domain.eval

import com.openpiano.domain.model.TempoMap
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Play mode: judges each press against the expected notes on pitch and timing, ignoring velocity and note length.
 * Every error is exactly one of [Verdict.WRONG_NOTE], [Verdict.EARLY] or [Verdict.LATE].
 *
 * A press matches an unmatched note of the same pitch within [EvalConfig.matchWindowNanos]. A press of any other
 * pitch is a wrong note: it consumes the nearest unmatched note (ties: closest pitch) only if one lies within
 * [EvalConfig.onTimeWindowNanos], i.e. the player hit the wrong key when a note was due; otherwise it is an extra
 * note and the expected notes stay available.
 *
 * A note that was never played is finalised as [Verdict.LATE] (a project decision so every error falls into
 * one of the three categories); such a miss carries an offset of 0.
 */
class TempoModeEngine(
    timeline: ChordTimeline,
    private val tempoMap: TempoMap,
    private val tempoScale: Double,
    private val config: EvalConfig = EvalConfig(),
) {
    private val expectedNotes = ArrayList<ExpectedNote>(timeline.noteCount)

    /** Real-time expected onset of each entry of [expectedNotes]; non-decreasing because chords are sorted. */
    private val expectedNanos = LongArray(timeline.noteCount)
    private val resolved = BooleanArray(timeline.noteCount)
    private val noteVerdicts = HashMap<Int, Verdict>()
    private val verdictCounts = IntArray(Verdict.entries.size)

    /** Moving lower bound for miss detection: every entry before it is resolved or already finalised. */
    private var missCursor = 0
    private var extraNotes = 0
    private var offsetSum = 0L
    private var offsetCount = 0

    init {
        require(tempoScale > 0.0) { "tempoScale must be positive" }
        var i = 0
        for (chord in timeline.chords) {
            val nanos = toRealNanos(chord.tick.toDouble())
            for (note in chord.notes) {
                expectedNotes += note
                expectedNanos[i++] = nanos
            }
        }
    }

    fun onNoteOn(pitch: Int, positionTick: Double): Judgement {
        val press = toRealNanos(positionTick)
        val candidates = (lowerBound(press - config.matchWindowNanos) until expectedNanos.size).asSequence()
            .takeWhile { expectedNanos[it] <= press + config.matchWindowNanos }
            .filter { !resolved[it] }

        val samePitch = candidates
            .filter { expectedNotes[it].pitch == pitch }
            .minByOrNull { abs(expectedNanos[it] - press) }
        if (samePitch != null) {
            val offset = press - expectedNanos[samePitch]
            offsetSum += offset
            offsetCount++
            return resolve(samePitch, verdictOf(offset), offset)
        }

        val intended = candidates.filter { abs(expectedNanos[it] - press) <= config.onTimeWindowNanos }.minWithOrNull(
            compareBy({ abs(expectedNanos[it] - press) }, { abs(expectedNotes[it].pitch - pitch) }),
        )
        if (intended != null) return resolve(intended, Verdict.WRONG_NOTE, press - expectedNanos[intended])

        extraNotes++
        verdictCounts[Verdict.WRONG_NOTE.ordinal]++
        return Judgement(Verdict.WRONG_NOTE, intArrayOf(), 0)
    }

    /**
     * The unplayed pitches of the earliest onset that still has one, from the on-time window in the past to the match
     * window ahead; empty when there is none. Changes nothing.
     */
    fun duePitches(positionTick: Double): Set<Int> {
        val position = toRealNanos(positionTick)
        var i = lowerBound(position - config.onTimeWindowNanos)
        while (i < expectedNanos.size && resolved[i]) i++
        if (i == expectedNanos.size || expectedNanos[i] > position + config.matchWindowNanos) return emptySet()
        val onset = expectedNanos[i]
        val pitches = mutableSetOf<Int>()
        while (i < expectedNanos.size && expectedNanos[i] == onset) {
            if (!resolved[i]) pitches += expectedNotes[i].pitch
            i++
        }
        return pitches
    }

    /** Finalises notes more than the match window in the past as missed; returns the newly finalised judgements. */
    fun advanceTo(positionTick: Double): List<Judgement> =
        finaliseMissesBefore(toRealNanos(positionTick) - config.matchWindowNanos)

    /** Finalises every remaining unmatched note as missed. */
    fun finish(): List<Judgement> = finaliseMissesBefore(Long.MAX_VALUE)

    fun reset() {
        resolved.fill(false)
        noteVerdicts.clear()
        verdictCounts.fill(0)
        missCursor = 0
        extraNotes = 0
        offsetSum = 0
        offsetCount = 0
    }

    fun report() = PerformanceReport(
        totalNotes = expectedNotes.size,
        correct = verdictCounts[Verdict.CORRECT.ordinal],
        wrongNotes = verdictCounts[Verdict.WRONG_NOTE.ordinal],
        early = verdictCounts[Verdict.EARLY.ordinal],
        late = verdictCounts[Verdict.LATE.ordinal],
        extraNotes = extraNotes,
        meanOffsetNanos = if (offsetCount == 0) 0 else offsetSum / offsetCount,
        noteVerdicts = noteVerdicts.toMap(),
    )

    private fun finaliseMissesBefore(limitNanos: Long): List<Judgement> {
        var misses: MutableList<Judgement>? = null
        while (missCursor < expectedNanos.size && expectedNanos[missCursor] < limitNanos) {
            if (!resolved[missCursor]) {
                misses = (misses ?: mutableListOf()).apply { add(resolve(missCursor, Verdict.LATE, 0)) }
            }
            missCursor++
        }
        return misses ?: emptyList()
    }

    private fun resolve(index: Int, verdict: Verdict, offsetNanos: Long): Judgement {
        resolved[index] = true
        verdictCounts[verdict.ordinal]++
        val noteIds = expectedNotes[index].noteIds
        noteIds.forEach { noteVerdicts[it] = verdict }
        return Judgement(verdict, noteIds, offsetNanos)
    }

    private fun verdictOf(offsetNanos: Long): Verdict = when {
        abs(offsetNanos) <= config.onTimeWindowNanos -> Verdict.CORRECT
        offsetNanos < 0 -> Verdict.EARLY
        else -> Verdict.LATE
    }

    private fun toRealNanos(tick: Double): Long = (tempoMap.tickToNanos(tick) / tempoScale).roundToLong()

    /** Index of the first expected note at or after [nanos]. */
    private fun lowerBound(nanos: Long): Int {
        var low = 0
        var high = expectedNanos.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (expectedNanos[mid] < nanos) low = mid + 1 else high = mid
        }
        return low
    }
}
