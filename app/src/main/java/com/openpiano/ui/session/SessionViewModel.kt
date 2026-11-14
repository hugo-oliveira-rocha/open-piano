package com.openpiano.ui.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openpiano.audio.AudioEngine
import com.openpiano.data.ChannelSettings
import com.openpiano.data.MixerChannel
import com.openpiano.data.PieceDao
import com.openpiano.data.PieceEntity
import com.openpiano.data.Settings
import com.openpiano.data.SettingsStore
import com.openpiano.domain.eval.Judgement
import com.openpiano.domain.eval.PerformanceReport
import com.openpiano.domain.model.Hand
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.Score
import com.openpiano.importer.ImportException
import com.openpiano.importer.ScoreLoader
import com.openpiano.midi.MidiConnectionManager
import com.openpiano.midi.MidiInputListener
import com.openpiano.midi.MidiPortRef
import com.openpiano.notation.render.NoteColor
import com.openpiano.notation.render.NoteColorState
import com.openpiano.notation.view.ScoreViewMode
import com.openpiano.session.MAX_BPM
import com.openpiano.session.MIN_BPM
import com.openpiano.session.PlayCounters
import com.openpiano.session.SessionController
import com.openpiano.session.SessionMode
import com.openpiano.session.SessionOutput
import com.openpiano.session.SessionSink
import com.openpiano.session.TakeResult
import com.openpiano.session.TapTempo
import com.openpiano.transport.PlaybackRunner
import com.openpiano.transport.PlaybackScheduler
import com.openpiano.transport.TransportClock
import com.openpiano.ui.devices.DeviceConnector
import com.openpiano.ui.devices.DeviceDialogState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

sealed interface SessionUiState {
    data object Loading : SessionUiState

    /** [message] is null when there is nothing more specific to say than that the piece could not be opened. */
    data class Failed(val message: String?) : SessionUiState

    data class Ready(
        val score: Score,
        val noteColors: NoteColorState,
        val settings: Settings,
        val userBpm: Double,
        val mode: SessionMode = SessionMode.PRACTICE,
        val isRunning: Boolean = false,
        val startMeasure: Int = 0,
        val loopMeasures: IntRange? = null,
        val hands: HandSelection = HandSelection.BOTH,
        val accompany: Boolean = false,
        val counters: PlayCounters = PlayCounters(),
        val lastPress: Judgement? = null,
        /** Result of the previous pass of a looping Play take. */
        val lastPass: PerformanceReport? = null,
        val result: TakeResult? = null,
        val deviceDialog: DeviceDialogState? = null,
    ) : SessionUiState
}

sealed interface SessionMessage {
    data object ConnectionLost : SessionMessage
    data object ConnectionFailed : SessionMessage
}

/** A key press or release from the keyboard, with the time the keyboard reported it. */
private class KeyEvent(val pitch: Int, val isDown: Boolean, val timestampNanos: Long)

private const val TICK_INTERVAL_MS = 16L
private const val BPM_SAVE_DELAY_MS = 500L
private const val NANOS_PER_MILLI = 1_000_000L

