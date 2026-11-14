package com.openpiano.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Plays short pre-computed clicks. Used from the audio thread only. */
class MetronomeVoice(sampleRate: Int) {
    private val normalClick = buildClick(sampleRate, NORMAL_HZ, NORMAL_AMPLITUDE)
    private val accentClick = buildClick(sampleRate, ACCENT_HZ, ACCENT_AMPLITUDE)
    private var click = normalClick
    private var position = normalClick.size

    fun trigger(accent: Boolean) {
        click = if (accent) accentClick else normalClick
        position = 0
    }

    /** Adds the click into [out]. */
    fun render(out: FloatArray, offset: Int, frames: Int) {
        val count = minOf(frames, click.size - position)
        for (i in 0 until count) {
            out[offset + i] += click[position + i]
        }
        if (count > 0) position += count
    }

    private fun buildClick(sampleRate: Int, hz: Double, amplitude: Double): FloatArray =
        FloatArray((CLICK_SECONDS * sampleRate).toInt()) { i ->
            val seconds = i.toDouble() / sampleRate
            (amplitude * sin(2.0 * PI * hz * seconds) * exp(-seconds / DECAY_SECONDS)).toFloat()
        }

    private companion object {
        const val CLICK_SECONDS = 0.03
        const val DECAY_SECONDS = 0.005
        const val NORMAL_HZ = 1_000.0
        const val ACCENT_HZ = 1_600.0
        const val NORMAL_AMPLITUDE = 0.4
        const val ACCENT_AMPLITUDE = 0.8
    }
}
