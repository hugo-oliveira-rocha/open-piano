package com.openpiano.transport

import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.Score

interface PlaybackSink {
    fun noteOn(pitch: Int, velocity: Int, hand: Hand, atNanos: Long)

    fun noteOff(pitch: Int, hand: Hand, atNanos: Long)

    fun click(accent: Boolean, atNanos: Long)

    fun allNotesOff()
}

/** Measures of count-in clicks laid out before the first downbeat. */
private const val MAX_COUNT_IN_MEASURES = 4

// Order matters: at the same tick note-offs come first so a repeated pitch is re-struck.
private const val OFF = 0
private const val CLICK = 1
private const val ON = 2

private const val TICK_BIAS = 1L shl 30
private const val AUTO_PLAY_VELOCITY = 80

/** Sortable key: tick (biased to stay positive), kind, hand ordinal, pitch or accent flag. */
private fun pack(tick: Int, kind: Int, hand: Int, data: Int): Long =
    ((tick + TICK_BIAS) shl 16) or (kind.toLong() shl 12) or (hand.toLong() shl 8) or data.toLong()

private fun tickOf(event: Long): Int = ((event shr 16) - TICK_BIAS).toInt()

private fun kindOf(event: Long): Int = ((event shr 12) and 0xF).toInt()

private fun handOf(event: Long): Int = ((event shr 8) and 0xF).toInt()

private fun dataOf(event: Long): Int = (event and 0xFF).toInt()

private fun buildTimeline(score: Score): LongArray = buildList {
    for (note in score.notes) {
        if (!note.tieStop) add(pack(note.startTick, ON, note.hand.ordinal, note.pitch))
        if (!note.tieStart) add(pack(note.startTick + note.durationTicks, OFF, note.hand.ordinal, note.pitch))
    }
    addClicks(score.measures)
}.toLongArray().apply { sort() }

/**
 * Clicks lie on a grid of beats around a downbeat; the beat [i] steps from it accents when
 * `i % beats == 0`. The first measure's grid is extended backwards for the count-in. A pickup
 * measure has its beats aligned to its end, so the grid's downbeat is the start of the next
 * measure and the pickup itself gets no accent.
 */
private fun MutableList<Long>.addClicks(measures: List<Measure>) {
    val first = measures.firstOrNull() ?: return
    val beats = first.time.beats
    val pickup = first.lengthTicks < first.time.ticksPerMeasure
    val downbeat = if (pickup) first.startTick + first.lengthTicks else first.startTick
    for (i in -beats * MAX_COUNT_IN_MEASURES until 0) {
        add(pack(downbeat + i * first.time.ticksPerBeat, CLICK, 0, if (i % beats == 0) 1 else 0))
    }
    for (measure in if (pickup) measures.drop(1) else measures) {
        for (beat in 0 until measure.time.beats) {
            val offset = beat * measure.time.ticksPerBeat
            if (offset < measure.lengthTicks) add(pack(measure.startTick + offset, CLICK, 0, if (beat == 0) 1 else 0))
        }
    }
}

/**
 * Turns the score into timed [PlaybackSink] calls shortly ahead of the clock.
 *
 * The event timeline is built once. [pump] walks the unwrapped map-time axis of the clock
 * (which keeps growing across loop wraps) from where the previous call stopped to
 * `now + LOOKAHEAD`, so no event is duplicated or missed whatever the pump interval. Each event
 * gets the exact wall-clock time at which the clock will reach it. Inside a loop, later
 * iterations replay the events of the loop range shifted onto the unwrapped axis, and notes
 * still sounding at the loop end are released at the wrap time.
 *
 * Count-in: when the clock starts before tick 0 the clicks continue on the beat grid and no notes
 * play. To count in before a later measure or loop, seek one measure before it and set
 * [notesFromTick] to the section's start tick: the previous measure's clicks act as the count-in
 * and its notes are not played. A tied chain starting before [notesFromTick] stays silent.
 *
 * [endTick] is the opposite bound: clicks and note-ons at or after it are not played, and every note still sounding
 * when the clock reaches it is released exactly then, once.
 *
 * The scheduler's position is only valid for the clock state it was pumped against: call
 * [reset] after seek, pause, loop change or tempo-scale change (not after start).
 *
 * [pump] and [reset] may be called from different threads.
 */
class PlaybackScheduler(score: Score, private val clock: TransportClock, private val sink: PlaybackSink) {
    /** Which hands the app plays by itself. */
    @Volatile
    var playRightHand = false

    @Volatile
    var playLeftHand = false

    @Volatile
    var metronomeEnabled = true

    /** Note-ons before this score tick are not played; clicks are unaffected. See the class KDoc. */
    @Volatile
    var notesFromTick = Int.MIN_VALUE

