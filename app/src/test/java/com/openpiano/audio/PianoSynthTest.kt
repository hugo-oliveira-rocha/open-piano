package com.openpiano.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PianoSynthTest {
    private val sampleRate = 48_000
    private val synth = PianoSynth(sampleRate)

    private fun PianoSynth.renderFrames(frames: Int): FloatArray = FloatArray(frames).also { render(it, 0, frames) }

    private fun peak(samples: FloatArray): Float = samples.maxOf { abs(it) }

    private fun FloatArray.lastTenth(): FloatArray = copyOfRange(size - size / 10, size)

    @Test
    fun beforeAnyNote_isSilent() {
        assertEquals(0f, peak(synth.renderFrames(sampleRate)), 0f)
    }

    @Test
    fun noteOn_producesFiniteBoundedSound() {
        synth.noteOn(60, 127)
        val samples = synth.renderFrames(sampleRate)
        assertTrue(samples.all { it.isFinite() })
        assertTrue(peak(samples) > 0.05f)
        assertTrue(peak(samples) <= 1f)
    }

    @Test
    fun render_addsToExistingContent() {
        synth.noteOn(60, 100)
        val out = FloatArray(1_000) { 0.5f }
        synth.render(out, 0, 1_000)
        val expected = PianoSynth(sampleRate).also { it.noteOn(60, 100) }.renderFrames(1_000)
        for (i in out.indices) assertEquals(0.5f + expected[i], out[i], 1e-6f)
    }

    @Test
    fun a4_hasFundamentalNear440Hz() {
        synth.noteOn(69, 100)
        val samples = synth.renderFrames(sampleRate)
        val crossings = (1 until samples.size).count { samples[it - 1] < 0f && samples[it] >= 0f }
        assertEquals(440.0, crossings.toDouble(), 440.0 * 0.03)
    }

    @Test
    fun noteOff_decaysToSilenceWhileHeldNoteKeepsSounding() {
        val held = PianoSynth(sampleRate)
        held.noteOn(60, 100)
        synth.noteOn(60, 100)
        synth.renderFrames(sampleRate / 10)
        held.renderFrames(sampleRate / 10)
        synth.noteOff(60)
        assertTrue(peak(synth.renderFrames(sampleRate).lastTenth()) < 1e-3f)
        assertTrue(peak(held.renderFrames(sampleRate).lastTenth()) > 0.02f)
    }

    @Test
    fun sustainPedal_keepsReleasedNoteSoundingUntilPedalUp() {
        synth.sustain(true)
        synth.noteOn(60, 100)
        synth.noteOff(60)
        assertTrue(peak(synth.renderFrames(sampleRate / 2).lastTenth()) > 0.02f)
        synth.sustain(false)
        assertTrue(peak(synth.renderFrames(sampleRate).lastTenth()) < 1e-3f)
    }

    @Test
    fun moreNotesThanVoices_staysBounded() {
        val voices = 8
        val small = PianoSynth(sampleRate, maxVoices = voices)
        for (pitch in 40 until 40 + voices * 3) small.noteOn(pitch, 127)
        val samples = small.renderFrames(sampleRate / 2)
        assertTrue(samples.all { it.isFinite() })
        assertTrue(peak(samples) <= voices)
    }

    @Test
    fun allNotesOff_silencesQuickly() {
        for (pitch in 60..64) synth.noteOn(pitch, 100)
        synth.renderFrames(sampleRate / 10)
        synth.allNotesOff()
        synth.renderFrames(sampleRate / 2)
        assertEquals(0f, peak(synth.renderFrames(sampleRate / 10)), 1e-4f)
    }

    @Test
    fun output_isIndependentOfRenderChunking() {
        val chunked = PianoSynth(sampleRate)
        for (s in listOf(synth, chunked)) {
            s.noteOn(48, 90)
            s.noteOn(72, 120)
        }
        val whole = synth.renderFrames(10_000)
        val parts = FloatArray(10_000)
        var offset = 0
        while (offset < parts.size) {
            val frames = minOf(37, parts.size - offset)
            chunked.render(parts, offset, frames)
            offset += frames
        }
        for (i in whole.indices) assertEquals(whole[i], parts[i], 1e-5f)
    }
}
