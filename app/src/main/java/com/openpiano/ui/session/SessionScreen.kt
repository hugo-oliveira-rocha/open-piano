package com.openpiano.ui.session

import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openpiano.R
import com.openpiano.data.MixerChannel
import com.openpiano.data.Settings
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.KeySignature
import com.openpiano.domain.model.LoopRange
import com.openpiano.domain.model.Measure
import com.openpiano.domain.model.NoteEvent
import com.openpiano.domain.model.PPQ
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Spelling
import com.openpiano.domain.model.TempoChange
import com.openpiano.domain.model.TempoMap
import com.openpiano.domain.model.TimeSignature
import com.openpiano.midi.MidiPortRef
import com.openpiano.midi.MidiPorts
import com.openpiano.notation.render.NoteColorState
import com.openpiano.notation.view.ScoreView
import com.openpiano.notation.view.ScoreViewMode
import com.openpiano.session.SessionMode
import com.openpiano.ui.common.HeaderCard
import com.openpiano.ui.common.scoreCard
import com.openpiano.ui.devices.DeviceConfirmationDialog
import com.openpiano.ui.learn.labelRes
import com.openpiano.ui.theme.BrandNavy
import com.openpiano.ui.theme.OpenPianoTheme

private const val MIDDLE_C = 60

/** Everything the session screen can ask for; the stateless content has no other way to reach the view model. */
class SessionActions(
    val onBack: () -> Unit,
    val onDevicesClick: () -> Unit,
    val onDevicesConfirmed: (input: MidiPortRef, output: MidiPortRef?) -> Unit,
    val onDevicesDismissed: () -> Unit,
    val onViewModeChange: (ScoreViewMode) -> Unit,
    val onModeChange: (SessionMode) -> Unit,
    val onBackToStart: () -> Unit,
    val onPlayStopClick: () -> Unit,
    val onNextMeasure: () -> Unit,
    val onNextStep: () -> Unit,
    val onAutoAdvanceChange: (Boolean) -> Unit,
    val onLoopToggle: () -> Unit,
    val onLoopChange: (LoopRange) -> Unit,
    val onMeasureTap: (Int) -> Unit,
    val onHandsChange: (HandSelection) -> Unit,
    val onAccompanyChange: (Boolean) -> Unit,
    val onPlayAlongChange: (Boolean) -> Unit,
    val onListenChange: (Boolean) -> Unit,
    val onBpmChange: (Double) -> Unit,
    val onTapTempo: () -> Unit,
    val onBackingOffsetChange: (Int) -> Unit,
    val onVolumeChange: (MixerChannel, Float) -> Unit,
    val onVolumeChangeFinished: (MixerChannel) -> Unit,
    val onMutedChange: (MixerChannel, Boolean) -> Unit,
    val onLocalEchoChange: (Boolean) -> Unit,
    val onPlayOnPhoneChange: (Boolean) -> Unit,
    val onScreenPianoChange: (Boolean) -> Unit,
    val onScreenKeyDown: (pitch: Int, timestampNanos: Long) -> Unit,
    val onScreenKeyUp: (pitch: Int) -> Unit,
    val onLatencyTrimChange: (Int) -> Unit,
    val onLatencyTrimChangeFinished: () -> Unit,
    val onRetry: () -> Unit,
    val onResultsNextStep: () -> Unit,
    val onResultsClose: () -> Unit,
)

@Composable
fun SessionScreen(viewModel: SessionViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val ports by viewModel.ports.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val view = LocalView.current

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it.text(resources)) }
    }
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val actions = remember(viewModel, onBack) {
        SessionActions(
            onBack = onBack,
            onDevicesClick = viewModel::onDevicesClick,
            onDevicesConfirmed = viewModel::onDevicesConfirmed,
            onDevicesDismissed = viewModel::onDevicesDismissed,
            onViewModeChange = viewModel::onViewModeChange,
            onModeChange = viewModel::onModeChange,
            onBackToStart = viewModel::onBackToStart,
            onPlayStopClick = viewModel::onPlayStopClick,
            onNextMeasure = viewModel::onNextMeasure,
            onNextStep = viewModel::onNextStep,
            onAutoAdvanceChange = viewModel::onAutoAdvanceChange,
            onLoopToggle = viewModel::onLoopToggle,
            onLoopChange = viewModel::onLoopChange,
            onMeasureTap = viewModel::onMeasureTap,
            onHandsChange = viewModel::onHandsChange,
            onAccompanyChange = viewModel::onAccompanyChange,
            onPlayAlongChange = viewModel::onPlayAlongChange,
            onListenChange = viewModel::onListenChange,
            onBpmChange = viewModel::onBpmChange,
            onTapTempo = viewModel::onTapTempo,
            onBackingOffsetChange = viewModel::onBackingOffsetChange,
            onVolumeChange = viewModel::onVolumeChange,
            onVolumeChangeFinished = viewModel::onVolumeChangeFinished,
            onMutedChange = viewModel::onMutedChange,
            onLocalEchoChange = viewModel::onLocalEchoChange,
            onPlayOnPhoneChange = viewModel::onPlayOnPhoneChange,
            onScreenPianoChange = viewModel::onScreenPianoChange,
            onScreenKeyDown = viewModel::onScreenKeyDown,
            onScreenKeyUp = viewModel::onScreenKeyUp,
            onLatencyTrimChange = viewModel::onLatencyTrimChange,
            onLatencyTrimChangeFinished = viewModel::onLatencyTrimChangeFinished,
            onRetry = viewModel::onRetry,
            onResultsNextStep = viewModel::onPassedNextStep,
            onResultsClose = viewModel::onResultsDismissed,
        )
    }
    SessionContent(uiState, ports, snackbarHostState, viewModel::cursorTick, actions, modifier)
}

