package com.openpiano.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetectFormatTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun ascii(text: String) = text.toByteArray(Charsets.ISO_8859_1)

    @Test
    fun midiMagic_isMidi() {
        assertEquals(ImportFormat.MIDI, detectFormat(null, ascii("MThd") + bytes(0, 0, 0, 6)))
    }

    @Test
    fun zipMagic_isMxl() {
        assertEquals(ImportFormat.MXL, detectFormat(null, bytes(0x50, 0x4B, 0x03, 0x04, 0)))
    }

    @Test
    fun riffWave_isAudio() {
        assertEquals(ImportFormat.AUDIO, detectFormat(null, ascii("RIFF") + bytes(1, 2, 3, 4) + ascii("WAVE")))
    }

    @Test
    fun riffWithoutWave_isNotAudio() {
        assertNull(detectFormat(null, ascii("RIFF") + bytes(1, 2, 3, 4) + ascii("AVI ")))
    }

    @Test
    fun oggMagic_isAudio() {
        assertEquals(ImportFormat.AUDIO, detectFormat(null, ascii("OggS") + bytes(0)))
    }

    @Test
    fun id3Magic_isAudio() {
        assertEquals(ImportFormat.AUDIO, detectFormat(null, ascii("ID3") + bytes(4, 0)))
    }

    @Test
    fun mpegFrameSync_isAudio() {
        assertEquals(ImportFormat.AUDIO, detectFormat(null, bytes(0xFF, 0xFB, 0x90)))
    }

    @Test
    fun xmlDeclaration_isMusicXml() {
        assertEquals(ImportFormat.MUSICXML, detectFormat(null, ascii("<?xml version=\"1.0\"?>")))
    }

    @Test
    fun byteOrderMarkAndWhitespaceBeforeXml_isMusicXml() {
        assertEquals(ImportFormat.MUSICXML, detectFormat(null, bytes(0xEF, 0xBB, 0xBF, 0x0D, 0x0A, 0x20) + ascii("<score-partwise>")))
    }

    @Test
    fun utf16XmlWithByteOrderMark_isMusicXml() {
        assertEquals(ImportFormat.MUSICXML, detectFormat(null, "<?xml version=\"1.0\"?>".toByteArray(Charsets.UTF_16LE).let { bytes(0xFF, 0xFE) + it }))
        assertEquals(ImportFormat.MUSICXML, detectFormat(null, "<?xml version=\"1.0\"?>".toByteArray(Charsets.UTF_16BE).let { bytes(0xFE, 0xFF) + it }))
        assertEquals(ImportFormat.MUSICXML, detectFormat("score.xml", "<?xml?>".toByteArray(Charsets.UTF_16)))
    }

    @Test
    fun realMpegSync_isStillAudio() {
        assertEquals(ImportFormat.AUDIO, detectFormat("a.xml", bytes(0xFF, 0xFB, 0x90, 0x00)))
    }

    @Test
    fun contentWinsOverExtension() {
        assertEquals(ImportFormat.MIDI, detectFormat("song.mp3", ascii("MThd")))
    }

    @Test
    fun unknownContent_fallsBackToExtension() {
        val head = bytes(1, 2, 3, 4)
        assertEquals(ImportFormat.MUSICXML, detectFormat("a.xml", head))
        assertEquals(ImportFormat.MUSICXML, detectFormat("a.MusicXML", head))
        assertEquals(ImportFormat.MXL, detectFormat("a.mxl", head))
        assertEquals(ImportFormat.MIDI, detectFormat("a.mid", head))
        assertEquals(ImportFormat.MIDI, detectFormat("a.midi", head))
        assertEquals(ImportFormat.AUDIO, detectFormat("a.mp3", head))
        assertEquals(ImportFormat.AUDIO, detectFormat("a.wav", head))
        assertEquals(ImportFormat.AUDIO, detectFormat("a.OGG", head))
    }

    @Test
    fun unsupportedContentAndExtension_isNull() {
        assertNull(detectFormat("notes.txt", ascii("hello")))
        assertNull(detectFormat(null, bytes(1, 2, 3)))
        assertNull(detectFormat("noextension", ByteArray(0)))
    }
}