    /** Clicks and note-ons at or after this score tick are not played; see the class KDoc. */
    @Volatile
    var endTick = Int.MAX_VALUE

    private val tempoMap = score.tempoMap
    private val events = buildTimeline(score)
    private val eventNanos = LongArray(events.size) { score.tempoMap.tickToNanos(tickOf(events[it]).toDouble()) }

    /** Notes handed to the sink and not yet released, indexed hand * 128 + pitch. */
    private val sounding = BooleanArray(Hand.entries.size * 128)

    private var primed = false

    /** Whether the notes sounding at [endTick] were already released in this run. */
    private var endReleased = false

    /** First map position not yet scheduled. */
    private var cursor = 0L

    @Synchronized
    fun pump(nowNanos: Long) {
        val state = clock.state
        if (!state.running) return
        if (!primed) {
            // Start at the clock's anchor so a note exactly at the start is not lost to a late first
            // pump, but never replay more than one lookahead of the past.
            cursor = maxOf(state.anchorMapNanos, state.mapNanosAt(nowNanos - LOOKAHEAD_NANOS))
            primed = true
        }
        val until = state.mapNanosAt(nowNanos + LOOKAHEAD_NANOS) + 1
        while (cursor < until) {
            val loop = state.loop
            if (loop == null || cursor < loop.endNanos) {
                val end = if (loop == null) until else minOf(until, loop.endNanos)
                schedule(state, cursor, end, shift = 0)
                cursor = end
            } else {
                val wrapStart = loop.endNanos + (cursor - loop.endNanos) / loop.lengthNanos * loop.lengthNanos
                if (cursor == wrapStart) releaseAll(state.wallNanosAt(wrapStart))
                val end = minOf(until, wrapStart + loop.lengthNanos)
                val shift = wrapStart - loop.startNanos
                schedule(state, cursor - shift, end - shift, shift)
                cursor = end
            }
        }
    }

    /** Forgets the scheduling position and silences everything the sink was told to play. */
    @Synchronized
    fun reset() {
        primed = false
        endReleased = false
        sounding.fill(false)
        sink.allNotesOff()
    }

    /** Sends the events whose time lies in [fromNanos, toNanos), moved by [shift] onto the unwrapped axis. */
    private fun schedule(state: ClockState, fromNanos: Long, toNanos: Long, shift: Long) {
        val end = endTick
        val endNanos = if (end == Int.MAX_VALUE) Long.MAX_VALUE else tempoMap.tickToNanos(end.toDouble())
        if (!endReleased && endNanos in fromNanos until toNanos) {
            dispatchRange(state, fromNanos, endNanos, shift)
            releaseAll(state.wallNanosAt(endNanos + shift))
            endReleased = true
            dispatchRange(state, endNanos, toNanos, shift)
        } else {
            dispatchRange(state, fromNanos, toNanos, shift)
        }
    }

    private fun dispatchRange(state: ClockState, fromNanos: Long, toNanos: Long, shift: Long) {
        var i = firstEventAtOrAfter(fromNanos)
        while (i < events.size && eventNanos[i] < toNanos) {
            dispatch(events[i], state.wallNanosAt(eventNanos[i] + shift))
            i++
        }
    }

    private fun firstEventAtOrAfter(nanos: Long): Int {
        var low = 0
        var high = eventNanos.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (eventNanos[mid] < nanos) low = mid + 1 else high = mid
        }
        return low
    }

    private fun dispatch(event: Long, atNanos: Long) {
        val hand = handOf(event)
        val index = hand * 128 + dataOf(event)
        when (kindOf(event)) {
            ON -> if (isEnabled(hand) && tickOf(event) in notesFromTick until endTick) {
                sounding[index] = true
                sink.noteOn(dataOf(event), AUTO_PLAY_VELOCITY, Hand.entries[hand], atNanos)
            }
            // Released only if started, so toggling a hand mid-note never leaves a stuck note.
            OFF -> if (sounding[index]) {
                sounding[index] = false
                sink.noteOff(dataOf(event), Hand.entries[hand], atNanos)
            }
            CLICK -> if (metronomeEnabled && tickOf(event) < endTick) sink.click(dataOf(event) == 1, atNanos)
        }
    }

    private fun isEnabled(hand: Int): Boolean = if (hand == Hand.RIGHT.ordinal) playRightHand else playLeftHand

    private fun releaseAll(atNanos: Long) {
        for (index in sounding.indices) {
            if (!sounding[index]) continue
            sounding[index] = false
            sink.noteOff(index % 128, Hand.entries[index / 128], atNanos)
        }
    }

    private companion object {
        const val LOOKAHEAD_NANOS = 60_000_000L
    }
}
