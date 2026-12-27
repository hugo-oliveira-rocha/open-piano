package com.openpiano.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.data.Settings
import com.openpiano.domain.learn.LearnPath
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LearnStep
import com.openpiano.domain.model.LoopRange
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind
import com.openpiano.notation.render.NoteColorState
import com.openpiano.notation.view.SCORE_PAPER
import com.openpiano.session.SessionMode
import com.openpiano.ui.theme.DockTheme
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.roundToInt

// From a dock width of their sum on, everything fits in one row. Only the second part, the mode switch and the
// tempo, grows with the font size; the buttons and the padding around them do not.
private val ONE_ROW_FIXED_WIDTH = 380.dp
private val ONE_ROW_TEXT_WIDTH = 220.dp

private val ONE_ROW_MAX_WIDTH = 840.dp
private val TWO_ROW_MAX_WIDTH = 480.dp

private val DOCK_CORNER = 28.dp
private val DOCK_ELEVATION = 8.dp
private val DOCK_MARGIN = 12.dp

private val ONE_ROW_PLAY_SIZE = 56.dp // landscape height is short
private val TWO_ROW_PLAY_SIZE = 64.dp

private val MODE_SELECTOR_WIDTH = 152.dp
private val SWITCH_PADDING = 4.dp

private val TEMPO_POPUP_WIDTH = 328.dp // fits a screen 360 dp wide
private val TEMPO_POPUP_CORNER = 20.dp
private val TEMPO_POPUP_LIFT = 16.dp // the tempo button is shorter than its row; this clears the row, with a gap

/** Fades the score out behind the dock, so that no notes peek out below and beside it. */
private val DOCK_BACKDROP = Brush.verticalGradient(0f to SCORE_PAPER.copy(alpha = 0f), 0.5f to SCORE_PAPER)

/**
 * The session controls, in a dock that floats over the bottom of the score: one row where the width allows it,
 * otherwise two. A Learn session fixes the mode and the hands, so its banner takes the place of those two
 * selectors. Only the dock itself takes touches; the space around it leaves them to the score.
 */
@Composable
fun ControlBar(state: SessionUiState.Ready, actions: SessionActions, modifier: Modifier = Modifier) {
    // Text grows with the font size, so the widths that must hold it do too.
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    DockTheme {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxWidth()
                // Drawing only, so touches beside the dock still reach the score.
                .background(DOCK_BACKDROP)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
                .padding(start = DOCK_MARGIN, end = DOCK_MARGIN, bottom = DOCK_MARGIN),
            contentAlignment = Alignment.TopCenter,
        ) {
            val oneRowMinWidth = ONE_ROW_FIXED_WIDTH + ONE_ROW_TEXT_WIDTH * fontScale
            val oneRow = minOf(maxWidth, ONE_ROW_MAX_WIDTH) >= oneRowMinWidth
            Surface(
                modifier = Modifier.widthIn(max = if (oneRow) ONE_ROW_MAX_WIDTH else TWO_ROW_MAX_WIDTH).fillMaxWidth(),
                shape = RoundedCornerShape(DOCK_CORNER),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = DOCK_ELEVATION,
            ) {
                Column(Modifier.padding(vertical = 8.dp)) {
                    if (state.mode == SessionMode.PLAY) {
                        FeedbackIndicator(
                            counters = state.counters,
                            press = state.lastPress,
                            lastPass = state.lastPass,
                            neededAccuracy = state.learn?.let { LearnPath.PASS_ACCURACY },
                            modifier = Modifier.padding(start = 20.dp, top = 4.dp, end = 20.dp, bottom = 4.dp),
                        )
                    }
                    if (oneRow) OneRow(state, actions, fontScale) else TwoRows(state, actions, fontScale)
                }
            }
        }
    }
}

@Composable
private fun OneRow(state: SessionUiState.Ready, actions: SessionActions, fontScale: Float) {
    val learn = state.learn
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (learn == null) {
            ModeSelector(state.mode, actions.onModeChange, Modifier.width(MODE_SELECTOR_WIDTH * fontScale))
        } else {
            LearnBanner(learn, state.userBpm, Modifier.weight(1f).padding(horizontal = 8.dp))
        }
        TempoButton(state, actions)
        Transport(state, actions, ONE_ROW_PLAY_SIZE)
        if (learn == null) {
            HandsSelector(state.hands, actions.onHandsChange)
        }
    }
}

