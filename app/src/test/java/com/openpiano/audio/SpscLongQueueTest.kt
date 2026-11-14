package com.openpiano.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class SpscLongQueueTest {
    @Test
    fun poll_onEmptyQueue_returnsEmpty() {
        assertEquals(SpscLongQueue.EMPTY, SpscLongQueue(4).poll())
    }

    @Test
    fun values_comeOutInFifoOrder() {
        val queue = SpscLongQueue(8)
        for (value in 1L..5L) assertTrue(queue.offer(value))
        for (value in 1L..5L) assertEquals(value, queue.poll())
        assertEquals(SpscLongQueue.EMPTY, queue.poll())
    }

    @Test
    fun offer_whenFull_returnsFalseUntilSpaceIsFreed() {
        val queue = SpscLongQueue(4)
        for (value in 1L..4L) assertTrue(queue.offer(value))
        assertFalse(queue.offer(5))
        assertEquals(1L, queue.poll())
        assertTrue(queue.offer(5))
        assertFalse(queue.offer(6))
    }

    @Test
    fun indices_wrapAroundManyTimes() {
        val queue = SpscLongQueue(4)
        for (value in 0L until 1_000L) {
            assertTrue(queue.offer(value))
            assertEquals(value, queue.poll())
        }
    }

    @Test
    fun offerPair_storesBothOrNeither() {
        val queue = SpscLongQueue(4)
        assertTrue(queue.offer(1, 2))
        assertTrue(queue.offer(3))
        assertFalse(queue.offer(4, 5))
        assertEquals(1L, queue.poll())
        assertEquals(2L, queue.poll())
        assertTrue(queue.offer(4, 5))
        assertEquals(3L, queue.poll())
        assertEquals(4L, queue.poll())
        assertEquals(5L, queue.poll())
    }

    @Test
    fun producerAndConsumerThreads_preserveOrder() {
        val queue = SpscLongQueue(64)
        val count = 200_000L
        val producer = thread {
            for (value in 1L..count) {
                while (!queue.offer(value)) Thread.onSpinWait()
            }
        }
        var expected = 1L
        while (expected <= count) {
            val value = queue.poll()
            if (value == SpscLongQueue.EMPTY) {
                Thread.onSpinWait()
                continue
            }
            assertEquals(expected, value)
            expected++
        }
        producer.join()
    }
}
