package com.openpiano.transport

import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread

/** Drives [PlaybackScheduler.pump] about every 10 ms on a dedicated daemon thread. */
class PlaybackRunner(private val scheduler: PlaybackScheduler) {
    private var worker: Thread? = null

    @Synchronized
    fun start() {
        if (worker != null) return
        worker = thread(isDaemon = true, name = "OpenPiano-Playback") {
            while (!Thread.currentThread().isInterrupted) {
                scheduler.pump(System.nanoTime())
                LockSupport.parkNanos(PUMP_INTERVAL_NANOS)
            }
        }
    }

    @Synchronized
    fun stop() {
        worker?.interrupt()
        worker?.join()
        worker = null
    }

    private companion object {
        const val PUMP_INTERVAL_NANOS = 10_000_000L
    }
}
