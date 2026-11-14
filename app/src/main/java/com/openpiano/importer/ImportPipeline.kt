package com.openpiano.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.openpiano.R
import com.openpiano.data.PieceDao
import com.openpiano.data.PieceEntity
import com.openpiano.data.PieceFormat
import com.openpiano.data.SectionDao
import com.openpiano.data.toEntity
import com.openpiano.domain.learn.SectionPartitioner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

class ImportPipeline(
    private val context: Context,
    private val pieceDao: PieceDao,
    private val sectionDao: SectionDao,
) {
    private val piecesDir = File(context.filesDir, "pieces")
    private val backingDir = File(context.filesDir, "backing")

    suspend fun inspect(uri: Uri): ImportFormat? = io { detect(uri) }

    /** Copies the score into app storage and registers it; returns the new piece id. */
    suspend fun importScore(uri: Uri): Long = io {
        val displayName = displayName(uri)
        val (pieceFormat, extension) = when (detect(uri)) {
            ImportFormat.MUSICXML -> PieceFormat.MUSICXML to "musicxml"
            ImportFormat.MXL -> PieceFormat.MUSICXML to "mxl"
            ImportFormat.MIDI -> PieceFormat.MIDI to "mid"
            ImportFormat.AUDIO, null -> throw ImportException(context.getString(R.string.import_error_not_a_score))
        }
        val file = copyTo(piecesDir, extension, uri)
        val fallbackTitle = displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.untitled_piece)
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
        val bpm = score.tempoMap.initialBpm
        val pieceId = pieceDao.insert(
            PieceEntity(
                title = score.title,
                format = pieceFormat,
                filePath = file.absolutePath,
                baseBpm = bpm,
                userBpm = bpm,
                createdAt = System.currentTimeMillis(),
            ),
        )
        sectionDao.insertAll(SectionPartitioner.partition(score, pieceId, bpm).map { it.toEntity() })
        pieceId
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

    private companion object {
        /** Enough for every magic number, plus a BOM and leading whitespace before XML. */
        const val HEAD_SIZE = 64
    }
}
