package com.openpiano.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val TABLE_SIZE = 2048
private const val PARTIALS = 6

/** One period of a sine plus a guard element so linear interpolation can read index + 1. */
private val SINE_TABLE = FloatArray(TABLE_SIZE + 1) { sin(2.0 * PI * it / TABLE_SIZE).toFloat() }

/**
 * Additive piano-like synthesiser: a few slightly inharmonic partials read from a shared sine
 * table, each with its own exponential decay. Used from the audio thread only.
 *
 * Voice state lives in parallel primitive arrays that are allocated once, so [noteOn],
 * [noteOff], [sustain] and [render] never allocate.
 */
class PianoSynth(private val sampleRate: Int, private val maxVoices: Int = 32) {
    private val voicePitch = IntArray(maxVoices)
    private val voiceState = IntArray(maxVoices)
    private val voicePartials = IntArray(maxVoices)
    private val attackGain = DoubleArray(maxVoices)
    private val releaseGain = DoubleArray(maxVoices)

    // Per partial, indexed voice * PARTIALS + partial. Phase is a fraction of one period.
    private val phase = DoubleArray(maxVoices * PARTIALS)
    private val phaseStep = DoubleArray(maxVoices * PARTIALS)
    private val amplitude = DoubleArray(maxVoices * PARTIALS)
    private val decay = DoubleArray(maxVoices * PARTIALS)

    private val attackStep = 1.0 / (ATTACK_SECONDS * sampleRate)

    /** Per-sample multiplier that reaches -60 dB after [RELEASE_SECONDS]. */
    private val releaseDecay = 10.0.pow(-3.0 / (RELEASE_SECONDS * sampleRate))
    private var pedalDown = false

    fun noteOn(pitch: Int, velocity: Int) {
        val voice = allocateVoice(pitch)
        val base = voice * PARTIALS
        val wasFree = voiceState[voice] == FREE
        val oldLevel = if (wasFree) 0.0 else level(voice)
        val strength = velocity.coerceIn(1, 127) / 127.0
        val loudness = OUTPUT_GAIN * strength.pow(1.5)
        val fundamental = 440.0 * 2.0.pow((pitch - 69) / 12.0)
        val inharmonicity = BASE_INHARMONICITY * 2.0.pow((pitch - 60) / 12.0)
        // Low notes ring longer.
        val decaySeconds = BASE_DECAY_SECONDS * 2.0.pow((60 - pitch) / 24.0)
        var count = 0
        while (count < PARTIALS) {
            val n = count + 1
            val frequency = fundamental * n * sqrt(1.0 + inharmonicity * n * n)
            if (frequency >= sampleRate / 2.0) break
            val i = base + count
            if (wasFree) phase[i] = 0.0
            phaseStep[i] = frequency / sampleRate
            // Soft notes are darker: higher partials fall off faster with lower velocity.
            amplitude[i] = loudness * PARTIAL_WEIGHTS[count] * strength.pow(BRIGHTNESS * count)
            decay[i] = exp(-(1.0 + DECAY_SLOPE * count) / (decaySeconds * sampleRate))
            count++
        }
        voicePartials[voice] = count
        voicePitch[voice] = pitch
        voiceState[voice] = HELD
        releaseGain[voice] = 1.0
        // Start the attack at the old voice's level so stealing a sounding voice does not click.
        attackGain[voice] = if (count > 0) min(1.0, oldLevel / amplitude[base]) else 0.0
    }

    fun noteOff(pitch: Int) {
        for (v in 0 until maxVoices) {
            if (voiceState[v] == HELD && voicePitch[v] == pitch) {
                voiceState[v] = if (pedalDown) SUSTAINED else RELEASING
            }
        }
    }

    fun sustain(down: Boolean) {
        pedalDown = down
        if (down) return
        for (v in 0 until maxVoices) {
            if (voiceState[v] == SUSTAINED) voiceState[v] = RELEASING
        }
    }

    fun allNotesOff() {
        pedalDown = false
        for (v in 0 until maxVoices) {
            if (voiceState[v] != FREE) voiceState[v] = RELEASING
        }
    }

    /** Adds [frames] mono samples into [out] starting at [offset]. */
    fun render(out: FloatArray, offset: Int, frames: Int) {
        for (v in 0 until maxVoices) {
            if (voiceState[v] != FREE) renderVoice(v, out, offset, frames)
        }
    }

    private fun renderVoice(voice: Int, out: FloatArray, offset: Int, frames: Int) {
        val base = voice * PARTIALS
        val end = base + voicePartials[voice]
        val releasing = voiceState[voice] == RELEASING
        var attack = attackGain[voice]
        var release = releaseGain[voice]
        for (i in offset until offset + frames) {
            var sum = 0.0
            for (p in base until end) {
                var current = phase[p] + phaseStep[p]
                if (current >= 1.0) current -= 1.0
                phase[p] = current
                val position = current * TABLE_SIZE
                val index = position.toInt()
                val low = SINE_TABLE[index]
                sum += (low + (SINE_TABLE[index + 1] - low) * (position - index)) * amplitude[p]
                amplitude[p] *= decay[p]
            }
            out[i] += (sum * attack * release).toFloat()
            if (attack < 1.0) attack = min(1.0, attack + attackStep)
            if (releasing) release *= releaseDecay
        }
        attackGain[voice] = attack
        releaseGain[voice] = release
        if (end == base || amplitude[base] * release < SILENCE) voiceState[voice] = FREE
    }

    private fun level(voice: Int): Double = amplitude[voice * PARTIALS] * attackGain[voice] * releaseGain[voice]

    /** Same pitch first, then a free voice, else the quietest one. */
    private fun allocateVoice(pitch: Int): Int {
        var free = -1
        var quietest = 0
        var quietestLevel = Double.MAX_VALUE
        for (v in 0 until maxVoices) {
            if (voiceState[v] == FREE) {
                if (free < 0) free = v
                continue
            }
            if (voicePitch[v] == pitch) return v
            val level = level(v)
            if (level < quietestLevel) {
                quietest = v
                quietestLevel = level
            }
        }
        return if (free >= 0) free else quietest
    }

    private companion object {
        const val FREE = 0
        const val HELD = 1

        /** Key released while the pedal is down: keeps ringing until pedal-up. */
        const val SUSTAINED = 2
        const val RELEASING = 3

        const val ATTACK_SECONDS = 0.004
        const val RELEASE_SECONDS = 0.15
        const val BASE_DECAY_SECONDS = 4.0
        const val DECAY_SLOPE = 1.5
        const val BASE_INHARMONICITY = 0.0001
        const val BRIGHTNESS = 0.5
        const val OUTPUT_GAIN = 0.25

        /** Amplitude below which a voice frees itself (-80 dB). */
        const val SILENCE = 1e-4
        val PARTIAL_WEIGHTS = doubleArrayOf(1.0, 0.45, 0.2, 0.08, 0.04, 0.02)
    }
}
