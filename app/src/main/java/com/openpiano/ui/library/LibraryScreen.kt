package com.openpiano.ui.library

import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openpiano.R
import com.openpiano.data.PieceEntity
import com.openpiano.data.PieceFormat
import com.openpiano.midi.MidiConnection
import com.openpiano.midi.MidiPortRef
import com.openpiano.midi.MidiPorts
import com.openpiano.ui.common.HeaderCard
import com.openpiano.ui.devices.DeviceConfirmationDialog
import com.openpiano.ui.theme.OpenPianoTheme

/** Providers often report .mxl / .mid as octet-stream, so files are detected by content instead of MIME type. */
private val SCORE_MIME_TYPES = arrayOf("*/*")
private val AUDIO_MIME_TYPES = arrayOf("audio/*")

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onPieceClick: (PieceEntity) -> Unit,
    onLearnClick: (PieceEntity) -> Unit,
    onSectionsClick: (pieceId: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val ports by viewModel.ports.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), viewModel::onDraftFilePicked)
    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), viewModel::onImportIconPicked)
    val backingPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), viewModel::onBackingTrackPicked)

    val currentOnSectionsClick by rememberUpdatedState(onSectionsClick)

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val imported = message as? LibraryMessage.Imported
            val result = snackbarHostState.showSnackbar(
                message = message.text(resources),
                actionLabel = imported?.let { resources.getString(R.string.action_edit_sections) },
                duration = if (imported == null) SnackbarDuration.Short else SnackbarDuration.Long,
            )
            if (imported != null && result == SnackbarResult.ActionPerformed) currentOnSectionsClick(imported.pieceId)
        }
    }

    LibraryContent(
        uiState = uiState,
        ports = ports,
        connection = connection,
        snackbarHostState = snackbarHostState,
        onImportClick = viewModel::onImportClicked,
        onQueryChange = viewModel::onQueryChange,
        onSortChange = viewModel::onSortChange,
        onPieceClick = onPieceClick,
        onLearnClick = onLearnClick,
        onSectionsClick = { onSectionsClick(it.id) },
        onAttachBackingTrackClick = {
            viewModel.onAttachBackingTrackClicked(it)
            backingPicker.launch(AUDIO_MIME_TYPES)
        },
        onDevicesClick = viewModel::onDevicesClicked,
        onDevicesConfirmed = viewModel::onDevicesConfirmed,
        onDevicesDismissed = viewModel::onDevicesDismissed,
        onDeleteRequested = viewModel::onDeleteRequested,
        onDeleteConfirmed = viewModel::onDeleteConfirmed,
        onDeleteDismissed = viewModel::onDeleteDismissed,
        importSheet = { draft, isImporting ->
            ImportSheet(
                draft = draft,
                isImporting = isImporting,
                snackbarHostState = snackbarHostState,
                onChooseFile = { scorePicker.launch(SCORE_MIME_TYPES) },
                onRemoveFile = viewModel::onDraftFileRemoved,
                onNameChange = viewModel::onImportNameChange,
                onChooseIcon = {
                    iconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onClearIcon = viewModel::onImportIconCleared,
                onConfirm = viewModel::confirmImport,
                onDismiss = viewModel::cancelImport,
            )
        },
        modifier = modifier,
    )
}

