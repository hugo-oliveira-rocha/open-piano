package com.openpiano.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openpiano.R

/** Sets up a song: its score files, name and optional icon. Errors show in the sheet's own snackbar host. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSheet(
    draft: ImportDraft,
    isImporting: Boolean,
    snackbarHostState: SnackbarHostState,
    onChooseFile: () -> Unit,
    onRemoveFile: (DraftSlot) -> Unit,
    onNameChange: (String) -> Unit,
    onChooseIcon: () -> Unit,
    onClearIcon: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val importing by rememberUpdatedState(isImporting)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // The sheet stays up while the import runs, so a failure can still be fixed in place.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !importing }),
    ) {
        Box {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 16.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.import_sheet_title), style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    IconTile(draft, enabled = !isImporting, onChooseIcon, onClearIcon)
                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = onNameChange,
                        label = { Text(stringResource(R.string.import_name_label)) },
                        singleLine = true,
                        enabled = !isImporting,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
                FileRow(R.string.format_musicxml, draft.musicXml, !isImporting, onChooseFile) { onRemoveFile(DraftSlot.MusicXml) }
                FileRow(R.string.format_midi, draft.midi, !isImporting, onChooseFile) { onRemoveFile(DraftSlot.Midi) }
                Text(
                    stringResource(R.string.import_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !isImporting) { Text(stringResource(R.string.common_cancel)) }
                    if (isImporting) {
                        CircularProgressIndicator(Modifier.padding(horizontal = 24.dp).size(24.dp))
                    } else {
                        Button(onClick = onConfirm, enabled = draft.canImport) { Text(stringResource(R.string.import_confirm)) }
                    }
                }
            }
            SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun IconTile(draft: ImportDraft, enabled: Boolean, onChoose: () -> Unit, onClear: () -> Unit) {
    val picked = rememberPickedIcon(draft.iconUri)
    Box {
        Box(
            Modifier
                .size(96.dp)
                .clip(CircleShape)
                .clickable(enabled = enabled, onClickLabel = stringResource(R.string.import_add_icon), onClick = onChoose),
            Alignment.Center,
        ) {
            PieceArtwork(picked, seed = draft.name, modifier = Modifier.size(96.dp))
            if (draft.iconUri == null) {
                Icon(
                    Icons.Default.AddPhotoAlternate,
                    contentDescription = stringResource(R.string.import_add_icon),
                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).size(20.dp),
                )
            }
        }
        if (draft.iconUri != null) {
            FilledTonalIconButton(
                onClick = onClear,
                enabled = enabled,
                modifier = Modifier.align(Alignment.TopEnd).size(28.dp),
            ) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.import_remove_icon), Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun FileRow(labelRes: Int, file: DraftFile?, enabled: Boolean, onChoose: () -> Unit, onRemove: () -> Unit) {
    val label = stringResource(labelRes)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                file?.let { it.fileName ?: label } ?: stringResource(R.string.import_file_missing),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        if (file == null) {
            OutlinedButton(onClick = onChoose, enabled = enabled) { Text(stringResource(R.string.import_choose_file)) }
        } else {
            IconButton(onClick = onRemove, enabled = enabled) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.import_remove_file, label))
            }
        }
    }
}
