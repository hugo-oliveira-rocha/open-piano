package com.openpiano.session

import com.openpiano.audio.AudioEngine
import com.openpiano.data.ChannelSettings
import com.openpiano.domain.model.Hand
import com.openpiano.midi.MidiConnectionManager
import com.openpiano.transport.PlaybackSink
import kotlin.math.roundToInt

/**
 * Routes what the scheduler plays: the metronome always sounds on the phone; auto-played notes go to the keyboard when
 * it has an output port and [playOnPhone] is off, and to the phone's synth otherwise. Called from the playback thread.
 */
internal class SessionSink(
    private val audioEngine: AudioEngine,
    private val midiConnectionManager: MidiConnectionManager,
    private val pianoChannel: () -> ChannelSettings,
    private val playOnPhone: () -> Boolean,
) : PlaybackSink {
    override fun noteOn(pitch: Int, velocity: Int, hand: Hand, atNanos: Long) {
        val piano = pianoChannel()
        if (piano.muted) return
        if (hasKeyboardOutput()) {
            val scaled = (velocity * piano.volume).roundToInt().coerceIn(1, MAX_VELOCITY)
            // The phone's metronome is heard after its output latency, so the keyboard's notes wait as long.
            midiConnectionManager.sendNoteOn(pitch, scaled, atNanos + audioEngine.outputLatencyNanos)
        } else {
            audioEngine.noteOn(pitch, velocity, atNanos)
        }
    }

    override fun noteOff(pitch: Int, hand: Hand, atNanos: Long) {
        if (hasKeyboardOutput()) {
            midiConnectionManager.sendNoteOff(pitch, atNanos + audioEngine.outputLatencyNanos)
        } else {
            audioEngine.noteOff(pitch, atNanos)
        }
    }

    override fun click(accent: Boolean, atNanos: Long) = audioEngine.click(accent, atNanos)

    override fun allNotesOff() {
        audioEngine.allNotesOff()
        midiConnectionManager.sendAllNotesOff()
    }

    private fun hasKeyboardOutput() = !playOnPhone() && midiConnectionManager.connection.value?.output != null

    private companion object {
        const val MAX_VELOCITY = 127
    }
}
