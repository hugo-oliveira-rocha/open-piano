package com.openpiano.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openpiano.R
import com.openpiano.data.PieceEntity
import com.openpiano.data.PieceFormat
import com.openpiano.ui.theme.OpenPianoTheme

@Composable
fun LibraryScreen(viewModel: LibraryViewModel, modifier: Modifier = Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LibraryContent(uiState, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryContent(uiState: LibraryUiState, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
    ) { padding ->
        when (uiState) {
            LibraryUiState.Loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            is LibraryUiState.Loaded -> if (uiState.pieces.isEmpty()) {
                EmptyLibrary(Modifier.padding(padding))
            } else {
                PieceList(uiState.pieces, padding)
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
private fun PieceList(pieces: List<PieceEntity>, contentPadding: PaddingValues) {
    LazyColumn(contentPadding = contentPadding) {
        items(pieces, key = { it.id }) { piece ->
            ListItem(
                headlineContent = { Text(piece.title) },
                supportingContent = { Text(stringResource(piece.format.labelRes())) },
            )
        }
    }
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
            LibraryUiState.Loaded(
                listOf(
                    PieceEntity(
                        id = 1,
                        title = "Clair de Lune",
                        format = PieceFormat.MUSICXML,
                        filePath = "/data/clair.musicxml",
                        baseBpm = 66.0,
                        userBpm = 60.0,
                        createdAt = 0,
                    ),
                ),
            ),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun EmptyLibraryPreview() {
    OpenPianoTheme { LibraryContent(LibraryUiState.Loaded(emptyList())) }
}
