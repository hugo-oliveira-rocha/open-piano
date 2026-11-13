package com.openpiano.importer

sealed interface MidiEvent {
    /** Absolute, in the file's own ticks. */
    val tick: Int

    data class NoteOn(override val tick: Int, val channel: Int, val pitch: Int, val velocity: Int) : MidiEvent
    data class NoteOff(override val tick: Int, val channel: Int, val pitch: Int) : MidiEvent
    data class Tempo(override val tick: Int, val microsPerQuarter: Int) : MidiEvent
    data class TimeSig(override val tick: Int, val numerator: Int, val denominator: Int) : MidiEvent
    data class KeySig(override val tick: Int, val fifths: Int) : MidiEvent
    data class TrackName(override val tick: Int, val name: String) : MidiEvent
}

class MidiFile(val format: Int, val ticksPerQuarter: Int, val tracks: List<List<MidiEvent>>)

/** Parses Standard MIDI Files of format 0 and 1 with metrical time division. */
object MidiFileParser {
    private const val META = 0xFF
    private const val SYSEX = 0xF0
    private const val SYSEX_ESCAPE = 0xF7
    private const val SMPTE_DIVISION_FLAG = 0x8000

    fun parse(bytes: ByteArray): MidiFile {
        val reader = ByteReader(bytes)
        if (reader.readString(4) != "MThd") throw ImportException("The file is not a MIDI file")
        val header = reader.slice(reader.readInt(4))
        val format = header.readInt(2)
        header.skip(2) // Track count: unreliable in the wild, the chunks themselves are authoritative.
        val division = header.readInt(2)
        if (format > 1) throw ImportException("MIDI format $format is not supported")
        if (division and SMPTE_DIVISION_FLAG != 0) throw ImportException("SMPTE time division is not supported")
        if (division == 0) throw ImportException("Invalid MIDI time division")

        val tracks = mutableListOf<List<MidiEvent>>()
        while (reader.hasRemaining) {
            val type = reader.readString(4)
            val chunk = reader.slice(reader.readInt(4))
            if (type == "MTrk") tracks += parseTrack(chunk)
        }
        if (tracks.isEmpty()) throw ImportException("The MIDI file contains no tracks")
        return MidiFile(format, division, tracks)
    }

    private fun parseTrack(reader: ByteReader): List<MidiEvent> {
        val events = mutableListOf<MidiEvent>()
        var tick = 0
        var runningStatus = 0
        while (reader.hasRemaining) {
            tick += reader.readVariableLength()
            val status = if (reader.peek() >= 0x80) {
                reader.readByte()
            } else {
                runningStatus.takeIf { it != 0 } ?: throw ImportException("Invalid MIDI data: missing status byte")
            }
            when (status) {
                META -> {
                    runningStatus = 0
                    val type = reader.readByte()
                    readMeta(tick, type, reader.readBytes(reader.readVariableLength()))?.let(events::add)
                }
                SYSEX, SYSEX_ESCAPE -> {
                    runningStatus = 0
                    reader.skip(reader.readVariableLength())
                }
                in 0xF1..0xFE -> throw ImportException("Unsupported MIDI status byte")
                else -> {
                    runningStatus = status
                    readChannelEvent(tick, status, reader)?.let(events::add)
                }
            }
        }
        return events
    }

    private fun readChannelEvent(tick: Int, status: Int, reader: ByteReader): MidiEvent? {
        val channel = status and 0x0F
        val kind = status shr 4
        val data1 = reader.readByte()
        val data2 = if (kind == 0xC || kind == 0xD) 0 else reader.readByte()
        return when (kind) {
            0x9 -> if (data2 == 0) MidiEvent.NoteOff(tick, channel, data1) else MidiEvent.NoteOn(tick, channel, data1, data2)
            0x8 -> MidiEvent.NoteOff(tick, channel, data1)
            else -> null
        }
    }

    private fun readMeta(tick: Int, type: Int, data: ByteArray): MidiEvent? = when {
        type == 0x03 -> MidiEvent.TrackName(tick, data.toString(Charsets.UTF_8))
        type == 0x51 && data.size == 3 ->
            MidiEvent.Tempo(tick, data.fold(0) { acc, byte -> (acc shl 8) or (byte.toInt() and 0xFF) })
        // Denominators beyond 2^6 are not musically meaningful and would only break measure arithmetic.
        type == 0x58 && data.size >= 2 && data[0] > 0 && data[1] in 0..6 ->
            MidiEvent.TimeSig(tick, data[0].toInt(), 1 shl data[1].toInt())
        type == 0x59 && data.isNotEmpty() && data[0] in -7..7 -> MidiEvent.KeySig(tick, data[0].toInt())
        else -> null
    }

    private class ByteReader(private val bytes: ByteArray, private var position: Int = 0, private val end: Int = bytes.size) {
        val hasRemaining: Boolean get() = position < end

        fun peek(): Int = if (hasRemaining) bytes[position].toInt() and 0xFF else throw truncated()

        fun readByte(): Int = peek().also { position++ }

        fun readInt(byteCount: Int): Int = (0 until byteCount).fold(0) { acc, _ -> (acc shl 8) or readByte() }

        fun readVariableLength(): Int {
            var value = 0
            repeat(4) {
                val byte = readByte()
                value = (value shl 7) or (byte and 0x7F)
                if (byte and 0x80 == 0) return value
            }
            throw ImportException("Invalid MIDI data: variable-length value too long")
        }

        fun readString(length: Int): String = readBytes(length).toString(Charsets.ISO_8859_1)

        fun readBytes(length: Int): ByteArray = bytes.copyOfRange(position, position + checkAvailable(length)).also { position += length }

        fun skip(length: Int) {
            position += checkAvailable(length)
        }

        /** Consumes [length] bytes and returns a reader limited to them. */
        fun slice(length: Int): ByteReader {
            checkAvailable(length)
            return ByteReader(bytes, position, position + length).also { position += length }
        }

        private fun checkAvailable(length: Int): Int {
            if (length < 0 || length > end - position) throw truncated()
            return length
        }

        private fun truncated() = ImportException("The MIDI file is truncated or corrupt")
    }
}
