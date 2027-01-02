package com.openpiano.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openpiano.R
import com.openpiano.data.Settings
import com.openpiano.domain.learn.LearnPath
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LearnStep
import com.openpiano.domain.model.LoopRange
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind
import com.openpiano.notation.render.NoteColorState
import com.openpiano.session.SessionMode
import com.openpiano.ui.theme.BrandNavy
import com.openpiano.ui.theme.DockTheme
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.roundToInt

// From a bar width of their sum on, everything fits in one row. Only the second part, the mode switch, grows with
// the font size; the buttons and the padding around them do not.
private val ONE_ROW_FIXED_WIDTH = 496.dp

private val ONE_ROW_MAX_WIDTH = 960.dp
private val TWO_ROW_MAX_WIDTH = 480.dp

private val BAR_CORNER = 16.dp
private val BAR_PADDING = 4.dp

private val ONE_ROW_PLAY_SIZE = 56.dp // landscape height is short
private val TWO_ROW_PLAY_SIZE = 64.dp

private val MODE_SELECTOR_WIDTH = 152.dp
private val LEARN_BANNER_WIDTH = 248.dp
private val PILL_PADDING = 4.dp
private val SWITCH_PADDING = 4.dp
private val MIN_MODE_LABEL_SIZE = 10.sp
private const val SWITCH_TRACK_ALPHA = 0.08f

private val TEMPO_POPUP_WIDTH = 328.dp // fits a screen 360 dp wide
private val TEMPO_POPUP_CORNER = 20.dp
private val TEMPO_POPUP_LIFT = 16.dp // the tempo button is shorter than its row; this clears the row, with a gap

/**
 * The session controls, in a navy bar across the bottom of the screen with the mode switch and the play button on a
 * white pill in its middle: one row where the width allows it, otherwise two. A Learn session fixes the mode and the
 * hands, so its banner takes the place of the mode switch and there is no hands selector.
 */
@Composable
fun ControlBar(state: SessionUiState.Ready, actions: SessionActions, modifier: Modifier = Modifier) {
    // Text grows with the font size, so the widths that must hold it do too.
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    DockTheme {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = BAR_CORNER, topEnd = BAR_CORNER),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    )
                    .padding(horizontal = BAR_PADDING, vertical = 8.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                val oneRow = maxWidth >= ONE_ROW_FIXED_WIDTH + MODE_SELECTOR_WIDTH * fontScale
                val maxContentWidth = if (oneRow) ONE_ROW_MAX_WIDTH else TWO_ROW_MAX_WIDTH
                Column(
                    modifier = Modifier.widthIn(max = maxContentWidth).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (state.mode == SessionMode.PLAY) {
                        val feedbackModifier = Modifier.padding(horizontal = 16.dp)
                        if (state.listen) {
                            Text(
                                text = stringResource(R.string.feedback_listening),
                                modifier = feedbackModifier,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        } else {
                            FeedbackIndicator(
                                counters = state.counters,
                                press = state.lastPress,
                                lastPass = state.lastPass,
                                neededAccuracy = state.learn?.let { LearnPath.PASS_ACCURACY },
                                modifier = feedbackModifier,
                            )
                        }
                    }
                    if (oneRow) OneRow(state, actions, fontScale) else TwoRows(state, actions, fontScale)
                }
            }
        }
    }
}

/** Equal weights on both sides keep the pill in the middle of the bar. */
@Composable
private fun OneRow(state: SessionUiState.Ready, actions: SessionActions, fontScale: Float) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            TempoButton(state, actions)
            BackToStartButton(state, actions)
        }
        PlayPill(state, actions, ONE_ROW_PLAY_SIZE, fontScale)
        Row(Modifier.weight(1f), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            NextButton(state, actions)
            RepeatToggle(state, actions)
            if (state.learn == null) HandsSelector(state.hands, actions.onHandsChange)
        }
    }
}

