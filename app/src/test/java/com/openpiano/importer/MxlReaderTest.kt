package com.openpiano.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MxlReaderTest {
    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun extract(archive: ByteArray) = String(MxlReader.extractRootFile(archive.inputStream()))

    private val container = """
        <?xml version="1.0" encoding="UTF-8"?>
        <container><rootfiles>
            <rootfile full-path="score/main.xml" media-type="application/vnd.recordare.musicxml+xml"/>
        </rootfiles></container>
    """.trimIndent()

    @Test
    fun containerRootfile_isUsed() {
        val archive = zip(
            "decoy.xml" to "decoy",
            "META-INF/container.xml" to container,
            "score/main.xml" to "main",
        )

        assertEquals("main", extract(archive))
    }

    @Test
    fun missingContainer_fallsBackToFirstXmlOutsideMetaInf() {
        val archive = zip(
            "META-INF/other.xml" to "meta",
            "cover.png" to "image",
            "piece.musicxml" to "piece",
            "later.xml" to "later",
        )

        assertEquals("piece", extract(archive))
    }

    @Test
    fun containerPointingToMissingFile_fallsBackToFirstXml() {
        val archive = zip("META-INF/container.xml" to container, "other.xml" to "other")

        assertEquals("other", extract(archive))
    }

    @Test
    fun archiveWithoutXml_throws() {
        val archive = zip("META-INF/container.xml" to "<container/>", "cover.png" to "image")

        assertThrows(ImportException::class.java) { extract(archive) }
    }

    @Test
    fun notAnArchive_throws() {
        assertThrows(ImportException::class.java) { extract("definitely not a zip".toByteArray()) }
    }
}