private fun SessionMessage.text(resources: Resources): String = when (this) {
    SessionMessage.ConnectionLost -> resources.getString(R.string.message_connection_lost)
    SessionMessage.ConnectionFailed -> resources.getString(R.string.message_connection_failed)
    SessionMessage.BackingTrackFailed -> resources.getString(R.string.message_backing_track_failed)
    is SessionMessage.StepAdvanced -> resources.getString(
        R.string.message_passed_next,
        next.section.label,
        resources.getString(next.step.hands.labelRes()),
        next.step.speedPercent,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionContent(
    uiState: SessionUiState,
    ports: MidiPorts,
    snackbarHostState: SnackbarHostState,
    cursorTick: () -> Double,
    actions: SessionActions,
    modifier: Modifier = Modifier,
) {
    var showMixer by rememberSaveable { mutableStateOf(false) }
    val ready = uiState as? SessionUiState.Ready
    // Only a landscape score may hide the top bar: that is where height is short, so with the piano it starts hidden.
    val canHideTopBar = ready != null && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Keyed on the piano, so that showing it hides the bar and hiding it brings the bar back.
    val screenPiano = ready?.settings?.screenPiano == true
    var topBarHidden by rememberSaveable(screenPiano) { mutableStateOf(screenPiano) }
    val showTopBar = !(canHideTopBar && topBarHidden)
    Scaffold(
        modifier = modifier,
        // The score card and the control bar handle the side and bottom insets themselves.
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top),
        topBar = {
            if (showTopBar) {
                HeaderCard(
                    title = ready?.score?.title.orEmpty(),
                    navigationIcon = {
                        IconButton(onClick = actions.onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.session_back))
                        }
                    },
                    actions = {
                        if (ready != null) {
                            ScreenPianoToggle(ready.settings.screenPiano, actions.onScreenPianoChange)
                            SessionMenu(ready, actions, onMixerClick = { showMixer = true })
                        }
                        if (canHideTopBar) {
                            IconButton(onClick = { topBarHidden = true }) {
                                Icon(Icons.Default.ExpandLess, contentDescription = stringResource(R.string.top_bar_hide))
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            ready?.let { state ->
                // Navy behind the piano, so that the screen does not show at the control bar's rounded corners.
                Column(if (state.settings.screenPiano) Modifier.background(BrandNavy) else Modifier) {
                    if (state.settings.screenPiano) {
                        ScreenPiano(
                            keys = state.pianoKeys,
                            startPitch = remember(state.score) { medianPitch(state.score) },
                            onKeyDown = actions.onScreenKeyDown,
                            onKeyUp = actions.onScreenKeyUp,
                        )
                    }
                    ControlBar(state, actions)
                }
            }
        },
        // The Scaffold puts the snackbar above these bars, of which the control bar keeps clear of the navigation bar.
        snackbarHost = {
            SnackbarHost(snackbarHostState, if (ready == null) Modifier.navigationBarsPadding() else Modifier)
        },
    ) { padding ->
        when (uiState) {
            SessionUiState.Loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            is SessionUiState.Failed -> Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), Alignment.Center) {
                Text(
                    text = uiState.message ?: stringResource(R.string.session_open_failed),
                    textAlign = TextAlign.Center,
                )
            }
            is SessionUiState.Ready -> {
                Box(Modifier.fillMaxSize().padding(padding)) {
                    ScorePane(
                        uiState,
                        cursorTick,
                        actions,
                        Modifier
                            .fillMaxSize()
                            // The whole card keeps clear of a cutout or side bar.
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .scoreCard(),
                    )
                    if (!showTopBar) {
                        ShowTopBarButton(onClick = { topBarHidden = false }, Modifier.align(Alignment.TopEnd))
                    }
                }
                if (showMixer) {
                    MixerSheet(
                        settings = uiState.settings,
                        hasBackingTrack = uiState.hasBackingTrack,
                        backingOffsetMs = uiState.backingOffsetMs,
                        onBackingOffsetChange = actions.onBackingOffsetChange,
                        onVolumeChange = actions.onVolumeChange,
                        onVolumeChangeFinished = actions.onVolumeChangeFinished,
                        onMutedChange = actions.onMutedChange,
                        onLocalEchoChange = actions.onLocalEchoChange,
                        onPlayOnPhoneChange = actions.onPlayOnPhoneChange,
                        onLatencyTrimChange = actions.onLatencyTrimChange,
                        onLatencyTrimChangeFinished = actions.onLatencyTrimChangeFinished,
                        onDismiss = { showMixer = false },
                    )
                }
                uiState.result?.let {
                    ResultsSheet(it, uiState.learn?.passed, actions.onRetry, actions.onResultsNextStep, actions.onResultsClose)
                }
                uiState.deviceDialog?.let {
                    DeviceConfirmationDialog(
                        ports = ports,
                        initialInputKey = it.rememberedInputKey,
                        initialOutputKey = it.rememberedOutputKey,
                        onConfirm = actions.onDevicesConfirmed,
                        onDismiss = actions.onDevicesDismissed,
                        onUseScreenPiano = { actions.onScreenPianoChange(true) },
                    )
                }
            }
        }
    }
}

/** The pitch in the middle of the piece, where the on-screen piano opens; middle C for a piece without notes. */
private fun medianPitch(score: Score): Int =
    score.notes.map { it.pitch }.sorted().let { it.getOrElse(it.size / 2) { MIDDLE_C } }

@Composable
private fun ScreenPianoToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    FilledIconToggleButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = IconButtonDefaults.filledIconToggleButtonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            checkedContainerColor = MaterialTheme.colorScheme.primary,
            checkedContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        Icon(Icons.Default.Piano, contentDescription = stringResource(R.string.screen_piano_toggle))
    }
}

