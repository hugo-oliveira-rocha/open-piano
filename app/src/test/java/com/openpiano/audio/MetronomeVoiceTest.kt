package com.openpiano.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MetronomeVoiceTest {
    private val sampleRate = 48_000
    private val voice = MetronomeVoice(sampleRate)

    private fun render(frames: Int): FloatArray = FloatArray(frames).also { voice.render(it, 0, frames) }

    private fun freshAccentClick(frames: Int): FloatArray {
        val other = MetronomeVoice(sampleRate)
        other.trigger(accent = true)
        return FloatArray(frames).also { other.render(it, 0, frames) }
    }

    private fun peak(samples: FloatArray): Float = samples.maxOf { abs(it) }

    @Test
    fun beforeTrigger_isSilent() {
        assertEquals(0f, peak(render(4_800)), 0f)
    }

    @Test
    fun click_isShort() {
        voice.trigger(accent = false)
        assertTrue(peak(render(sampleRate / 10)) > 0.01f)
        assertEquals(0f, peak(render(sampleRate / 10)), 0f)
    }

    @Test
    fun click_isContinuousAcrossRenderCalls() {
        voice.trigger(accent = true)
        val whole = freshAccentClick(1_000)
        val parts = render(300) + render(700)
        assertTrue(whole.indices.all { whole[it] == parts[it] })
    }

    @Test
    fun accent_isLouderThanNormalClick() {
        voice.trigger(accent = false)
        val normal = peak(render(sampleRate / 10))
        voice.trigger(accent = true)
        val accent = peak(render(sampleRate / 10))
        assertTrue(accent > normal)
    }

    @Test
    fun render_addsToExistingContent() {
        voice.trigger(accent = true)
        val out = FloatArray(100) { 0.5f }
        voice.render(out, 0, 100)
        val expected = freshAccentClick(100)
        for (i in out.indices) assertEquals(0.5f + expected[i], out[i], 1e-6f)
    }
}
