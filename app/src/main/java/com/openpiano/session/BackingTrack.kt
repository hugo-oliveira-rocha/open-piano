package com.openpiano.session

/** The recording that accompanies Play takes; a [SessionController] only tells it where a take starts and when it ends. */
interface BackingTrack {
    /** Plays the recording in sync with the score: the clock reaches [tick] at [wallNanos], on the controller's time base. */
    fun startAt(tick: Int, wallNanos: Long, tempoScale: Double)

    fun stop()
}

/** Used when a piece has no backing track. */
object NoBackingTrack : BackingTrack {
    override fun startAt(tick: Int, wallNanos: Long, tempoScale: Double) = Unit

    override fun stop() = Unit
}
