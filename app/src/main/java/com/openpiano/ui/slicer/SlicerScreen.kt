package com.openpiano.ui.slicer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openpiano.R
import com.openpiano.domain.learn.SectionDraft
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LoopRange
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind
import com.openpiano.notation.render.NoteColorState
import com.openpiano.notation.view.ScoreView
import com.openpiano.notation.view.ScoreViewMode
import com.openpiano.session.MAX_BPM
import com.openpiano.session.MIN_BPM
import com.openpiano.ui.common.HeaderCard
import com.openpiano.ui.common.scoreCard
import com.openpiano.ui.learn.labelRes
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.roundToInt

private val BPM_RANGE = MIN_BPM.toFloat()..MAX_BPM.toFloat()
private val EDITOR_WIDTH = 360.dp

/** Everything the slicer can ask for; the stateless content has no other way to reach the view model. */
private class SlicerActions(
    val onBack: () -> Unit,
    val onSelectionChange: (IntRange) -> Unit,
    val onMeasureTap: (Int) -> Unit,
    val onLabelChange: (String) -> Unit,
    val onHandsChange: (HandSelection) -> Unit,
    val onBpmChange: (Float) -> Unit,
    val onSave: () -> Unit,
    val onNewSection: () -> Unit,
    val onEditSection: (Section) -> Unit,
    val onDeleteRequested: (Section) -> Unit,
    val onDeleteConfirmed: () -> Unit,
    val onDeleteDismissed: () -> Unit,
    val onRegenerateRequested: () -> Unit,
    val onRegenerateConfirmed: () -> Unit,
    val onRegenerateDismissed: () -> Unit,
)

/**
 * Edits the custom Learn sections of a piece. The selection on the score is the measure range of the section being
 * composed: drag its loop markers to resize it, or tap a measure to move it there with the same length.
 */
@Composable
fun SlicerScreen(viewModel: SlicerViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = remember(viewModel, onBack) {
        SlicerActions(
            onBack = onBack,
            onSelectionChange = viewModel::onSelectionChange,
            onMeasureTap = viewModel::onMeasureTap,
            onLabelChange = viewModel::onLabelChange,
            onHandsChange = viewModel::onHandsChange,
            onBpmChange = viewModel::onBpmChange,
            onSave = viewModel::onSave,
            onNewSection = viewModel::onNewSection,
            onEditSection = viewModel::onEditSection,
            onDeleteRequested = viewModel::onDeleteRequested,
            onDeleteConfirmed = viewModel::onDeleteConfirmed,
            onDeleteDismissed = viewModel::onDeleteDismissed,
            onRegenerateRequested = viewModel::onRegenerateRequested,
            onRegenerateConfirmed = viewModel::onRegenerateConfirmed,
            onRegenerateDismissed = viewModel::onRegenerateDismissed,
        )
    }
    SlicerContent(uiState, actions, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlicerContent(uiState: SlicerUiState, actions: SlicerActions, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        // The default insets leave a cutout out, which the score card must keep clear of in landscape.
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            HeaderCard(
                title = (uiState as? SlicerUiState.Ready)?.score?.title.orEmpty(),
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.session_back))
                    }
                },
            )
        },
    ) { padding ->
        when (uiState) {
            SlicerUiState.Loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            is SlicerUiState.Failed -> Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), Alignment.Center) {
                Text(text = uiState.message ?: stringResource(R.string.session_open_failed), textAlign = TextAlign.Center)
            }
            is SlicerUiState.Ready -> {
                ReadyContent(uiState, actions, Modifier.padding(padding))
                uiState.sectionToDelete?.let { DeleteDialog(it, actions.onDeleteConfirmed, actions.onDeleteDismissed) }
                if (uiState.isConfirmingRegenerate) RegenerateDialog(actions.onRegenerateConfirmed, actions.onRegenerateDismissed)
            }
        }
    }
}

