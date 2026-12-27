package com.openpiano.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import com.openpiano.R
import com.openpiano.data.PieceDao
import com.openpiano.data.PieceEntity
import com.openpiano.data.PieceFormat
import com.openpiano.data.SectionDao
import com.openpiano.data.toEntity
import com.openpiano.domain.learn.SectionPartitioner
import com.openpiano.domain.model.Score
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class ImportPipeline(
    private val context: Context,
    private val pieceDao: PieceDao,
    private val sectionDao: SectionDao,
) {
    private val piecesDir = File(context.filesDir, "pieces")
    private val backingDir = File(context.filesDir, "backing")
    private val iconsDir = File(context.filesDir, "icons")

    suspend fun inspect(uri: Uri): ImportFormat? = io { detect(uri) }

    suspend fun fileName(uri: Uri): String? = io { displayName(uri) }

    /**
     * Copies the song's score files into app storage and registers it; returns the new piece id.
     * When both files are given the MusicXML drives the score and the MIDI is kept as [PieceEntity.midiPath].
     */
    suspend fun importSong(musicXmlUri: Uri?, midiUri: Uri?, title: String, iconUri: Uri? = null): Long = io {
        require(musicXmlUri != null || midiUri != null) { "A song needs at least one score file" }
        val stored = mutableListOf<File>()
        try {
            val icon = iconUri?.let(::saveIcon)?.also(stored::add)
            val name = title.trim().ifEmpty { context.getString(R.string.untitled_piece) }
            val musicXml = musicXmlUri?.let { storeScore(it, PieceFormat.MUSICXML, name).also { s -> stored.add(s.file) } }
            val midi = midiUri?.let { storeScore(it, PieceFormat.MIDI, name).also { s -> stored.add(s.file) } }
            val primary = musicXml ?: checkNotNull(midi)
            val bpm = primary.score.tempoMap.initialBpm
            val pieceId = pieceDao.insert(
                PieceEntity(
                    title = name,
                    format = primary.format,
                    filePath = primary.file.absolutePath,
                    baseBpm = bpm,
                    userBpm = bpm,
                    createdAt = System.currentTimeMillis(),
                    iconPath = icon?.absolutePath,
                    midiPath = midi?.takeIf { musicXml != null }?.file?.absolutePath,
                ),
            )
            sectionDao.insertAll(SectionPartitioner.partition(primary.score, pieceId, bpm).map { it.toEntity() })
            pieceId
        } catch (e: Throwable) {
            stored.forEach(File::delete)
            throw e
        }
    }

    private class StoredScore(val file: File, val format: PieceFormat, val score: Score)

    /** Copies one score file into app storage and parses it; the file must still be of the [expected] format. */
    private fun storeScore(uri: Uri, expected: PieceFormat, fallbackTitle: String): StoredScore {
        val (pieceFormat, extension) = when (detect(uri)) {
            ImportFormat.MUSICXML -> PieceFormat.MUSICXML to "musicxml"
            ImportFormat.MXL -> PieceFormat.MUSICXML to "mxl"
            ImportFormat.MIDI -> PieceFormat.MIDI to "mid"
            ImportFormat.AUDIO, null -> throw ImportException(context.getString(R.string.import_error_not_a_score))
        }
        if (pieceFormat != expected) throw ImportException(context.getString(R.string.import_error_not_a_score))
        val file = copyTo(piecesDir, extension, uri)
        val score = try {
            ScoreLoader.load(file, pieceFormat, fallbackTitle)
        } catch (e: Exception) {
            file.delete()
            // Hostile files can trip any parser or model precondition; only the user-facing kinds pass through.
            throw when (e) {
                is ImportException, is IOException -> e
                else -> ImportException(context.getString(R.string.import_error_unreadable), e)
            }
        }
        return StoredScore(file, pieceFormat, score)
    }

    /** Replaces the piece's backing track; the offset belongs to the old recording, so it is reset. */
    suspend fun attachBackingTrack(uri: Uri, pieceId: Long) {
        io { attach(uri, pieceId) }
    }

    suspend fun deletePiece(piece: PieceEntity) {
        withContext(Dispatchers.IO) {
            pieceDao.delete(piece)
            File(piece.filePath).delete()
            piece.backingTrackPath?.let { File(it).delete() }
            piece.iconPath?.let { File(it).delete() }
            piece.midiPath?.let { File(it).delete() }
        }
    }

    private suspend fun attach(uri: Uri, pieceId: Long) {
        val piece = pieceDao.getById(pieceId) ?: throw ImportException(context.getString(R.string.import_error_piece_missing))
        val extension = displayName(uri)?.substringAfterLast('.', "")?.filter(Char::isLetterOrDigit).orEmpty()
        val file = copyTo(backingDir, extension.ifEmpty { "audio" }, uri)
        pieceDao.update(piece.copy(backingTrackPath = file.absolutePath, backingOffsetMs = 0))
        piece.backingTrackPath?.let { File(it).delete() }
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: IOException) {
            throw ImportException(context.getString(R.string.import_error_io), e)
        }
    }

    private fun detect(uri: Uri): ImportFormat? =
        detectFormat(displayName(uri), openStream(uri).use { it.readNBytes(HEAD_SIZE) })

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
        }

    private fun openStream(uri: Uri): InputStream =
        context.contentResolver.openInputStream(uri) ?: throw ImportException(context.getString(R.string.import_error_io))

    private fun copyTo(directory: File, extension: String, uri: Uri): File {
        directory.mkdirs()
        val target = File(directory, "${UUID.randomUUID()}.$extension")
        try {
            openStream(uri).use { input -> target.outputStream().use { input.copyTo(it) } }
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        return target
    }

    private fun saveIcon(uri: Uri): File {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val scale = ICON_MAX_SIZE.toFloat() / max(info.size.width, info.size.height)
            if (scale < 1f) {
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        iconsDir.mkdirs()
        val target = File(iconsDir, "${UUID.randomUUID()}.png")
        try {
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            bitmap.recycle()
        }
        return target
    }

    private companion object {
        const val ICON_MAX_SIZE = 512

        /** Enough for every magic number, plus a BOM and leading whitespace before XML. */
        const val HEAD_SIZE = 64
    }
}