class SessionViewModel(
    private val pieceId: Long,
    private val pieceDao: PieceDao,
    private val settingsStore: SettingsStore,
    private val midiConnectionManager: MidiConnectionManager,
    private val deviceConnector: DeviceConnector,
    private val audioEngine: AudioEngine,
) : ViewModel() {
    private val _uiState = MutableStateFlow<SessionUiState>(SessionUiState.Loading)
    val uiState: StateFlow<SessionUiState> = _uiState.asStateFlow()

    val ports = midiConnectionManager.ports

    private val messageChannel = Channel<SessionMessage>(Channel.BUFFERED)
    val messages: Flow<SessionMessage> = messageChannel.receiveAsFlow()

    /** Where the cursor rests when the clock is not moving it. Being snapshot state, it redraws the score. */
    private var restingCursorTick by mutableDoubleStateOf(0.0)

    private var controller: SessionController? = null
    private lateinit var piece: PieceEntity
    private var tickJob: Job? = null
    private var bpmSaveJob: Job? = null
    private val tapTempo = TapTempo()

    // Read on the MIDI and playback threads.
    @Volatile
    private var settings = Settings()

    private val keyEvents = Channel<KeyEvent>(Channel.UNLIMITED)

    private val midiListener = object : MidiInputListener {
        override fun onNoteOn(pitch: Int, velocity: Int, timestampNanos: Long) {
            if (settings.localEcho) audioEngine.noteOn(pitch, velocity)
            keyEvents.trySend(KeyEvent(pitch, isDown = true, timestampNanos))
        }

        override fun onNoteOff(pitch: Int, timestampNanos: Long) {
            if (settings.localEcho) audioEngine.noteOff(pitch)
            keyEvents.trySend(KeyEvent(pitch, isDown = false, timestampNanos))
        }

        override fun onSustain(down: Boolean, timestampNanos: Long) {
            if (settings.localEcho) audioEngine.sustain(down)
        }
    }

    init {
        midiConnectionManager.setListener(midiListener)
        viewModelScope.launch {
            // Hopping to the main thread through a channel keeps the order and the press timestamps.
            for (event in keyEvents) {
                if (event.isDown) controller?.onNoteOn(event.pitch, event.timestampNanos) else controller?.onNoteOff(event.pitch)
            }
        }
        viewModelScope.launch {
            midiConnectionManager.connection.collect { connection ->
                val running = controller?.takeIf { it.isRunning }
                if (connection == null && running != null) {
                    running.stop()
                    messageChannel.send(SessionMessage.ConnectionLost)
                }
            }
        }
        viewModelScope.launch { load() }
    }

    /** Position of the score cursor; called in the draw phase. */
    fun cursorTick(): Double {
        val resting = restingCursorTick
        return controller?.playCursorTick(System.nanoTime()) ?: resting
    }

    fun onStart() = audioEngine.start()

    fun onStop() {
        controller?.stop()
        audioEngine.stop()
        if (bpmSaveJob?.isActive == true) {
            bpmSaveJob?.cancel()
            saveBpm()
        }
    }

    fun onModeChange(mode: SessionMode) {
        controller?.stop()
        updateReady { it.copy(mode = mode) }
    }

    fun onPlayStopClick() {
        val controller = controller ?: return
        if (controller.isRunning) controller.stop() else startTake()
    }

    fun onRetry() = startTake()

    fun onResultsDismissed() = updateReady { it.copy(result = null) }

    fun onBackToStart() {
        controller?.backToStart()
    }

    fun onNextMeasure() {
        controller?.nextMeasure()
    }

    fun onMeasureTap(measureIndex: Int) {
        controller?.tapMeasure(measureIndex)
    }

    fun onLoopToggle() {
        controller?.toggleLoop()
    }

    fun onLoopChange(measures: IntRange) {
        controller?.setLoop(measures)
    }

    fun onHandToggle(hand: Hand) {
        val ready = _uiState.value as? SessionUiState.Ready ?: return
        val right = ready.hands.includes(Hand.RIGHT) != (hand == Hand.RIGHT)
        val left = ready.hands.includes(Hand.LEFT) != (hand == Hand.LEFT)
        val hands = when {
            right && left -> HandSelection.BOTH
            right -> HandSelection.RIGHT
            left -> HandSelection.LEFT
            else -> return
        }
        controller?.setHands(hands)
        updateReady { it.copy(hands = hands) }
    }

    fun onAccompanyChange(accompany: Boolean) {
        controller?.setAccompany(accompany)
        updateReady { it.copy(accompany = accompany) }
    }

    fun onBpmChange(bpm: Double) {
        val controller = controller ?: return
        val clamped = bpm.coerceIn(MIN_BPM.toDouble(), MAX_BPM.toDouble())
        piece = piece.copy(userBpm = clamped)
        controller.tempoScale = clamped / piece.baseBpm
        updateReady { it.copy(userBpm = clamped) }
        bpmSaveJob?.cancel()
        bpmSaveJob = viewModelScope.launch {
            delay(BPM_SAVE_DELAY_MS)
            pieceDao.update(piece)
        }
    }

    fun onTapTempo() {
        tapTempo.tap(System.nanoTime())?.let { onBpmChange(it.toDouble()) }
    }

    fun onVolumeChange(channel: MixerChannel, volume: Float) {
        updateSettings { it.withChannel(channel) { channelSettings -> channelSettings.copy(volume = volume) } }
    }

    /** Persists the volume once the slider is released, not on every step of the drag. */
    fun onVolumeChangeFinished(channel: MixerChannel) {
        val volume = settings.channel(channel).volume
        viewModelScope.launch { settingsStore.setVolume(channel, volume) }
    }

    fun onMutedChange(channel: MixerChannel, muted: Boolean) {
        updateSettings { it.withChannel(channel) { channelSettings -> channelSettings.copy(muted = muted) } }
        viewModelScope.launch { settingsStore.setMuted(channel, muted) }
    }

    fun onLocalEchoChange(enabled: Boolean) {
        updateSettings { it.copy(localEcho = enabled) }
        viewModelScope.launch { settingsStore.setLocalEcho(enabled) }
    }

    fun onLatencyTrimChange(trimMs: Int) {
        updateSettings { it.copy(latencyTrimMs = trimMs) }
    }

    fun onLatencyTrimChangeFinished() {
        val trimMs = settings.latencyTrimMs
        viewModelScope.launch { settingsStore.setLatencyTrimMs(trimMs) }
    }

    fun onViewModeChange(mode: ScoreViewMode) {
        updateSettings { it.copy(scoreViewMode = mode) }
        viewModelScope.launch { settingsStore.setScoreViewMode(mode) }
    }

    fun onDevicesClick() {
        controller?.stop()
        openDeviceDialog()
    }

    fun onDevicesDismissed() = updateReady { it.copy(deviceDialog = null) }

    fun onDevicesConfirmed(input: MidiPortRef, output: MidiPortRef?) {
        updateReady { it.copy(deviceDialog = null) }
        viewModelScope.launch {
            if (!deviceConnector.connect(input, output)) messageChannel.send(SessionMessage.ConnectionFailed)
        }
    }

    override fun onCleared() {
        midiConnectionManager.setListener(null)
        controller?.stop()
        audioEngine.stop()
    }

    private suspend fun load() {
        val loaded = pieceDao.getById(pieceId)
        if (loaded == null) {
            _uiState.value = SessionUiState.Failed(null)
            return
        }
        val score = try {
            withContext(Dispatchers.IO) { ScoreLoader.load(File(loaded.filePath), loaded.format, loaded.title) }
        } catch (e: ImportException) {
            _uiState.value = SessionUiState.Failed(e.message)
            return
        } catch (e: IOException) {
            _uiState.value = SessionUiState.Failed(null)
            return
        }
        piece = loaded
        settings = settingsStore.settings.first()
        applyMixer()

        val noteColors = NoteColorState(score.notes.size)
        val clock = TransportClock(score.tempoMap)
        val scheduler = PlaybackScheduler(score, clock, SessionSink(audioEngine, midiConnectionManager) { settings.piano })
        controller = SessionController(
            score = score,
            clock = clock,
            scheduler = scheduler,
            latencyNanos = { audioEngine.outputLatencyNanos + settings.latencyTrimMs * NANOS_PER_MILLI },
            now = System::nanoTime,
            output = outputFor(noteColors, PlaybackRunner(scheduler)),
        ).also { it.tempoScale = loaded.userBpm / loaded.baseBpm }
        _uiState.value = SessionUiState.Ready(score, noteColors, settings, loaded.userBpm)
        // Reading the score needs no keyboard, so the dialog may be dismissed; starting a take re-opens it.
        if (midiConnectionManager.connection.value == null) openDeviceDialog()
    }

    private fun startTake() {
        val ready = _uiState.value as? SessionUiState.Ready ?: return
        if (midiConnectionManager.connection.value == null) {
            openDeviceDialog()
            return
        }
        updateReady { it.copy(lastPress = null, lastPass = null, result = null) }
        controller?.start(ready.mode)
    }

    private fun openDeviceDialog() {
        viewModelScope.launch {
            val dialog = deviceConnector.dialogState()
            updateReady { it.copy(deviceDialog = dialog) }
        }
    }

    private fun outputFor(noteColors: NoteColorState, runner: PlaybackRunner) = object : SessionOutput {
        override fun onRunningChanged(running: Boolean) {
            updateReady { it.copy(isRunning = running) }
            if (!running) {
                tickJob?.cancel()
                runner.stop()
            } else if ((_uiState.value as? SessionUiState.Ready)?.mode == SessionMode.PLAY) {
                runner.start()
                tickJob = viewModelScope.launch {
                    while (true) {
                        controller?.tick(System.nanoTime())
                        delay(TICK_INTERVAL_MS)
                    }
                }
            }
        }

        override fun onPositionChanged(startMeasure: Int, loopMeasures: IntRange?) =
            updateReady { it.copy(startMeasure = startMeasure, loopMeasures = loopMeasures) }

        override fun onCursor(tick: Int) {
            restingCursorTick = tick.toDouble()
        }

        override fun colorNotes(noteIds: IntArray, color: NoteColor) = noteColors.setAll(noteIds, color)

        override fun clearColors() = noteColors.clear()

        override fun onPlayProgress(counters: PlayCounters, press: Judgement?) =
            updateReady { it.copy(counters = counters, lastPress = press ?: it.lastPress) }

        override fun onPassCompleted(report: PerformanceReport) = updateReady { it.copy(lastPass = report) }

        override fun onFinished(result: TakeResult) = updateReady { it.copy(result = result) }
    }

    private fun updateReady(transform: (SessionUiState.Ready) -> SessionUiState.Ready) =
        _uiState.update { (it as? SessionUiState.Ready)?.let(transform) ?: it }

    private fun updateSettings(transform: (Settings) -> Settings) {
        settings = transform(settings)
        applyMixer()
        updateReady { it.copy(settings = settings) }
    }

    private fun applyMixer() {
        audioEngine.metronomeGain = settings.metronome.gain()
        audioEngine.pianoGain = settings.piano.gain()
    }

    private fun saveBpm() {
        viewModelScope.launch { pieceDao.update(piece) }
    }

    private fun ChannelSettings.gain() = if (muted) 0f else volume

    private fun Settings.channel(channel: MixerChannel) = when (channel) {
        MixerChannel.METRONOME -> metronome
        MixerChannel.PIANO -> piano
        MixerChannel.BACKING -> backing
    }

    private fun Settings.withChannel(channel: MixerChannel, transform: (ChannelSettings) -> ChannelSettings) =
        when (channel) {
            MixerChannel.METRONOME -> copy(metronome = transform(metronome))
            MixerChannel.PIANO -> copy(piano = transform(piano))
            MixerChannel.BACKING -> copy(backing = transform(backing))
        }
}
