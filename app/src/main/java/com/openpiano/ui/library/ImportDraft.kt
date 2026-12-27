package com.openpiano.ui.library

import android.net.Uri
import com.openpiano.importer.ImportFormat

enum class DraftSlot { MusicXml, Midi }

/** A picked score file; [format] was detected from its content. [uri] is kept as text so plain JVM tests can build one. */
data class DraftFile(val uri: String, val fileName: String?, val format: ImportFormat)

/** The song being set up in the import sheet. When both files are present the MusicXML drives the score. */
data class ImportDraft(
    val musicXml: DraftFile? = null,
    val midi: DraftFile? = null,
    val name: String = "",
    val iconUri: Uri? = null,
) {
    val canImport: Boolean get() = (musicXml != null || midi != null) && name.isNotBlank()

    fun without(slot: DraftSlot): ImportDraft = when (slot) {
        DraftSlot.MusicXml -> copy(musicXml = null)
        DraftSlot.Midi -> copy(midi = null)
    }
}

/**
 * Puts [file] in the slot its content belongs to, replacing what was there, and names a still unnamed song after it.
 * Returns null for a file that is not a score.
 */
fun ImportDraft.withFile(file: DraftFile): ImportDraft? {
    val placed = when (file.format) {
        ImportFormat.MUSICXML, ImportFormat.MXL -> copy(musicXml = file)
        ImportFormat.MIDI -> copy(midi = file)
        ImportFormat.AUDIO -> return null
    }
    return if (name.isBlank()) placed.copy(name = suggestedImportName(file.fileName)) else placed
}
