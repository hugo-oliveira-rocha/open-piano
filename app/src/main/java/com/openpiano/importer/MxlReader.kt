package com.openpiano.importer

import org.w3c.dom.Element
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/** Reads the score document out of a compressed MusicXML (.mxl) archive. */
object MxlReader {
    private const val CONTAINER_PATH = "META-INF/container.xml"

    fun extractRootFile(input: InputStream): ByteArray {
        val entries = readEntries(input)
        val rootPath = entries[CONTAINER_PATH]?.let(::rootFilePath)
        return rootPath?.let(entries::get)
            ?: entries.entries.firstOrNull { (name, _) -> isScoreCandidate(name) }?.value
            ?: throw ImportException("The compressed MusicXML file contains no score")
    }

    private fun readEntries(input: InputStream): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        try {
            ZipInputStream(input).use { zip ->
                generateSequence { zip.nextEntry }
                    .filterNot { it.isDirectory }
                    .forEach { entries[it.name] = zip.readBytes() }
            }
        } catch (e: ZipException) {
            throw ImportException("The compressed MusicXML file is corrupt", e)
        }
        return entries
    }

    private fun rootFilePath(container: ByteArray): String? =
        (parseXml(container.inputStream()).getElementsByTagName("rootfile").item(0) as? Element)
            ?.getAttribute("full-path")
            ?.takeIf { it.isNotEmpty() }

    private fun isScoreCandidate(name: String): Boolean {
        val lower = name.lowercase()
        return !name.startsWith("META-INF/") && (lower.endsWith(".xml") || lower.endsWith(".musicxml"))
    }
}
