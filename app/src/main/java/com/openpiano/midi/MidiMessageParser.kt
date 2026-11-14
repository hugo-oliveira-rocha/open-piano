package com.openpiano.midi

private const val NOTE_OFF = 0x80
private const val NOTE_ON = 0x90
private const val CONTROL_CHANGE = 0xB0
private const val PROGRAM_CHANGE = 0xC0
private const val CHANNEL_PRESSURE = 0xD0
private const val SYSTEM_EXCLUSIVE = 0xF0
private const val REAL_TIME_MIN = 0xF8
private const val SUSTAIN_CONTROLLER = 64
private const val SUSTAIN_DOWN_THRESHOLD = 64

/**
 * Turns a raw MIDI byte stream into [MidiInputListener] events. Handles running status, real-time bytes
 * interleaved anywhere, and messages split across [feed] calls. Not thread-safe: feed it from one thread.
 */
class MidiMessageParser(private val listener: MidiInputListener) {
    /** Status byte of the message being assembled; 0 when stray data bytes must be ignored. */
    private var status = 0
    private var firstData = 0
    private var hasFirstData = false
    private var sustainDown = false

    fun feed(data: ByteArray, offset: Int, count: Int, timestampNanos: Long) {
        for (i in offset until offset + count) {
            val byte = data[i].toInt() and 0xFF
            when {
                byte >= REAL_TIME_MIN -> Unit
                byte >= SYSTEM_EXCLUSIVE -> status = 0 // Also skips SysEx payload, which arrives as data bytes.
                byte >= NOTE_OFF -> {
                    status = byte
                    hasFirstData = false
                }
                else -> onDataByte(byte, timestampNanos)
            }
        }
    }

    private fun onDataByte(byte: Int, timestampNanos: Long) {
        val kind = status and 0xF0
        when {
            status == 0 || kind == PROGRAM_CHANGE || kind == CHANNEL_PRESSURE -> return
            !hasFirstData -> {
                firstData = byte
                hasFirstData = true
                return
            }
        }
        hasFirstData = false
        when (kind) {
            NOTE_ON -> if (byte == 0) {
                listener.onNoteOff(firstData, timestampNanos)
            } else {
                listener.onNoteOn(firstData, byte, timestampNanos)
            }
            NOTE_OFF -> listener.onNoteOff(firstData, timestampNanos)
            CONTROL_CHANGE -> if (firstData == SUSTAIN_CONTROLLER) onSustainValue(byte, timestampNanos)
        }
    }

    private fun onSustainValue(value: Int, timestampNanos: Long) {
        val down = value >= SUSTAIN_DOWN_THRESHOLD
        if (down != sustainDown) {
            sustainDown = down
            listener.onSustain(down, timestampNanos)
        }
    }
}
