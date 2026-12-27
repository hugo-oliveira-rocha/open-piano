package com.openpiano.ui.slicer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openpiano.data.PieceDao
import com.openpiano.data.SectionDao
import com.openpiano.data.StepProgressDao
import com.openpiano.data.toEntity
import com.openpiano.domain.learn.SectionDraft
import com.openpiano.domain.learn.SectionEditor
import com.openpiano.domain.learn.SectionPartitioner
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind
import com.openpiano.importer.ImportException
import com.openpiano.importer.ScoreLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

sealed interface SlicerUiState {
    data object Loading : SlicerUiState

    /** [message] is null when there is nothing more specific to say than that the piece could not be opened. */
    data class Failed(val message: String?) : SlicerUiState

    data class Ready(
        val score: Score,
        /** All sections of the piece, in Learn path order. */
        val sections: List<Section>,
        val draft: SectionDraft,
        val sectionToDelete: Section? = null,
        val isConfirmingRegenerate: Boolean = false,
    ) : SlicerUiState {
        val canSave: Boolean get() = draft.isValid(score.measures.size)
        val customSections: List<Section> get() = sections.filter { it.kind == SectionKind.CUSTOM }
        val automaticSections: List<Section> get() = sections.filter { it.kind != SectionKind.CUSTOM }
    }
}

class SlicerViewModel(
    private val pieceId: Long,
    private val pieceDao: PieceDao,
    private val sectionDao: SectionDao,
    private val stepProgressDao: StepProgressDao,
) : ViewModel() {
    private val _uiState = MutableStateFlow<SlicerUiState>(SlicerUiState.Loading)
    val uiState: StateFlow<SlicerUiState> = _uiState.asStateFlow()

    private var baseBpm = 0.0

    init {
        viewModelScope.launch { load() }
    }

    fun onSelectionChange(range: IntRange) = updateDraft { it.withRange(range) }

    fun onMeasureTap(measureIndex: Int) = updateReady {
        it.copy(draft = it.draft.withRange(SectionEditor.moveSelection(it.draft.range, measureIndex, it.score.measures.size)))
    }

    fun onLabelChange(label: String) = updateDraft { it.withLabel(label) }

    fun onHandsChange(hands: HandSelection) = updateDraft { it.copy(hands = hands) }

    fun onBpmChange(bpm: Float) = updateDraft { it.copy(targetBpm = bpm.roundToInt().toDouble()) }

    fun onEditSection(section: Section) = updateDraft { SectionDraft.forEditing(section) }

    /** Leaves the section being edited and starts a new one on the same measures. */
    fun onNewSection() = updateDraft { SectionDraft.forNew(it.range, baseBpm) }

    fun onSave() {
        val ready = _uiState.value as? SlicerUiState.Ready ?: return
        val draft = ready.draft
        val section = draft.toSection(pieceId, ready.score.measures.size, SectionEditor.nextOrderIndex(ready.sections)) ?: return
        viewModelScope.launch {
            sectionDao.upsert(section.toEntity())
            if (draft.resetsProgress) stepProgressDao.deleteForSection(section.id)
            updateDraft { SectionDraft.forNew(draft.range, baseBpm) }
        }
    }

    fun onDeleteRequested(section: Section) = updateReady { it.copy(sectionToDelete = section) }

    fun onDeleteDismissed() = updateReady { it.copy(sectionToDelete = null) }

    /** The progress of the section goes with it through the foreign key cascade. */
    fun onDeleteConfirmed() {
        val section = (_uiState.value as? SlicerUiState.Ready)?.sectionToDelete ?: return
        updateReady { it.copy(sectionToDelete = null) }
        viewModelScope.launch {
            sectionDao.delete(section.toEntity())
            updateReady { if (it.draft.editing?.id == section.id) it.copy(draft = SectionDraft.forNew(it.draft.range, baseBpm)) else it }
        }
    }

    fun onRegenerateRequested() = updateReady { it.copy(isConfirmingRegenerate = true) }

    fun onRegenerateDismissed() = updateReady { it.copy(isConfirmingRegenerate = false) }

    fun onRegenerateConfirmed() {
        val score = (_uiState.value as? SlicerUiState.Ready)?.score ?: return
        updateReady { it.copy(isConfirmingRegenerate = false) }
        viewModelScope.launch {
            sectionDao.deleteAutomatic(pieceId)
            sectionDao.insertAll(SectionPartitioner.partition(score, pieceId, baseBpm).map { it.toEntity() })
        }
    }

    private suspend fun load() {
        val piece = pieceDao.getById(pieceId)
        if (piece == null) {
            _uiState.value = SlicerUiState.Failed(null)
            return
        }
        val score = try {
            // The name the user gave the song wins over the title written in the file.
            withContext(Dispatchers.IO) { ScoreLoader.load(File(piece.filePath), piece.format, piece.title) }
                .copy(title = piece.title)
        } catch (e: ImportException) {
            _uiState.value = SlicerUiState.Failed(e.message)
            return
        } catch (e: IOException) {
            _uiState.value = SlicerUiState.Failed(null)
            return
        }
        baseBpm = piece.baseBpm
        sectionDao.observeSections(pieceId).collect { entities ->
            val sections = entities.map { it.toDomain() }
            _uiState.update { state ->
                (state as? SlicerUiState.Ready)?.copy(sections = sections)
                    ?: SlicerUiState.Ready(
                        score,
                        sections,
                        SectionDraft.forNew(SectionEditor.defaultRange(score.measures.size), baseBpm),
                    )
            }
        }
    }

    private fun updateDraft(transform: (SectionDraft) -> SectionDraft) = updateReady { it.copy(draft = transform(it.draft)) }

    private fun updateReady(transform: (SlicerUiState.Ready) -> SlicerUiState.Ready) =
        _uiState.update { (it as? SlicerUiState.Ready)?.let(transform) ?: it }
}
