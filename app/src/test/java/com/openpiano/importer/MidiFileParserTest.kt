package com.openpiano.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MidiFileParserTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun int16(value: Int) = bytes(value shr 8, value)

    private fun int32(value: Int) = bytes(value shr 24, value shr 16, value shr 8, value)

    private fun chunk(type: String, body: ByteArray) = type.toByteArray(Charsets.ISO_8859_1) + int32(body.size) + body

    private fun smf(format: Int, division: Int, vararg tracks: ByteArray) =
        chunk("MThd", int16(format) + int16(tracks.size) + int16(division)) +
            tracks.fold(ByteArray(0)) { acc, track -> acc + chunk("MTrk", track) }

    private val endOfTrack = bytes(0x00, 0xFF, 0x2F, 0x00)

    private fun parseSingleTrack(vararg track: Int) = MidiFileParser.parse(smf(0, 96, bytes(*track) + endOfTrack)).tracks.single()

    @Test
    fun format0_isParsed() {
        val file = MidiFileParser.parse(smf(0, 96, bytes(0x00, 0x90, 0x3C, 0x40, 0x60, 0x80, 0x3C, 0x00) + endOfTrack))

        assertEquals(0, file.format)
        assertEquals(96, file.ticksPerQuarter)
        assertEquals(
            listOf(listOf(MidiEvent.NoteOn(0, 0, 60, 64), MidiEvent.NoteOff(96, 0, 60))),
            file.tracks,
        )
    }

    @Test
    fun format1_keepsTracksSeparate_andSkipsUnknownChunks() {
        val first = bytes(0x00, 0x90, 0x3C, 0x40, 0x10, 0x80, 0x3C, 0x00) + endOfTrack
        val second = bytes(0x05, 0x91, 0x40, 0x50, 0x10, 0x81, 0x40, 0x00) + endOfTrack
        val data = chunk("MThd", int16(1) + int16(2) + int16(480)) +
            chunk("MTrk", first) + chunk("XFIH", bytes(1, 2, 3)) + chunk("MTrk", second)

        val file = MidiFileParser.parse(data)

        assertEquals(1, file.format)
        assertEquals(
            listOf(
                listOf(MidiEvent.NoteOn(0, 0, 60, 64), MidiEvent.NoteOff(16, 0, 60)),
                listOf(MidiEvent.NoteOn(5, 1, 64, 80), MidiEvent.NoteOff(21, 1, 64)),
            ),
            file.tracks,
        )
    }

    @Test
    fun runningStatus_reusesThePreviousStatusByte() {
        val events = parseSingleTrack(0x00, 0x90, 0x3C, 0x40, 0x10, 0x3E, 0x40, 0x10, 0x3C, 0x00, 0x10, 0x3E, 0x00)

        assertEquals(
            listOf(
                MidiEvent.NoteOn(0, 0, 60, 64),
                MidiEvent.NoteOn(16, 0, 62, 64),
                MidiEvent.NoteOff(32, 0, 60),
                MidiEvent.NoteOff(48, 0, 62),
            ),
            events,
        )
    }

    @Test
    fun noteOnWithVelocityZero_isNoteOff() {
        val events = parseSingleTrack(0x00, 0x93, 0x3C, 0x40, 0x10, 0x93, 0x3C, 0x00)

        assertEquals(listOf(MidiEvent.NoteOn(0, 3, 60, 64), MidiEvent.NoteOff(16, 3, 60)), events)
    }

    @Test
    fun metaEvents_areDecoded() {
        val events = parseSingleTrack(
            0x00, 0xFF, 0x51, 0x03, 0x07, 0xA1, 0x20,
            0x00, 0xFF, 0x58, 0x04, 0x06, 0x03, 0x18, 0x08,
            0x00, 0xFF, 0x59, 0x02, 0xFD, 0x00,
            0x00, 0xFF, 0x03, 0x04, 'T'.code, 'e'.code, 's'.code, 't'.code,
            0x00, 0xFF, 0x01, 0x03, 'a'.code, 'b'.code, 'c'.code,
        )

        assertEquals(
            listOf(
                MidiEvent.Tempo(0, 500_000),
                MidiEvent.TimeSig(0, 6, 8),
                MidiEvent.KeySig(0, -3),
                MidiEvent.TrackName(0, "Test"),
            ),
            events,
        )
    }

    @Test
    fun keySignatureOutsideSevenAccidentals_isIgnored() {
        val events = parseSingleTrack(0x00, 0xFF, 0x59, 0x02, 0x08, 0x00, 0x00, 0xFF, 0x59, 0x02, 0xF8, 0x00)

        assertEquals(emptyList<MidiEvent>(), events)
    }

    @Test
    fun sysexAndOtherChannelEvents_areSkippedByLength() {
        val events = parseSingleTrack(
            0x00, 0xF0, 0x03, 0x7E, 0x7F, 0xF7,
            0x00, 0xF7, 0x02, 0x01, 0x02,
            0x00, 0xC0, 0x05,
            0x00, 0xB0, 0x07, 0x64,
            0x00, 0xE0, 0x00, 0x40,
            0x00, 0xD0, 0x30,
            0x00, 0x90, 0x3C, 0x40,
        )

        assertEquals(listOf<MidiEvent>(MidiEvent.NoteOn(0, 0, 60, 64)), events)
    }

    @Test
    fun variableLengthQuantities_withSeveralBytes() {
        val events = parseSingleTrack(0x81, 0x00, 0x90, 0x3C, 0x40, 0xFF, 0x7F, 0x80, 0x3C, 0x00)

        assertEquals(
            listOf(MidiEvent.NoteOn(128, 0, 60, 64), MidiEvent.NoteOff(128 + 16_383, 0, 60)),
            events,
        )
    }

    @Test
    fun truncatedData_throwsImportException() {
        val full = smf(0, 96, bytes(0x00, 0x90, 0x3C, 0x40, 0x60, 0x80, 0x3C, 0x00) + endOfTrack)

        for (length in 0 until full.size) {
            assertThrows("length $length", ImportException::class.java) { MidiFileParser.parse(full.copyOf(length)) }
        }
    }

    @Test
    fun eventCutOffInsideAChunk_throwsImportException() {
        assertThrows(ImportException::class.java) { MidiFileParser.parse(smf(0, 96, bytes(0x00, 0x90, 0x3C))) }
        assertThrows(ImportException::class.java) { MidiFileParser.parse(smf(0, 96, bytes(0x00, 0xFF, 0x03, 0x05, 0x41))) }
        assertThrows(ImportException::class.java) { MidiFileParser.parse(smf(0, 96, bytes(0x80, 0x80, 0x80, 0x80, 0x01))) }
    }

    @Test
    fun dataWithoutStatusByte_throwsImportException() {
        assertThrows(ImportException::class.java) { MidiFileParser.parse(smf(0, 96, bytes(0x00, 0x3C, 0x40))) }
    }

    @Test
    fun notAMidiFile_throwsImportException() {
        assertThrows(ImportException::class.java) { MidiFileParser.parse("RIFF....WAVE".toByteArray()) }
    }

    @Test
    fun format2_throwsImportException() {
        assertThrows(ImportException::class.java) { MidiFileParser.parse(smf(2, 96, endOfTrack)) }
    }

    @Test
    fun smpteDivision_throwsImportException() {
        assertThrows(ImportException::class.java) { MidiFileParser.parse(smf(0, 0xE728, endOfTrack)) }
    }
}