/** Brings the hidden top bar back; kept small so that it covers as little of the score as it can. */
@Composable
private fun ShowTopBarButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            Icons.Default.ExpandMore,
            contentDescription = stringResource(R.string.top_bar_show),
            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.8f), CircleShape),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScorePane(
    state: SessionUiState.Ready,
    cursorTick: () -> Double,
    actions: SessionActions,
    modifier: Modifier = Modifier,
) {
    ScoreView(
        score = state.score,
        mode = state.settings.scoreViewMode,
        noteColors = state.noteColors,
        cursorTick = cursorTick,
        followCursor = state.isRunning,
        turnPagesAhead = state.mode == SessionMode.PLAY,
        activeHands = state.hands,
        loop = state.loop,
        onLoopChange = actions.onLoopChange,
        onMeasureTap = actions.onMeasureTap,
        modifier = modifier,
        canSelectNotes = state.learn == null && !state.isRunning,
    )
}

/**
 * Everything that is not needed while playing: the score view, whether the app plays the other hand, of which there
 * is none with both on, whether it plays the whole score, whether a Play take is only listened to, which a Learn step
 * cannot be, the mixer and the keyboard connection.
 */
@Composable
private fun SessionMenu(state: SessionUiState.Ready, actions: SessionActions, onMixerClick: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val oneHand = state.hands != HandSelection.BOTH
    fun choose(action: () -> Unit) {
        expanded = false
        action()
    }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.piece_more_options))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text(
                text = stringResource(R.string.session_view_mode),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
            Column(Modifier.selectableGroup()) {
                ScoreViewMode.entries.forEach { mode ->
                    CheckableItem(
                        label = stringResource(mode.labelRes()),
                        checked = mode == state.settings.scoreViewMode,
                        onClick = { choose { actions.onViewModeChange(mode) } },
                        oneOfMany = true,
                    )
                }
            }
            HorizontalDivider()
            CheckableItem(
                label = stringResource(R.string.hands_accompany),
                checked = state.accompany && oneHand,
                enabled = oneHand,
                onClick = { choose { actions.onAccompanyChange(!state.accompany) } },
            )
            CheckableItem(
                label = stringResource(R.string.hands_play_along),
                checked = state.playAlong,
                onClick = { choose { actions.onPlayAlongChange(!state.playAlong) } },
            )
            if (state.learn == null) {
                val playing = state.mode == SessionMode.PLAY
                CheckableItem(
                    label = stringResource(R.string.hands_listen),
                    checked = state.listen && playing,
                    enabled = playing,
                    onClick = { choose { actions.onListenChange(!state.listen) } },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.session_mixer)) },
                leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null) },
                onClick = { choose(onMixerClick) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.library_devices)) },
                leadingIcon = { Icon(Icons.Default.Piano, contentDescription = null) },
                onClick = { choose(actions.onDevicesClick) },
            )
        }
    }
}

