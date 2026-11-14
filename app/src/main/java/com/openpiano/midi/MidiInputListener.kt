package com.openpiano.midi

/** Receives the keyboard's events. Callbacks run on the MIDI thread and must return quickly. */
interface MidiInputListener {
    fun onNoteOn(pitch: Int, velocity: Int, timestampNanos: Long)
    fun onNoteOff(pitch: Int, timestampNanos: Long)
    fun onSustain(down: Boolean, timestampNanos: Long)
}