/** The settings above the pill, which has the buttons that move the start position beside it. */
@Composable
private fun TwoRows(state: SessionUiState.Ready, actions: SessionActions, fontScale: Float) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
        TempoButton(state, actions)
        RepeatToggle(state, actions)
        if (state.learn == null) HandsSelector(state.hands, actions.onHandsChange)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
        BackToStartButton(state, actions)
        PlayPill(state, actions, TWO_ROW_PLAY_SIZE, fontScale, Modifier.weight(1f, fill = false))
        NextButton(state, actions)
    }
}

/** White in both system themes, holding what starts a take: the mode, or the Learn step, and the play button. */
@Composable
private fun PlayPill(
    state: SessionUiState.Ready,
    actions: SessionActions,
    playSize: Dp,
    fontScale: Float,
    modifier: Modifier = Modifier,
) {
    val learn = state.learn
    Surface(modifier = modifier, shape = CircleShape, color = Color.White, contentColor = BrandNavy) {
        Row(
            modifier = Modifier.padding(PILL_PADDING),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The play button is measured first, so what stands beside it gets what is left and no more.
            val rest = Modifier.weight(1f, fill = false)
            if (learn == null) {
                ModeSelector(state.mode, actions.onModeChange, rest.width(MODE_SELECTOR_WIDTH * fontScale))
            } else {
                LearnBanner(learn, state.userBpm, rest.widthIn(max = LEARN_BANNER_WIDTH).padding(start = 16.dp))
            }
            PlayStopButton(state.isRunning, actions.onPlayStopClick, Modifier.size(playSize))
        }
    }
}

@Composable
private fun BackToStartButton(state: SessionUiState.Ready, actions: SessionActions) {
    BackToStartButton(enabled = !state.isRunning, onClick = actions.onBackToStart)
}

@Composable
private fun NextButton(state: SessionUiState.Ready, actions: SessionActions) {
    val learn = state.learn
    NextButton(
        // A segment fixes the start at its first note, so there is no next measure to start from.
        enabled = !state.isRunning && (learn?.canSkip ?: (state.loop !is LoopRange.Notes)),
        description = stringResource(
            if (learn == null) R.string.transport_next_measure else R.string.transport_next_step,
        ),
        onClick = if (learn == null) actions.onNextMeasure else actions.onNextStep,
    )
}

/** The loop of a free session, or in its place the auto-advance of a Learn session. */
@Composable
private fun RepeatToggle(state: SessionUiState.Ready, actions: SessionActions) {
    if (state.learn == null) {
        LoopToggleButton(loopEnabled = state.loop != null, onLoopToggle = actions.onLoopToggle)
    } else {
        AutoAdvanceToggleButton(state.settings.autoAdvance, actions.onAutoAdvanceChange)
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
            // A tone lighter than the bar, so that it reads as lying above it.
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

/** A switch between the session modes, on the white pill: the selected one is navy. */
@Composable
private fun ModeSelector(mode: SessionMode, onModeChange: (SessionMode) -> Unit, modifier: Modifier = Modifier) {
    val labelStyle = MaterialTheme.typography.labelLarge
    Row(
        modifier
            .background(BrandNavy.copy(alpha = SWITCH_TRACK_ALPHA), CircleShape)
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
                    .background(if (selected) BrandNavy else Color.Transparent)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onModeChange(entry) })
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(entry.labelRes()),
                    color = if (selected) Color.White else BrandNavy,
                    style = labelStyle,
                    maxLines = 1,
                    // Shrinks rather than cuts the word where a large font meets a narrow screen.
                    autoSize = TextAutoSize.StepBased(minFontSize = MIN_MODE_LABEL_SIZE, maxFontSize = labelStyle.fontSize),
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
                pianoKeys = remember { PianoKeyState() },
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

@Preview(widthDp = 360, fontScale = 2f)
@Composable
private fun ControlBarLargeFontPreview() {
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
