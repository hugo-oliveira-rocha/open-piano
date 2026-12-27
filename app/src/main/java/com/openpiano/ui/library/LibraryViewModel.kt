package com.openpiano.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openpiano.data.PieceDao
import com.openpiano.data.PieceEntity
import com.openpiano.importer.ImportException
import com.openpiano.importer.ImportPipeline
import com.openpiano.midi.MidiConnectionManager
import com.openpiano.midi.MidiPortRef
import com.openpiano.ui.devices.DeviceConnector
import com.openpiano.ui.devices.DeviceDialogState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data class Loaded(
        val pieces: List<PieceEntity>,
        val isImporting: Boolean = false,
        val pieceToDelete: PieceEntity? = null,
        val deviceDialog: DeviceDialogState? = null,
        /** The song being set up in the import sheet; null while the sheet is closed. */
        val importDraft: ImportDraft? = null,
        val query: String = "",
        val sort: LibrarySort = LibrarySort.Newest,
        /** Library size before the search filter, to tell an empty library from an empty search. */
        val totalCount: Int = pieces.size,
    ) : LibraryUiState
}

sealed interface LibraryMessage {
    data class Imported(val title: String, val pieceId: Long) : LibraryMessage
    data class BackingTrackAttached(val title: String) : LibraryMessage
    data object NotAScore : LibraryMessage
    data class Connected(val deviceName: String) : LibraryMessage
    data object ConnectionFailed : LibraryMessage
    data class Failed(val reason: String) : LibraryMessage
}

class LibraryViewModel(
    private val pieceDao: PieceDao,
    private val importPipeline: ImportPipeline,
    private val midiConnectionManager: MidiConnectionManager,
    private val deviceConnector: DeviceConnector,
) : ViewModel() {
    private val isImporting = MutableStateFlow(false)
    private val pieceToDelete = MutableStateFlow<PieceEntity?>(null)
    private val deviceDialog = MutableStateFlow<DeviceDialogState?>(null)
    private val importDraft = MutableStateFlow<ImportDraft?>(null)
    private val query = MutableStateFlow("")
    private val sort = MutableStateFlow(LibrarySort.Newest)
    private val messageChannel = Channel<LibraryMessage>(Channel.BUFFERED)

    /** The piece whose backing-track picker is open. */
    private var backingTrackTarget: PieceEntity? = null

    private val listing = combine(pieceDao.observeAll(), query, sort) { pieces, query, sort ->
        LibraryUiState.Loaded(pieces.filterAndSort(query, sort), query = query, sort = sort, totalCount = pieces.size)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        listing,
        isImporting,
        importDraft,
        pieceToDelete,
        deviceDialog,
    ) { loaded, importing, draft, toDelete, devices ->
        loaded.copy(
            isImporting = importing,
            importDraft = draft,
            pieceToDelete = toDelete,
            deviceDialog = devices,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState.Loading)

    val ports = midiConnectionManager.ports
    val connection = midiConnectionManager.connection

    val messages: Flow<LibraryMessage> = messageChannel.receiveAsFlow()

    fun onImportClicked() {
        importDraft.value = ImportDraft()
    }

    /** The file lands in the slot its content belongs to, whichever slot's button opened the picker. */
    fun onDraftFilePicked(uri: Uri?) {
        if (uri == null) return
        launchImport {
            val format = importPipeline.inspect(uri)
            val placed = format?.let { importDraft.value?.withFile(DraftFile(uri.toString(), importPipeline.fileName(uri), it)) }
            if (placed == null) messageChannel.send(LibraryMessage.NotAScore) else importDraft.value = placed
        }
    }

    fun onDraftFileRemoved(slot: DraftSlot) {
        importDraft.update { it?.without(slot) }
    }

    fun onImportNameChange(name: String) {
        importDraft.update { it?.copy(name = name) }
    }

    fun onImportIconPicked(uri: Uri?) {
        if (uri != null) importDraft.update { it?.copy(iconUri = uri) }
    }

    fun onImportIconCleared() {
        importDraft.update { it?.copy(iconUri = null) }
    }

    fun onQueryChange(text: String) {
        query.value = text
    }

    fun onSortChange(order: LibrarySort) {
        sort.value = order
    }

    fun cancelImport() {
        if (!isImporting.value) importDraft.value = null
    }

    fun confirmImport() {
        val draft = importDraft.value ?: return
        if (!draft.canImport || isImporting.value) return
        launchImport {
            val id = importPipeline.importSong(
                musicXmlUri = draft.musicXml?.let { Uri.parse(it.uri) },
                midiUri = draft.midi?.let { Uri.parse(it.uri) },
                title = draft.name,
                iconUri = draft.iconUri,
            )
            importDraft.value = null
            val piece = checkNotNull(pieceDao.getById(id))
            messageChannel.send(LibraryMessage.Imported(piece.title, piece.id))
        }
    }

    fun onAttachBackingTrackClicked(piece: PieceEntity) {
        backingTrackTarget = piece
    }

    fun onBackingTrackPicked(uri: Uri?) {
        val piece = backingTrackTarget ?: return
        backingTrackTarget = null
        if (uri == null) return
        launchImport {
            importPipeline.attachBackingTrack(uri, piece.id)
            messageChannel.send(LibraryMessage.BackingTrackAttached(piece.title))
        }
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
            deviceDialog.value = deviceConnector.dialogState()
        }
    }

    fun onDevicesDismissed() {
        deviceDialog.value = null
    }

    fun onDevicesConfirmed(input: MidiPortRef, output: MidiPortRef?) {
        deviceDialog.value = null
        viewModelScope.launch {
            if (deviceConnector.connect(input, output)) {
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