/** A menu item with a check mark: a switch of its own, or with [oneOfMany] a radio button of a group. */
@Composable
private fun CheckableItem(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    oneOfMany: Boolean = false,
) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = onClick,
        modifier = Modifier.semantics {
            if (oneOfMany) {
                role = Role.RadioButton
                selected = checked
            } else {
                toggleableState = ToggleableState(checked)
            }
        },
        leadingIcon = { if (checked) Icon(Icons.Default.Check, contentDescription = null) },
        enabled = enabled,
    )
}

private fun ScoreViewMode.labelRes(): Int = when (this) {
    ScoreViewMode.VERTICAL -> R.string.view_mode_vertical
    ScoreViewMode.HORIZONTAL -> R.string.view_mode_horizontal
    ScoreViewMode.PAGED -> R.string.view_mode_paged
}

internal val previewScore: Score = run {
    val key = KeySignature(0)
    val time = TimeSignature(4, 4)
    val notes = listOf(
        NoteEvent(0, 60, Spelling.fromMidi(60, key), 0, PPQ * 2, Hand.RIGHT, voice = 1),
        NoteEvent(1, 64, Spelling.fromMidi(64, key), PPQ * 2, PPQ * 2, Hand.RIGHT, voice = 1),
        NoteEvent(2, 67, Spelling.fromMidi(67, key), time.ticksPerMeasure, PPQ * 4, Hand.RIGHT, voice = 1),
    )
    val measures = listOf(
        Measure(0, 0, time.ticksPerMeasure, time, key, notes.take(2)),
        Measure(1, time.ticksPerMeasure, time.ticksPerMeasure, time, key, notes.drop(2)),
    )
    Score("Preview piece", measures, TempoMap(listOf(TempoChange(0, 100.0))))
}

internal val previewActions = SessionActions(
    onBack = {},
    onDevicesClick = {},
    onDevicesConfirmed = { _, _ -> },
    onDevicesDismissed = {},
    onViewModeChange = {},
    onModeChange = {},
    onBackToStart = {},
    onPlayStopClick = {},
    onNextMeasure = {},
    onNextStep = {},
    onAutoAdvanceChange = {},
    onLoopToggle = {},
    onLoopChange = {},
    onMeasureTap = {},
    onHandsChange = {},
    onAccompanyChange = {},
    onPlayAlongChange = {},
    onListenChange = {},
    onBpmChange = {},
    onTapTempo = {},
    onBackingOffsetChange = {},
    onVolumeChange = { _, _ -> },
    onVolumeChangeFinished = {},
    onMutedChange = { _, _ -> },
    onLocalEchoChange = {},
    onPlayOnPhoneChange = {},
    onScreenPianoChange = {},
    onScreenKeyDown = { _, _ -> },
    onScreenKeyUp = {},
    onLatencyTrimChange = {},
    onLatencyTrimChangeFinished = {},
    onRetry = {},
    onResultsNextStep = {},
    onResultsClose = {},
)

@Preview(showBackground = true)
@Composable
private fun SessionContentPreview() {
    OpenPianoTheme {
        SessionContent(
            uiState = SessionUiState.Ready(
                score = previewScore,
                noteColors = remember { NoteColorState(previewScore.notes.size) },
                pianoKeys = remember { PianoKeyState() },
                settings = Settings(),
                userBpm = 96.0,
                mode = SessionMode.PLAY,
            ),
            ports = MidiPorts(emptyList(), emptyList()),
            snackbarHostState = remember { SnackbarHostState() },
            cursorTick = { 0.0 },
            actions = previewActions,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SessionContentFailedPreview() {
    OpenPianoTheme {
        SessionContent(
            uiState = SessionUiState.Failed(null),
            ports = MidiPorts(emptyList(), emptyList()),
            snackbarHostState = remember { SnackbarHostState() },
            cursorTick = { 0.0 },
            actions = previewActions,
        )
    }
}