private fun LibraryMessage.text(resources: Resources): String = when (this) {
    is LibraryMessage.Imported -> resources.getString(R.string.message_imported, title)
    is LibraryMessage.BackingTrackAttached -> resources.getString(R.string.message_backing_track_attached, title)
    LibraryMessage.NotAScore -> resources.getString(R.string.message_not_a_score)
    is LibraryMessage.Connected -> resources.getString(R.string.message_connected, deviceName)
    LibraryMessage.ConnectionFailed -> resources.getString(R.string.message_connection_failed)
    is LibraryMessage.Failed -> reason
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryContent(
    uiState: LibraryUiState,
    ports: MidiPorts,
    connection: MidiConnection?,
    snackbarHostState: SnackbarHostState,
    onImportClick: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSortChange: (LibrarySort) -> Unit,
    onPieceClick: (PieceEntity) -> Unit,
    onLearnClick: (PieceEntity) -> Unit,
    onSectionsClick: (PieceEntity) -> Unit,
    onAttachBackingTrackClick: (PieceEntity) -> Unit,
    onDevicesClick: () -> Unit,
    onDevicesConfirmed: (input: MidiPortRef, output: MidiPortRef?) -> Unit,
    onDevicesDismissed: () -> Unit,
    onDeleteRequested: (PieceEntity) -> Unit,
    onDeleteConfirmed: () -> Unit,
    onDeleteDismissed: () -> Unit,
    importSheet: @Composable (draft: ImportDraft, isImporting: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val loaded = uiState as? LibraryUiState.Loaded
    val hasPieces = (loaded?.totalCount ?: 0) > 0
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val showSearch = hasPieces && (searchOpen || loaded?.query?.isNotEmpty() == true)
    Scaffold(
        modifier = modifier,
        topBar = {
            HeaderCard(
                title = stringResource(R.string.app_name),
                subtitle = connection?.let { stringResource(R.string.library_connected_to, it.input.deviceName) },
                navigationIcon = {
                    IconButton(onClick = onDevicesClick) {
                        Icon(Icons.Default.Piano, contentDescription = stringResource(R.string.library_devices))
                    }
                },
                actions = {
                    if (hasPieces && loaded != null) {
                        IconButton(onClick = { searchOpen = true }) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.library_search))
                        }
                        SortMenu(loaded.sort, onSortChange)
                    }
                },
            )
        },
        // While the import sheet is up, messages show inside it instead of hidden behind it.
        snackbarHost = { if (loaded?.importDraft == null) SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (loaded?.importDraft == null) {
                ExtendedFloatingActionButton(
                    onClick = onImportClick,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.library_import)) },
                    // The default, the primary container, is all but the colour of the background.
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
    ) { padding ->
        when (uiState) {
            LibraryUiState.Loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            is LibraryUiState.Loaded -> {
                Column(Modifier.padding(padding)) {
                    if (uiState.isImporting && uiState.importDraft == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    AnimatedVisibility(showSearch) {
                        SearchField(
                            query = uiState.query,
                            onQueryChange = onQueryChange,
                            onClose = {
                                searchOpen = false
                                onQueryChange("")
                            },
                        )
                    }
                    when {
                        uiState.totalCount == 0 -> CenteredMessage(stringResource(R.string.library_empty))
                        uiState.pieces.isEmpty() ->
                            CenteredMessage(stringResource(R.string.library_no_match, uiState.query.trim()))
                        else -> PieceGrid(
                            uiState.pieces,
                            onPieceClick,
                            onLearnClick,
                            onSectionsClick,
                            onAttachBackingTrackClick,
                            onDeleteRequested,
                        )
                    }
                }
                uiState.importDraft?.let { importSheet(it, uiState.isImporting) }
                uiState.pieceToDelete?.let { DeleteDialog(it, onDeleteConfirmed, onDeleteDismissed) }
                uiState.deviceDialog?.let {
                    DeviceConfirmationDialog(
                        ports = ports,
                        initialInputKey = it.rememberedInputKey,
                        initialOutputKey = it.rememberedOutputKey,
                        onConfirm = onDevicesConfirmed,
                        onDismiss = onDevicesDismissed,
                    )
                }
            }
        }
    }
}

