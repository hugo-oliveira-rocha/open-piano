package com.openpiano.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openpiano.data.PieceDao
import com.openpiano.data.PieceEntity
import com.openpiano.data.SettingsStore
import com.openpiano.importer.ImportException
import com.openpiano.importer.ImportFormat
import com.openpiano.importer.ImportPipeline
import com.openpiano.midi.MidiConnectionManager
import com.openpiano.midi.MidiPortRef
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data class Loaded(
        val pieces: List<PieceEntity>,
        val isImporting: Boolean = false,
        /** An audio file was picked and the user must choose the piece it belongs to. */
        val isChoosingBackingTrackTarget: Boolean = false,
        val pieceToDelete: PieceEntity? = null,
        val deviceDialog: DeviceDialogState? = null,
    ) : LibraryUiState
}

/** An open device confirmation dialog, with the ports remembered from the last connection. */
data class DeviceDialogState(val rememberedInputKey: String?, val rememberedOutputKey: String?)

sealed interface LibraryMessage {
    data class Imported(val title: String) : LibraryMessage
    data class BackingTrackAttached(val title: String) : LibraryMessage
    data object ScoreRequiredFirst : LibraryMessage
    data object UnsupportedFile : LibraryMessage
    data class Connected(val deviceName: String) : LibraryMessage
    data object ConnectionFailed : LibraryMessage
    data class Failed(val reason: String) : LibraryMessage
}

class LibraryViewModel(
    private val pieceDao: PieceDao,
    private val importPipeline: ImportPipeline,
    private val midiConnectionManager: MidiConnectionManager,
    private val settingsStore: SettingsStore,
) : ViewModel() {
    private val isImporting = MutableStateFlow(false)
    private val pendingBackingTrack = MutableStateFlow<Uri?>(null)
    private val pieceToDelete = MutableStateFlow<PieceEntity?>(null)
    private val deviceDialog = MutableStateFlow<DeviceDialogState?>(null)
    private val messageChannel = Channel<LibraryMessage>(Channel.BUFFERED)

    val uiState: StateFlow<LibraryUiState> = combine(
        pieceDao.observeAll(),
        isImporting,
        pendingBackingTrack,
        pieceToDelete,
        deviceDialog,
    ) { pieces, importing, backingTrack, toDelete, devices ->
        LibraryUiState.Loaded(pieces, importing, backingTrack != null, toDelete, devices)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState.Loading)

    val ports = midiConnectionManager.ports
    val connection = midiConnectionManager.connection

    val messages: Flow<LibraryMessage> = messageChannel.receiveAsFlow()

    fun onFilePicked(uri: Uri?) {
        if (uri == null) return
        launchImport {
            when (importPipeline.inspect(uri)) {
                ImportFormat.MUSICXML, ImportFormat.MXL, ImportFormat.MIDI -> {
                    val piece = checkNotNull(pieceDao.getById(importPipeline.importScore(uri)))
                    messageChannel.send(LibraryMessage.Imported(piece.title))
                }
                ImportFormat.AUDIO -> if (pieceDao.observeAll().first().isEmpty()) {
                    messageChannel.send(LibraryMessage.ScoreRequiredFirst)
                } else {
                    pendingBackingTrack.value = uri
                }
                null -> messageChannel.send(LibraryMessage.UnsupportedFile)
            }
        }
    }

    fun onBackingTrackTargetSelected(piece: PieceEntity) {
        val uri = pendingBackingTrack.value ?: return
        pendingBackingTrack.value = null
        launchImport {
            importPipeline.attachBackingTrack(uri, piece.id)
            messageChannel.send(LibraryMessage.BackingTrackAttached(piece.title))
        }
    }

    fun onBackingTrackDialogDismissed() {
        pendingBackingTrack.value = null
    }

    fun onDeleteRequested(piece: PieceEntity) {
        pieceToDelete.value = piece
    }

    fun onDeleteDismissed() {
        pieceToDelete.value = null
    }

    fun onDeleteConfirmed() {
        val piece = pieceToDelete.value ?: return
        pieceToDelete.value = null
        viewModelScope.launch { importPipeline.deletePiece(piece) }
    }

    fun onDevicesClicked() {
        viewModelScope.launch {
            val settings = settingsStore.settings.first()
            deviceDialog.value = DeviceDialogState(settings.lastInputPortKey, settings.lastOutputPortKey)
        }
    }

    fun onDevicesDismissed() {
        deviceDialog.value = null
    }

    fun onDevicesConfirmed(input: MidiPortRef, output: MidiPortRef?) {
        deviceDialog.value = null
        viewModelScope.launch {
            if (midiConnectionManager.connect(input, output)) {
                settingsStore.setLastInputPortKey(input.key)
                settingsStore.setLastOutputPortKey(output?.key)
                messageChannel.send(LibraryMessage.Connected(input.deviceName))
            } else {
                messageChannel.send(LibraryMessage.ConnectionFailed)
            }
        }
    }

    private fun launchImport(block: suspend () -> Unit) {
        viewModelScope.launch {
            isImporting.value = true
            try {
                block()
            } catch (e: ImportException) {
                messageChannel.send(LibraryMessage.Failed(e.message))
            } finally {
                isImporting.value = false
            }
        }
    }
}
