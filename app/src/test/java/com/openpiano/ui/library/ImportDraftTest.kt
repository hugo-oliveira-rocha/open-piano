package com.openpiano.ui.library

import com.openpiano.importer.ImportFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportDraftTest {
    private fun file(name: String, format: ImportFormat) = DraftFile("content://files/$name", name, format)

    private val xml = file("Nocturne.musicxml", ImportFormat.MUSICXML)
    private val mxl = file("Nocturne.mxl", ImportFormat.MXL)
    private val midi = file("Nocturne take 2.mid", ImportFormat.MIDI)

    @Test
    fun musicXmlAndMxl_goToMusicXmlSlot() {
        assertEquals(xml, ImportDraft().withFile(xml)?.musicXml)
        assertEquals(mxl, ImportDraft().withFile(mxl)?.musicXml)
        assertNull(ImportDraft().withFile(mxl)?.midi)
    }

    @Test
    fun midi_goesToMidiSlot() {
        val draft = ImportDraft().withFile(midi)
        assertEquals(midi, draft?.midi)
        assertNull(draft?.musicXml)
    }

    @Test
    fun audio_isRejected() {
        assertNull(ImportDraft().withFile(file("take.mp3", ImportFormat.AUDIO)))
    }

    @Test
    fun bothSlots_canBeFilled() {
        val draft = ImportDraft().withFile(xml)!!.withFile(midi)!!
        assertEquals(xml, draft.musicXml)
        assertEquals(midi, draft.midi)
    }

    @Test
    fun sameKind_replacesPreviousFile() {
        assertEquals(mxl, ImportDraft().withFile(xml)!!.withFile(mxl)!!.musicXml)
    }

    @Test
    fun blankName_isFilledFromFirstFile() {
        val draft = ImportDraft().withFile(midi)!!.withFile(xml)!!
        assertEquals("Nocturne take 2", draft.name)
    }

    @Test
    fun typedName_isKept() {
        assertEquals("My song", ImportDraft(name = "My song").withFile(xml)!!.name)
    }

    @Test
    fun without_clearsOnlyThatSlot() {
        val draft = ImportDraft().withFile(xml)!!.withFile(midi)!!.without(DraftSlot.MusicXml)
        assertNull(draft.musicXml)
        assertEquals(midi, draft.midi)
    }

    @Test
    fun canImport_needsFileAndName() {
        assertFalse(ImportDraft(name = "Song").canImport)
        assertFalse(ImportDraft(midi = midi, name = "  ").canImport)
        assertTrue(ImportDraft(midi = midi, name = "Song").canImport)
        assertTrue(ImportDraft(musicXml = xml, name = "Song").canImport)
    }
}
