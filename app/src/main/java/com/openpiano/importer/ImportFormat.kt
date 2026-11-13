package com.openpiano.importer

enum class ImportFormat { MUSICXML, MXL, MIDI, AUDIO }

private val EXTENSION_FORMATS = mapOf(
    "xml" to ImportFormat.MUSICXML,
    "musicxml" to ImportFormat.MUSICXML,
    "mxl" to ImportFormat.MXL,
    "mid" to ImportFormat.MIDI,
    "midi" to ImportFormat.MIDI,
    "mp3" to ImportFormat.AUDIO,
    "wav" to ImportFormat.AUDIO,
    "ogg" to ImportFormat.AUDIO,
)

/** Content is trusted over the name because many providers report wrong MIME types and extensions. */
fun detectFormat(fileName: String?, head: ByteArray): ImportFormat? =
    detectByContent(head) ?: fileName?.substringAfterLast('.', "")?.lowercase()?.let(EXTENSION_FORMATS::get)

private fun detectByContent(head: ByteArray): ImportFormat? = when {
    head.startsWith("MThd") -> ImportFormat.MIDI
    head.startsWith("PK\u0003\u0004") -> ImportFormat.MXL
    head.startsWith("RIFF") && head.startsWith("WAVE", offset = 8) -> ImportFormat.AUDIO
    head.startsWith("OggS") || head.startsWith("ID3") -> ImportFormat.AUDIO
    // Before the MPEG check: a UTF-16LE byte order mark (FF FE) also looks like a frame sync.
    head.startsXml() -> ImportFormat.MUSICXML
    head.isMpegFrameSync() -> ImportFormat.AUDIO
    else -> null
}

private fun ByteArray.startsWith(prefix: String, offset: Int = 0): Boolean =
    size >= offset + prefix.length && prefix.indices.all { this[offset + it] == prefix[it].code.toByte() }

private fun ByteArray.isMpegFrameSync(): Boolean =
    size >= 2 && this[0] == 0xFF.toByte() && (this[1].toInt() and 0xE0) == 0xE0

private fun ByteArray.hasBytes(vararg prefix: Int): Boolean =
    size >= prefix.size && prefix.indices.all { (this[it].toInt() and 0xFF) == prefix[it] }

private fun ByteArray.startsXml(): Boolean {
    if (hasBytes(0xFF, 0xFE, 0x3C, 0x00) || hasBytes(0xFE, 0xFF, 0x00, 0x3C)) return true
    val bomLength = if (size >= 3 && this[0] == 0xEF.toByte() && this[1] == 0xBB.toByte() && this[2] == 0xBF.toByte()) 3 else 0
    val first = drop(bomLength).firstOrNull { !it.toInt().toChar().isWhitespace() }
    return first == '<'.code.toByte()
}
