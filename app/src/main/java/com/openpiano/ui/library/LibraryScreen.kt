package com.openpiano.ui.library

import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openpiano.R
import com.openpiano.data.PieceEntity
import com.openpiano.data.PieceFormat
import com.openpiano.midi.MidiConnection
import com.openpiano.midi.MidiPortRef
import com.openpiano.midi.MidiPorts
import com.openpiano.ui.devices.DeviceConfirmationDialog
import com.openpiano.ui.theme.OpenPianoTheme

/** Providers often report .mxl / .mid as octet-stream, so files are detected by content instead of MIME type. */
private val IMPORT_MIME_TYPES = arrayOf("*/*")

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
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), viewModel::onFilePicked)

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
        onImportClick = { picker.launch(IMPORT_MIME_TYPES) },
        onPieceClick = onPieceClick,
        onLearnClick = onLearnClick,
        onSectionsClick = { onSectionsClick(it.id) },
        onDevicesClick = viewModel::onDevicesClicked,
        onDevicesConfirmed = viewModel::onDevicesConfirmed,
        onDevicesDismissed = viewModel::onDevicesDismissed,
        onBackingTrackTargetSelected = viewModel::onBackingTrackTargetSelected,
        onBackingTrackDialogDismissed = viewModel::onBackingTrackDialogDismissed,
        onDeleteRequested = viewModel::onDeleteRequested,
        onDeleteConfirmed = viewModel::onDeleteConfirmed,
        onDeleteDismissed = viewModel::onDeleteDismissed,
        modifier = modifier,
    )
}

private fun LibraryMessage.text(resources: Resources): String = when (this) {
    is LibraryMessage.Imported -> resources.getString(R.string.message_imported, title)
    is LibraryMessage.BackingTrackAttached -> resources.getString(R.string.message_backing_track_attached, title)
    LibraryMessage.ScoreRequiredFirst -> resources.getString(R.string.message_import_score_first)
    LibraryMessage.UnsupportedFile -> resources.getString(R.string.message_unsupported_file)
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
    onPieceClick: (PieceEntity) -> Unit,
    onLearnClick: (PieceEntity) -> Unit,
    onSectionsClick: (PieceEntity) -> Unit,
    onDevicesClick: () -> Unit,
    onDevicesConfirmed: (input: MidiPortRef, output: MidiPortRef?) -> Unit,
    onDevicesDismissed: () -> Unit,
    onBackingTrackTargetSelected: (PieceEntity) -> Unit,
    onBackingTrackDialogDismissed: () -> Unit,
    onDeleteRequested: (PieceEntity) -> Unit,
    onDeleteConfirmed: () -> Unit,
    onDeleteDismissed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isImporting = (uiState as? LibraryUiState.Loaded)?.isImporting == true
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.app_name))
                        connection?.let {
                            Text(
                                stringResource(R.string.library_connected_to, it.input.deviceName),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onDevicesClick) {
                        Icon(Icons.Default.Piano, contentDescription = stringResource(R.string.library_devices))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!isImporting) {
                ExtendedFloatingActionButton(
                    onClick = onImportClick,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.library_import)) },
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
                    if (uiState.isImporting) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (uiState.pieces.isEmpty()) {
                        EmptyLibrary()
                    } else {
                        PieceList(uiState.pieces, onPieceClick, onLearnClick, onSectionsClick, onDeleteRequested)
                    }
                }
                if (uiState.isChoosingBackingTrackTarget) {
                    BackingTrackTargetDialog(uiState.pieces, onBackingTrackTargetSelected, onBackingTrackDialogDismissed)
                }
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
private fun EmptyLibrary(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
        Text(
            text = stringResource(R.string.library_empty),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PieceList(
    pieces: List<PieceEntity>,
    onPieceClick: (PieceEntity) -> Unit,
    onLearnClick: (PieceEntity) -> Unit,
    onSectionsClick: (PieceEntity) -> Unit,
    onDeleteRequested: (PieceEntity) -> Unit,
) {
    // The bottom padding keeps the last item reachable above the floating action button.
    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
        items(pieces, key = { it.id }) { piece ->
            PieceItem(
                piece,
                onClick = { onPieceClick(piece) },
                onLearnClick = { onLearnClick(piece) },
                onSectionsClick = { onSectionsClick(piece) },
                onDeleteClick = { onDeleteRequested(piece) },
            )
        }
    }
}

@Composable
private fun PieceItem(
    piece: PieceEntity,
    onClick: () -> Unit,
    onLearnClick: () -> Unit,
    onSectionsClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    ListItem(
        modifier = modifier.clickable(onClick = onClick),
        headlineContent = { Text(piece.title) },
        supportingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(piece.format.labelRes()))
                if (piece.backingTrackPath != null) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.piece_backing_track))
                }
            }
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.piece_more_options))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.piece_learn)) },
                        onClick = {
                            menuExpanded = false
                            onLearnClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.piece_sections)) },
                        onClick = {
                            menuExpanded = false
                            onSectionsClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.piece_delete)) },
                        onClick = {
                            menuExpanded = false
                            onDeleteClick()
                        },
                    )
                }
            }
        },
    )
}

@Composable
private fun BackingTrackTargetDialog(
    pieces: List<PieceEntity>,
    onSelected: (PieceEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backing_dialog_title)) },
        text = {
            LazyColumn {
                items(pieces, key = { it.id }) { piece ->
                    ListItem(
                        headlineContent = { Text(piece.title) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { onSelected(piece) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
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

private fun PieceFormat.labelRes(): Int = when (this) {
    PieceFormat.MUSICXML -> R.string.format_musicxml
    PieceFormat.MIDI -> R.string.format_midi
}

@Preview(showBackground = true)
@Composable
private fun LibraryContentPreview() {
    OpenPianoTheme {
        LibraryContent(
            uiState = LibraryUiState.Loaded(
                listOf(
                    PieceEntity(
                        id = 1,
                        title = "Clair de Lune",
                        format = PieceFormat.MUSICXML,
                        filePath = "/data/clair.musicxml",
                        baseBpm = 66.0,
                        userBpm = 60.0,
                        backingTrackPath = "/data/clair.mp3",
                        createdAt = 0,
                    ),
                ),
            ),
            ports = MidiPorts(emptyList(), emptyList()),
            connection = null,
            snackbarHostState = remember { SnackbarHostState() },
            onImportClick = {},
            onPieceClick = {},
            onLearnClick = {},
            onSectionsClick = {},
            onDevicesClick = {},
            onDevicesConfirmed = { _, _ -> },
            onDevicesDismissed = {},
            onBackingTrackTargetSelected = {},
            onBackingTrackDialogDismissed = {},
            onDeleteRequested = {},
            onDeleteConfirmed = {},
            onDeleteDismissed = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun EmptyLibraryPreview() {
    OpenPianoTheme {
        LibraryContent(
            uiState = LibraryUiState.Loaded(emptyList()),
            ports = MidiPorts(emptyList(), emptyList()),
            connection = null,
            snackbarHostState = remember { SnackbarHostState() },
            onImportClick = {},
            onPieceClick = {},
            onLearnClick = {},
            onSectionsClick = {},
            onDevicesClick = {},
            onDevicesConfirmed = { _, _ -> },
            onDevicesDismissed = {},
            onBackingTrackTargetSelected = {},
            onBackingTrackDialogDismissed = {},
            onDeleteRequested = {},
            onDeleteConfirmed = {},
            onDeleteDismissed = {},
        )
    }
}
