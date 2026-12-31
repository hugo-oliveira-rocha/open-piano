package com.openpiano.ui.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.openpiano.domain.learn.PathPosition
import com.openpiano.domain.learn.SectionSteps
import com.openpiano.domain.learn.StepStatus
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LearnStep
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind
import com.openpiano.ui.common.HeaderCard
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.roundToInt

private const val PERCENT = 100

private val GROUP_ORDER = listOf(SectionKind.CUSTOM, SectionKind.MINCED, SectionKind.CHOPPED, SectionKind.WHOLE)

@Composable
fun LearnPathScreen(
    viewModel: LearnViewModel,
    onStepClick: (PathPosition) -> Unit,
    onEditSections: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LearnPathContent(uiState, onStepClick, onEditSections, onBack, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LearnPathContent(
    uiState: LearnUiState,
    onStepClick: (PathPosition) -> Unit,
    onEditSections: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            HeaderCard(
                title = (uiState as? LearnUiState.Loaded)?.title.orEmpty(),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.session_back))
                    }
                },
                actions = {
                    IconButton(onClick = onEditSections) {
                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit_sections))
                    }
                },
            )
        },
    ) { padding ->
        when (uiState) {
            LearnUiState.Loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            is LearnUiState.Failed -> Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), Alignment.Center) {
                Text(text = uiState.message ?: stringResource(R.string.session_open_failed), textAlign = TextAlign.Center)
            }
            is LearnUiState.Loaded -> PathList(uiState, onStepClick, Modifier.padding(padding))
        }
    }
}

@Composable
private fun PathList(state: LearnUiState.Loaded, onStepClick: (PathPosition) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "summary") { Summary(state.path, state.next, onStepClick) }
        for (kind in GROUP_ORDER) {
            val group = state.path.filter { it.section.kind == kind }
            if (group.isEmpty()) continue
            item(key = "header-${kind.name}") {
                Text(
                    text = stringResource(kind.titleRes()),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(group, key = { it.section.id }) { steps ->
                SectionCard(
                    steps = steps,
                    current = state.next?.takeIf { it.section.id == steps.section.id }?.step,
                    onStepClick = { onStepClick(PathPosition(steps.section, it)) },
                )
            }
        }
    }
}

@Composable
private fun Summary(path: List<SectionSteps>, next: PathPosition?, onStepClick: (PathPosition) -> Unit) {
    val total = path.sumOf { it.statuses.size }
    val passed = path.sumOf { it.passedCount }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinearProgressIndicator(progress = { if (total == 0) 0f else passed.toFloat() / total }, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.learn_overall_progress, passed, total), style = MaterialTheme.typography.labelLarge)
        if (next != null) {
            Button(onClick = { onStepClick(next) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.learn_continue))
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.learn_all_mastered), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun SectionCard(steps: SectionSteps, current: LearnStep?, onStepClick: (LearnStep) -> Unit, modifier: Modifier = Modifier) {
    val section = steps.section
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(section.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (steps.isMastered) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = stringResource(R.string.learn_mastered),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    stringResource(R.string.learn_overall_progress, steps.passedCount, steps.statuses.size),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Text(
                text = stringResource(
                    R.string.learn_section_details,
                    section.startMeasure + 1,
                    section.endMeasure + 1,
                    stringResource(section.hands.labelRes()),
                    section.targetBpm.roundToInt(),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (status in steps.statuses) {
                    StepChip(status, isCurrent = status.step == current, onClick = { onStepClick(status.step) })
                }
            }
            if (steps.statuses.any { !it.unlocked }) {
                Text(stringResource(R.string.learn_locked_hint), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun StepChip(status: StepStatus, isCurrent: Boolean, onClick: () -> Unit) {
    val hands = stringResource(status.step.hands.labelRes())
    val speed = status.step.speedPercent
    val best = status.bestAccuracy
    val icon = when {
        status.passed -> Icons.Default.Check
        !status.unlocked -> Icons.Default.Lock
        else -> null
    }
    AssistChip(
        onClick = onClick,
        enabled = status.unlocked,
        label = {
            if (status.passed && best != null) {
                Text(stringResource(R.string.learn_step_chip_passed, hands, speed, (best * PERCENT).roundToInt()))
            } else {
                Text(stringResource(R.string.learn_step_chip, hands, speed))
            }
        },
        leadingIcon = icon?.let { { Icon(it, contentDescription = null, Modifier.size(AssistChipDefaults.IconSize)) } },
        colors = if (isCurrent) {
            AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        } else {
            AssistChipDefaults.assistChipColors()
        },
    )
}

private fun SectionKind.titleRes(): Int = when (this) {
    SectionKind.CUSTOM -> R.string.learn_group_custom
    SectionKind.MINCED -> R.string.learn_group_minced
    SectionKind.CHOPPED -> R.string.learn_group_chopped
    SectionKind.WHOLE -> R.string.learn_group_whole
}

private val previewSection = Section(1, 1, "Bars 1–2", SectionKind.MINCED, 0, 1, HandSelection.BOTH, 96.0, 0)

private val previewPath = listOf(
    SectionSteps(
        previewSection,
        listOf(
            StepStatus(LearnStep(HandSelection.RIGHT, 60), bestAccuracy = 0.95f, passed = true, unlocked = true),
            StepStatus(LearnStep(HandSelection.LEFT, 60), bestAccuracy = 0.7f, passed = false, unlocked = true),
            StepStatus(LearnStep(HandSelection.BOTH, 60), bestAccuracy = null, passed = false, unlocked = false),
        ),
    ),
)

@Preview(showBackground = true)
@Composable
private fun LearnPathContentPreview() {
    OpenPianoTheme {
        LearnPathContent(
            uiState = LearnUiState.Loaded(
                title = "Clair de Lune",
                path = previewPath,
                next = PathPosition(previewSection, LearnStep(HandSelection.LEFT, 60)),
            ),
            onStepClick = {},
            onEditSections = {},
            onBack = {},
        )
    }
}