/** The score takes the space left by the editor: above it in portrait, beside it in landscape. */
@Composable
private fun ReadyContent(state: SlicerUiState.Ready, actions: SlicerActions, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                ScorePane(state, actions, Modifier.weight(1f).fillMaxHeight())
                Editor(state, actions, Modifier.width(EDITOR_WIDTH).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                ScorePane(state, actions, Modifier.weight(1f).fillMaxWidth())
                Editor(state, actions, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ScorePane(state: SlicerUiState.Ready, actions: SlicerActions, modifier: Modifier = Modifier) {
    val noteColors = remember(state.score) { NoteColorState(state.score.notes.size) }
    ScoreView(
        score = state.score,
        mode = ScoreViewMode.VERTICAL,
        noteColors = noteColors,
        cursorTick = { state.score.measures[state.draft.range.first].startTick.toDouble() },
        followCursor = false,
        turnPagesAhead = false,
        activeHands = HandSelection.BOTH,
        loop = LoopRange.Measures(state.draft.range),
        // Selecting notes is off here, so the handles of the measure loop are the only source of changes.
        onLoopChange = { actions.onSelectionChange((it as LoopRange.Measures).measures) },
        onMeasureTap = actions.onMeasureTap,
        modifier = modifier.scoreCard(),
    )
}

@Composable
private fun Editor(state: SlicerUiState.Ready, actions: SlicerActions, modifier: Modifier = Modifier) {
    EditorList(
        draft = state.draft,
        measureCount = state.score.measures.size,
        canSave = state.canSave,
        customSections = state.customSections,
        automaticSections = state.automaticSections,
        actions = actions,
        modifier = modifier,
    )
}

@Composable
private fun EditorList(
    draft: SectionDraft,
    measureCount: Int,
    canSave: Boolean,
    customSections: List<Section>,
    automaticSections: List<Section>,
    actions: SlicerActions,
    modifier: Modifier = Modifier,
) {
    var showAutomatic by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "form") { SectionForm(draft, measureCount, canSave, actions) }
        item(key = "custom-header") {
            Text(
                text = stringResource(R.string.learn_group_custom),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (customSections.isEmpty()) {
            item(key = "custom-empty") { Text(stringResource(R.string.slicer_custom_empty), style = MaterialTheme.typography.bodyMedium) }
        }
        items(customSections, key = { it.id }) { section ->
            SectionItem(
                section = section,
                selected = draft.editing?.id == section.id,
                modifier = Modifier.clickable { actions.onEditSection(section) },
                trailing = {
                    IconButton(onClick = { actions.onDeleteRequested(section) }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.slicer_delete_section))
                    }
                },
            )
        }
        item(key = "automatic-header") {
            Row(
                Modifier.fillMaxWidth().clickable { showAutomatic = !showAutomatic }.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.slicer_automatic_title, automaticSections.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Icon(if (showAutomatic) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
        }
        item(key = "regenerate") {
            OutlinedButton(onClick = actions.onRegenerateRequested, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.slicer_regenerate))
            }
        }
        if (showAutomatic) {
            items(automaticSections, key = { it.id }) { SectionItem(it, selected = false) }
        }
    }
}

@Composable
private fun SectionForm(draft: SectionDraft, measureCount: Int, canSave: Boolean, actions: SlicerActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(if (draft.editing == null) R.string.slicer_new_section else R.string.slicer_edit_section),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.slicer_selection, draft.range.first + 1, draft.range.last + 1, measureCount),
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = draft.label,
            onValueChange = actions.onLabelChange,
            label = { Text(stringResource(R.string.slicer_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            HandSelection.entries.forEachIndexed { index, hands ->
                SegmentedButton(
                    selected = hands == draft.hands,
                    onClick = { actions.onHandsChange(hands) },
                    shape = SegmentedButtonDefaults.itemShape(index, HandSelection.entries.size),
                    label = { Text(stringResource(hands.labelRes())) },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tempo_bpm, draft.targetBpm.roundToInt()), Modifier.width(72.dp))
            Slider(
                value = draft.targetBpm.toFloat(),
                onValueChange = actions.onBpmChange,
                valueRange = BPM_RANGE,
                modifier = Modifier.weight(1f),
            )
        }
        if (draft.editing != null) {
            Text(stringResource(R.string.slicer_reset_hint), style = MaterialTheme.typography.labelSmall)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (draft.editing != null) {
                TextButton(onClick = actions.onNewSection) { Text(stringResource(R.string.slicer_new_section)) }
            }
            Button(onClick = actions.onSave, enabled = canSave) { Text(stringResource(R.string.slicer_save)) }
        }
    }
}

@Composable
private fun SectionItem(
    section: Section,
    selected: Boolean,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        // Rounded like the other cards on the background; clipped first, so that a press stays inside too.
        modifier = Modifier.clip(MaterialTheme.shapes.medium).then(modifier),
        headlineContent = { Text(section.label) },
        supportingContent = {
            Text(
                stringResource(
                    R.string.learn_section_details,
                    section.startMeasure + 1,
                    section.endMeasure + 1,
                    stringResource(section.hands.labelRes()),
                    section.targetBpm.roundToInt(),
                ),
            )
        },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else ListItemDefaults.containerColor,
        ),
    )
}

@Composable
private fun DeleteDialog(section: Section, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.slicer_delete_title)) },
        text = { Text(stringResource(R.string.slicer_delete_message, section.label)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.piece_delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
private fun RegenerateDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.slicer_regenerate_title)) },
        text = { Text(stringResource(R.string.slicer_regenerate_message)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.slicer_regenerate_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

private val previewActions = SlicerActions(
    onBack = {},
    onSelectionChange = {},
    onMeasureTap = {},
    onLabelChange = {},
    onHandsChange = {},
    onBpmChange = {},
    onSave = {},
    onNewSection = {},
    onEditSection = {},
    onDeleteRequested = {},
    onDeleteConfirmed = {},
    onDeleteDismissed = {},
    onRegenerateRequested = {},
    onRegenerateConfirmed = {},
    onRegenerateDismissed = {},
)

private val previewCustom = Section(1, 1, "Left hand run", SectionKind.CUSTOM, 4, 7, HandSelection.LEFT, 72.0, 9)

@Preview(showBackground = true)
@Composable
private fun EditorListPreview() {
    OpenPianoTheme {
        EditorList(
            draft = SectionDraft.forEditing(previewCustom),
            measureCount = 16,
            canSave = true,
            customSections = listOf(previewCustom),
            automaticSections = listOf(Section(2, 1, "Bars 1–2", SectionKind.MINCED, 0, 1, HandSelection.BOTH, 96.0, 0)),
            actions = previewActions,
        )
    }
}