/** Mode and hands above the transport, whose play button is in the middle of the dock. */
@Composable
private fun TwoRows(state: SessionUiState.Ready, actions: SessionActions, fontScale: Float) {
    val learn = state.learn
    Column {
        if (learn == null) {
            // With a large font on a narrow screen the hands move below the mode rather than squeeze its labels.
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ModeSelector(state.mode, actions.onModeChange, Modifier.width(MODE_SELECTOR_WIDTH * fontScale))
                HandsSelector(state.hands, actions.onHandsChange)
            }
        } else {
            LearnBanner(learn, state.userBpm, Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
        val transportModifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
        Transport(state, actions, TWO_ROW_PLAY_SIZE, transportModifier) {
            TempoButton(state, actions, Modifier.weight(1f, fill = false))
        }
    }
}

@Composable
private fun Transport(
    state: SessionUiState.Ready,
    actions: SessionActions,
    playSize: Dp,
    modifier: Modifier = Modifier,
    leading: (@Composable RowScope.() -> Unit)? = null,
) {
    val learn = state.learn
    TransportBar(
        isRunning = state.isRunning,
        // A segment fixes the start at its first note, so there is no next measure to start from.
        nextEnabled = !state.isRunning && (learn?.canSkip ?: (state.loop !is LoopRange.Notes)),
        nextDescription = stringResource(
            if (learn == null) R.string.transport_next_measure else R.string.transport_next_step,
        ),
        onBackToStart = actions.onBackToStart,
        onPlayStopClick = actions.onPlayStopClick,
        onNext = if (learn == null) actions.onNextMeasure else actions.onNextStep,
        playSize = playSize,
        modifier = modifier,
        leading = leading,
    ) {
        if (learn == null) {
            LoopToggleButton(loopEnabled = state.loop != null, onLoopToggle = actions.onLoopToggle)
        } else {
            AutoAdvanceToggleButton(state.settings.autoAdvance, actions.onAutoAdvanceChange)
        }
    }
}

/** The tempo, which opens its controls in a popup. It cannot change during a Play take. */
@Composable
private fun TempoButton(state: SessionUiState.Ready, actions: SessionActions, modifier: Modifier = Modifier) {
    val enabled = !(state.isRunning && state.mode == SessionMode.PLAY)
    // Keyed on [enabled] so that a popup that is open when a take starts is closed for good.
    var expanded by remember(enabled) { mutableStateOf(false) }
    Box(modifier) {
        TextButton(
            onClick = { expanded = true },
            enabled = enabled,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            contentPadding = PaddingValues(horizontal = 8.dp),
        ) {
            // Two lines: the number goes above the unit when a large font leaves no room beside it.
            Text(stringResource(R.string.tempo_bpm, state.userBpm.roundToInt()), textAlign = TextAlign.Center, maxLines = 2)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            offset = DpOffset(0.dp, -TEMPO_POPUP_LIFT),
            shape = RoundedCornerShape(TEMPO_POPUP_CORNER),
            // A tone lighter than the dock, so that it reads as lying above it.
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            TempoControl(
                bpm = state.userBpm,
                enabled = enabled,
                onBpmChange = actions.onBpmChange,
                onTapTempo = actions.onTapTempo,
                modifier = Modifier.width(TEMPO_POPUP_WIDTH).padding(horizontal = 8.dp),
            )
        }
    }
}

/** A pill switch between the session modes. */
@Composable
private fun ModeSelector(mode: SessionMode, onModeChange: (SessionMode) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)
            .padding(SWITCH_PADDING)
            .selectableGroup(),
    ) {
        SessionMode.entries.forEach { entry ->
            val selected = entry == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onModeChange(entry) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(entry.labelRes()),
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun SessionMode.labelRes(): Int = when (this) {
    SessionMode.PRACTICE -> R.string.mode_practice
    SessionMode.PLAY -> R.string.mode_play
}

@Composable
private fun PreviewControlBar(learn: LearnState? = null) {
    OpenPianoTheme {
        ControlBar(
            state = SessionUiState.Ready(
                score = previewScore,
                noteColors = remember { NoteColorState(previewScore.notes.size) },
                settings = Settings(),
                userBpm = 96.0,
                mode = SessionMode.PLAY,
                hands = HandSelection.RIGHT,
                learn = learn,
            ),
            actions = previewActions,
        )
    }
}

@Preview(widthDp = 360)
@Composable
private fun ControlBarNarrowPreview() {
    PreviewControlBar()
}

@Preview(widthDp = 800)
@Composable
private fun ControlBarWidePreview() {
    PreviewControlBar()
}

@Preview(widthDp = 360)
@Composable
private fun ControlBarLearnPreview() {
    PreviewControlBar(
        LearnState(
            section = Section(1, 1, "Bars 1-2", SectionKind.MINCED, 0, 1, HandSelection.BOTH, 96.0, 0),
            step = LearnStep(HandSelection.RIGHT, 60),
            canSkip = true,
        ),
    )
}
