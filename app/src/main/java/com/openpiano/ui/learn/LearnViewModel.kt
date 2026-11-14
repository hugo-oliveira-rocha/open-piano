package com.openpiano.ui.learn

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openpiano.data.PieceDao
import com.openpiano.data.PieceEntity
import com.openpiano.data.SectionDao
import com.openpiano.data.StepProgressDao
import com.openpiano.data.toEntity
import com.openpiano.data.toRecords
import com.openpiano.domain.learn.LearnProgress
import com.openpiano.domain.learn.PathPosition
import com.openpiano.domain.learn.SectionPartitioner
import com.openpiano.domain.learn.SectionSteps
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.SectionKind
import com.openpiano.importer.ImportException
import com.openpiano.importer.ScoreLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

sealed interface LearnUiState {
    data object Loading : LearnUiState

    /** [message] is null when there is nothing more specific to say than that the piece could not be opened. */
    data class Failed(val message: String?) : LearnUiState

    /** [next] is null when every step of the path is mastered. */
    data class Loaded(val title: String, val path: List<SectionSteps>, val next: PathPosition?) : LearnUiState
}

class LearnViewModel(
    private val pieceId: Long,
    private val pieceDao: PieceDao,
    private val sectionDao: SectionDao,
    private val stepProgressDao: StepProgressDao,
) : ViewModel() {
    private val _uiState = MutableStateFlow<LearnUiState>(LearnUiState.Loading)
    val uiState: StateFlow<LearnUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val piece = pieceDao.getById(pieceId)
        if (piece == null) {
            _uiState.value = LearnUiState.Failed(null)
            return
        }
        val score = try {
            withContext(Dispatchers.IO) { ScoreLoader.load(File(piece.filePath), piece.format, piece.title) }
        } catch (e: ImportException) {
            _uiState.value = LearnUiState.Failed(e.message)
            return
        } catch (e: IOException) {
            _uiState.value = LearnUiState.Failed(null)
            return
        }
        createMissingSections(piece, score)
        combine(sectionDao.observeSections(pieceId), stepProgressDao.observeProgress(pieceId)) { sections, records ->
            LearnProgress(score, sections.map { it.toDomain() }, records.toRecords())
        }.collect { _uiState.value = LearnUiState.Loaded(piece.title, it.path, it.next()) }
    }

    /** Pieces imported before the Learn mode have no automatic sections yet. */
    private suspend fun createMissingSections(piece: PieceEntity, score: Score) {
        if (sectionDao.getSections(pieceId).none { it.kind != SectionKind.CUSTOM }) {
            sectionDao.insertAll(SectionPartitioner.partition(score, pieceId, piece.baseBpm).map { it.toEntity() })
        }
    }
}
