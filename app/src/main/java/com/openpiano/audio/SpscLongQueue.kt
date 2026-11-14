package com.openpiano.audio

import java.util.concurrent.atomic.AtomicLong

/**
 * Lock-free ring buffer of longs for exactly one producer thread and one consumer thread.
 * [capacity] must be a power of two. [Long.MIN_VALUE] is reserved as [EMPTY] and cannot be stored.
 *
 * With several producer threads the callers must serialise [offer] themselves (see AudioEngine);
 * the consumer side never needs a lock.
 */
class SpscLongQueue(private val capacity: Int) {
    private val mask = capacity - 1L
    private val slots = LongArray(capacity)

    /** Next slot to read; written by the consumer only. */
    private val head = AtomicLong()

    /** Next slot to write; written by the producer only. Publishing it releases the slot contents. */
    private val tail = AtomicLong()

    init {
        require(capacity > 0 && capacity and (capacity - 1) == 0) { "capacity must be a power of two" }
    }

    fun offer(value: Long): Boolean {
        val t = tail.get()
        if (t + 1 - head.get() > capacity) return false
        slots[(t and mask).toInt()] = value
        tail.set(t + 1)
        return true
    }

    /** Stores both values or neither, so the consumer never sees half of a pair. */
    fun offer(first: Long, second: Long): Boolean {
        val t = tail.get()
        if (t + 2 - head.get() > capacity) return false
        slots[(t and mask).toInt()] = first
        slots[((t + 1) and mask).toInt()] = second
        tail.set(t + 2)
        return true
    }

    /** Returns the oldest value, or [EMPTY] when there is none. */
    fun poll(): Long {
        val h = head.get()
        if (h == tail.get()) return EMPTY
        val value = slots[(h and mask).toInt()]
        head.set(h + 1)
        return value
    }

    companion object {
        const val EMPTY = Long.MIN_VALUE
    }
}
