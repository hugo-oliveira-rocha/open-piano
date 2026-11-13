package com.openpiano.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openpiano.data.PieceDao
import com.openpiano.data.PieceEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data class Loaded(val pieces: List<PieceEntity>) : LibraryUiState
}

class LibraryViewModel(pieceDao: PieceDao) : ViewModel() {
    val uiState: StateFlow<LibraryUiState> = pieceDao.observeAll()
        .map<List<PieceEntity>, LibraryUiState> { LibraryUiState.Loaded(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState.Loading)
}
