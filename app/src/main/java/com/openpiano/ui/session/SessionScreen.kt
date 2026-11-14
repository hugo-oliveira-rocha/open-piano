package com.openpiano.ui.session

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openpiano.R
import com.openpiano.data.MixerChannel
import com.openpiano.data.Settings
import com.openpiano.domain.learn.LearnPath
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.KeySignature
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
import com.openpiano.ui.devices.DeviceConfirmationDialog
import com.openpiano.ui.learn.labelRes
import com.openpiano.ui.theme.OpenPianoTheme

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
    val onLoopChange: (IntRange) -> Unit,
    val onMeasureTap: (Int) -> Unit,
    val onHandToggle: (Hand) -> Unit,
    val onAccompanyChange: (Boolean) -> Unit,
    val onBpmChange: (Double) -> Unit,
    val onTapTempo: () -> Unit,
    val onBackingOffsetChange: (Int) -> Unit,
    val onVolumeChange: (MixerChannel, Float) -> Unit,
    val onVolumeChangeFinished: (MixerChannel) -> Unit,
    val onMutedChange: (MixerChannel, Boolean) -> Unit,
    val onLocalEchoChange: (Boolean) -> Unit,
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
            onHandToggle = viewModel::onHandToggle,
            onAccompanyChange = viewModel::onAccompanyChange,
            onBpmChange = viewModel::onBpmChange,
            onTapTempo = viewModel::onTapTempo,
            onBackingOffsetChange = viewModel::onBackingOffsetChange,
            onVolumeChange = viewModel::onVolumeChange,
            onVolumeChangeFinished = viewModel::onVolumeChangeFinished,
            onMutedChange = viewModel::onMutedChange,
            onLocalEchoChange = viewModel::onLocalEchoChange,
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
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(ready?.score?.title.orEmpty()) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.session_back))
                    }
                },
                actions = {
                    if (ready != null) {
                        ViewModeMenu(ready.settings.scoreViewMode, actions.onViewModeChange)
                        IconButton(onClick = { showMixer = true }) {
                            Icon(Icons.Default.Tune, contentDescription = stringResource(R.string.session_mixer))
                        }
                        IconButton(onClick = actions.onDevicesClick) {
                            Icon(Icons.Default.Piano, contentDescription = stringResource(R.string.library_devices))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                ReadyContent(uiState, cursorTick, actions, Modifier.padding(padding))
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
                    )
                }
            }
        }
    }
}

/** The score takes the space left by the controls: above them in portrait, beside them in landscape. */
@Composable
private fun ReadyContent(
    state: SessionUiState.Ready,
    cursorTick: () -> Double,
    actions: SessionActions,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                ScorePane(state, cursorTick, actions, Modifier.weight(1f).fillMaxHeight())
                Controls(
                    state,
                    actions,
                    Modifier.width(CONTROLS_WIDTH).fillMaxHeight().verticalScroll(rememberScrollState()).padding(8.dp),
                )
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                ScorePane(state, cursorTick, actions, Modifier.weight(1f).fillMaxWidth())
                Controls(state, actions, Modifier.padding(8.dp))
            }
        }
    }
}

private val CONTROLS_WIDTH = 340.dp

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
        loopMeasures = state.loopMeasures,
        onLoopMeasuresChange = actions.onLoopChange,
        onMeasureTap = actions.onMeasureTap,
        modifier = modifier,
    )
}

@Composable
private fun Controls(state: SessionUiState.Ready, actions: SessionActions, modifier: Modifier = Modifier) {
    val learn = state.learn
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (learn == null) ModeSelector(state.mode, actions.onModeChange) else LearnBanner(learn, state.userBpm)
        if (state.mode == SessionMode.PLAY) {
            FeedbackIndicator(
                counters = state.counters,
                press = state.lastPress,
                lastPass = state.lastPass,
                neededAccuracy = learn?.let { LearnPath.PASS_ACCURACY },
            )
        }
        TransportBar(
            isRunning = state.isRunning,
            nextEnabled = !state.isRunning && (learn?.canSkip ?: true),
            nextDescription = stringResource(if (learn == null) R.string.transport_next_measure else R.string.transport_next_step),
            onBackToStart = actions.onBackToStart,
            onPlayStopClick = actions.onPlayStopClick,
            onNext = if (learn == null) actions.onNextMeasure else actions.onNextStep,
        ) {
            if (learn == null) {
                LoopToggleButton(loopEnabled = state.loopMeasures != null, onLoopToggle = actions.onLoopToggle)
            } else {
                AutoAdvanceToggleButton(state.settings.autoAdvance, actions.onAutoAdvanceChange)
            }
        }
        TempoControl(
            bpm = state.userBpm,
            enabled = !(state.isRunning && state.mode == SessionMode.PLAY),
            onBpmChange = actions.onBpmChange,
            onTapTempo = actions.onTapTempo,
        )
        HandsToggles(
            hands = state.hands,
            accompany = state.accompany,
            handsEditable = learn == null,
            onHandToggle = actions.onHandToggle,
            onAccompanyChange = actions.onAccompanyChange,
        )
    }
}

@Composable
private fun ModeSelector(mode: SessionMode, onModeChange: (SessionMode) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        SessionMode.entries.forEachIndexed { index, entry ->
            SegmentedButton(
                selected = entry == mode,
                onClick = { onModeChange(entry) },
                shape = SegmentedButtonDefaults.itemShape(index, SessionMode.entries.size),
                label = { Text(stringResource(entry.labelRes())) },
            )
        }
    }
}

@Composable
private fun ViewModeMenu(selected: ScoreViewMode, onChange: (ScoreViewMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.ViewAgenda, contentDescription = stringResource(R.string.session_view_mode))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ScoreViewMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(stringResource(mode.labelRes())) },
                    leadingIcon = if (mode == selected) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onChange(mode)
                    },
                )
            }
        }
    }
}

private fun SessionMode.labelRes(): Int = when (this) {
    SessionMode.PRACTICE -> R.string.mode_practice
    SessionMode.PLAY -> R.string.mode_play
}

private fun ScoreViewMode.labelRes(): Int = when (this) {
    ScoreViewMode.VERTICAL -> R.string.view_mode_vertical
    ScoreViewMode.HORIZONTAL -> R.string.view_mode_horizontal
    ScoreViewMode.PAGED -> R.string.view_mode_paged
}

private val previewScore: Score = run {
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

private val previewActions = SessionActions(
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
    onHandToggle = {},
    onAccompanyChange = {},
    onBpmChange = {},
    onTapTempo = {},
    onBackingOffsetChange = {},
    onVolumeChange = { _, _ -> },
    onVolumeChangeFinished = {},
    onMutedChange = { _, _ -> },
    onLocalEchoChange = {},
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
