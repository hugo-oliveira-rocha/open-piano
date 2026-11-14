package com.openpiano.transport

import com.openpiano.domain.model.TempoMap
import kotlin.math.roundToLong

/** A loop in tempo-map time (nanoseconds at tempo scale 1.0), start inclusive, end exclusive. */
internal class LoopRange(val startNanos: Long, val endNanos: Long) {
    val lengthNanos: Long get() = endNanos - startNanos
}

/**
 * Immutable description of the clock. Positions are expressed in "map nanos": nanoseconds along
 * the tempo map at scale 1.0. The unwrapped map position advances linearly with wall time; a loop
 * only folds it back when a tick position is wanted.
 */
internal data class ClockState(
    val running: Boolean,
    val scale: Double,
    val anchorNanos: Long,
    val anchorMapNanos: Long,
    /** Loop wraps that happened before the anchor. */
    val iterationBase: Int,
    val loop: LoopRange?,
) {
    /** Position ignoring the loop, so it keeps growing past the loop end. */
    fun mapNanosAt(nowNanos: Long): Long =
        if (running) anchorMapNanos + ((nowNanos - anchorNanos) * scale).roundToLong() else anchorMapNanos

    /** Wall-clock time at which [mapNanosAt] reaches [mapNanos] under this state. */
    fun wallNanosAt(mapNanos: Long): Long = anchorNanos + ((mapNanos - anchorMapNanos) / scale).roundToLong()

    fun wrappedMapNanosAt(nowNanos: Long): Long {
        val position = mapNanosAt(nowNanos)
        return if (loop == null || position < loop.endNanos) {
            position
        } else {
            loop.startNanos + (position - loop.endNanos) % loop.lengthNanos
        }
    }

    fun iterationAt(nowNanos: Long): Int {
        val position = mapNanosAt(nowNanos)
        return if (loop == null || position < loop.endNanos) {
            iterationBase
        } else {
            iterationBase + ((position - loop.endNanos) / loop.lengthNanos + 1).toInt()
        }
    }

    /** The same moving position, re-anchored at [nowNanos] with the loop already folded in. */
    fun reanchoredAt(nowNanos: Long): ClockState = copy(
        anchorNanos = nowNanos,
        anchorMapNanos = wrappedMapNanosAt(nowNanos),
        iterationBase = iterationAt(nowNanos),
    )
}

/**
 * The single musical time source. Readers never lock: all state is one immutable [ClockState]
 * swapped through a volatile field. Mutators are serialised with a lock so concurrent changes
 * from the UI, MIDI and scheduler threads cannot lose each other.
 *
 * Every mutator takes the wall-clock time of the change so the position stays continuous.
 * A loop wraps the position seamlessly at its end; a position before the loop start plays through
 * to the loop end first.
 */
class TransportClock(private val tempoMap: TempoMap) {
    @Volatile
    internal var state = ClockState(
        running = false,
        scale = 1.0,
        anchorNanos = 0,
        anchorMapNanos = tempoMap.tickToNanos(0.0),
        iterationBase = 0,
        loop = null,
    )
        private set

    val isRunning: Boolean get() = state.running

    /** 1.0 = written tempo. */
    val tempoScale: Double get() = state.scale

    @Synchronized
    fun setTempoScale(scale: Double, nowNanos: Long) {
        require(scale > 0.0) { "tempoScale must be positive" }
        state = state.reanchoredAt(nowNanos).copy(scale = scale)
    }

    /** Resumes from the current position. */
    @Synchronized
    fun start(nowNanos: Long) {
        if (state.running) return
        state = state.copy(running = true, anchorNanos = nowNanos)
    }

    /** Freezes the position. */
    @Synchronized
    fun pause(nowNanos: Long) {
        if (!state.running) return
        state = state.reanchoredAt(nowNanos).copy(running = false)
    }

    /** Works while running or paused; [tick] may be negative for a count-in. */
    @Synchronized
    fun seek(tick: Double, nowNanos: Long) {
        state = state.copy(anchorNanos = nowNanos, anchorMapNanos = tempoMap.tickToNanos(tick), iterationBase = 0)
    }

    /** Loops [startTick, endTick). Resets [iterationAt] to 0. */
    @Synchronized
    fun setLoop(startTick: Int, endTick: Int, nowNanos: Long) {
        require(startTick in 0 until endTick) { "loop needs 0 <= startTick < endTick" }
        val loop = LoopRange(tempoMap.tickToNanos(startTick.toDouble()), tempoMap.tickToNanos(endTick.toDouble()))
        state = state.reanchoredAt(nowNanos).copy(loop = loop, iterationBase = 0)
    }

    @Synchronized
    fun clearLoop(nowNanos: Long) {
        state = state.reanchoredAt(nowNanos).copy(loop = null, iterationBase = 0)
    }

    fun tickAt(nowNanos: Long): Double = tempoMap.nanosToTick(state.wrappedMapNanosAt(nowNanos))

    /** Wall-clock time at which the clock, as it is set now, reaches [tick]; loops are not taken into account. */
    fun wallNanosAt(tick: Double): Long = state.wallNanosAt(tempoMap.tickToNanos(tick))

    /** Loop wraps since the last seek or setLoop; 0 without a loop. */
    fun iterationAt(nowNanos: Long): Int = state.iterationAt(nowNanos)
}