@Composable
private fun SortMenu(sort: LibrarySort, onSortChange: (LibrarySort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.library_sort))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            LibrarySort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.labelRes())) },
                    leadingIcon = { if (option == sort) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onSortChange(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, onClose: () -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.library_search_hint)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_cancel))
            }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun CenteredMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
        Text(text = text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun PieceGrid(
    pieces: List<PieceEntity>,
    onPieceClick: (PieceEntity) -> Unit,
    onLearnClick: (PieceEntity) -> Unit,
    onSectionsClick: (PieceEntity) -> Unit,
    onAttachBackingTrackClick: (PieceEntity) -> Unit,
    onDeleteRequested: (PieceEntity) -> Unit,
) {
    // The bottom padding keeps the last row reachable above the floating action button.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 88.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(pieces, key = { it.id }) { piece ->
            PieceCard(
                piece,
                onClick = { onPieceClick(piece) },
                onLearnClick = { onLearnClick(piece) },
                onSectionsClick = { onSectionsClick(piece) },
                onAttachBackingTrackClick = { onAttachBackingTrackClick(piece) },
                onDeleteClick = { onDeleteRequested(piece) },
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun PieceCard(
    piece: PieceEntity,
    onClick: () -> Unit,
    onLearnClick: () -> Unit,
    onSectionsClick: () -> Unit,
    onAttachBackingTrackClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    Card(onClick = onClick, modifier = modifier, colors = colors) {
        PieceArtwork(rememberStoredIcon(piece.iconPath), seed = piece.title, Modifier.fillMaxWidth().aspectRatio(1f))
        Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 8.dp)) {
            Column(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    piece.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    piece.formatLabels().forEach { FormatBadge(stringResource(it)) }
                    if (piece.backingTrackPath != null) {
                        Icon(
                            Icons.Default.MusicNote,
                            contentDescription = stringResource(R.string.piece_backing_track),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.piece_more_options))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    listOf(
                        R.string.piece_learn to onLearnClick,
                        R.string.piece_sections to onSectionsClick,
                        R.string.piece_attach_backing_track to onAttachBackingTrackClick,
                        R.string.piece_delete to onDeleteClick,
                    ).forEach { (label, action) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            onClick = {
                                menuExpanded = false
                                action()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatBadge(label: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.extraSmall) {
        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
private fun DeleteDialog(piece: PieceEntity, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_dialog_title)) },
        text = { Text(stringResource(R.string.delete_dialog_message, piece.title)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.piece_delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/** A companion MIDI is listed after the MusicXML that drives the score. */
private fun PieceEntity.formatLabels(): List<Int> = buildList {
    add(
        when (format) {
            PieceFormat.MUSICXML -> R.string.format_musicxml
            PieceFormat.MIDI -> R.string.format_midi
        },
    )
    if (midiPath != null) add(R.string.format_midi)
}

private fun LibrarySort.labelRes(): Int = when (this) {
    LibrarySort.Newest -> R.string.library_sort_newest
    LibrarySort.TitleAZ -> R.string.library_sort_title
}

private fun previewPiece(id: Long, title: String, format: PieceFormat, midi: Boolean = false, backing: Boolean = false) =
    PieceEntity(
        id = id,
        title = title,
        format = format,
        filePath = "/data/$id",
        baseBpm = 66.0,
        userBpm = 60.0,
        backingTrackPath = if (backing) "/data/$id.mp3" else null,
        midiPath = if (midi) "/data/$id.mid" else null,
        createdAt = id,
    )

@Composable
private fun LibraryPreview(state: LibraryUiState) {
    OpenPianoTheme {
        LibraryContent(
            uiState = state,
            ports = MidiPorts(emptyList(), emptyList()),
            connection = null,
            snackbarHostState = remember { SnackbarHostState() },
            onImportClick = {},
            onQueryChange = {},
            onSortChange = {},
            onPieceClick = {},
            onLearnClick = {},
            onSectionsClick = {},
            onAttachBackingTrackClick = {},
            onDevicesClick = {},
            onDevicesConfirmed = { _, _ -> },
            onDevicesDismissed = {},
            onDeleteRequested = {},
            onDeleteConfirmed = {},
            onDeleteDismissed = {},
            importSheet = { _, _ -> },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LibraryContentPreview() {
    LibraryPreview(
        LibraryUiState.Loaded(
            listOf(
                previewPiece(1, "Clair de Lune", PieceFormat.MUSICXML, midi = true, backing = true),
                previewPiece(2, "Gymnopédie No. 1", PieceFormat.MUSICXML),
                previewPiece(3, "Für Elise", PieceFormat.MIDI),
            ),
        ),
    )
}

@Preview(showBackground = true)
@Composable
private fun EmptyLibraryPreview() {
    LibraryPreview(LibraryUiState.Loaded(emptyList()))
}
