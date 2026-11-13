package com.openpiano.importer

import com.openpiano.data.PieceFormat
import com.openpiano.domain.model.Score
import java.io.File

/** Parses a stored piece file back into a [Score]. */
object ScoreLoader {
    private const val SNIFF_SIZE = 4

    fun load(file: File, format: PieceFormat, fallbackTitle: String): Score = when (format) {
        PieceFormat.MIDI -> MidiToScore.convert(MidiFileParser.parse(file.readBytes()), fallbackTitle)
        PieceFormat.MUSICXML -> loadMusicXml(file, fallbackTitle)
    }

    private fun loadMusicXml(file: File, fallbackTitle: String): Score {
        val isArchive = file.inputStream().use { detectFormat(null, it.readNBytes(SNIFF_SIZE)) } == ImportFormat.MXL
        return file.inputStream().use { input ->
            MusicXmlParser.parse(if (isArchive) MxlReader.extractRootFile(input).inputStream() else input, fallbackTitle)
        }
    }
}
