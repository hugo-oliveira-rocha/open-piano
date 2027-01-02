package com.openpiano.ui.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openpiano.audio.AudioEngine
import com.openpiano.audio.BackingTrackPlayer
import com.openpiano.data.ChannelSettings
import com.openpiano.data.MixerChannel
import com.openpiano.data.PieceDao
import com.openpiano.data.PieceEntity
import com.openpiano.data.SectionDao
import com.openpiano.data.Settings
import com.openpiano.data.SettingsStore
import com.openpiano.data.StepProgressDao
import com.openpiano.data.StepProgressEntity
import com.openpiano.data.toRecords
import com.openpiano.domain.eval.Judgement
import com.openpiano.domain.eval.PerformanceReport
import com.openpiano.domain.learn.LearnPath
import com.openpiano.domain.learn.LearnProgress
import com.openpiano.domain.learn.PassDecision
import com.openpiano.domain.learn.PathPosition
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LearnStep
import com.openpiano.domain.model.LoopRange
import com.openpiano.domain.model.Score
import com.openpiano.domain.model.Section
import com.openpiano.importer.ImportException
import com.openpiano.importer.ScoreLoader
import com.openpiano.midi.MidiConnectionManager
import com.openpiano.midi.MidiInputListener
import com.openpiano.midi.MidiPortRef
import com.openpiano.notation.render.NoteColor
import com.openpiano.notation.render.NoteColorState
import com.openpiano.notation.view.ScoreViewMode
import com.openpiano.session.AfterPass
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

/** The Learn step being played; null for a free session. */
data class LearnState(
    val section: Section,
    val step: LearnStep,
    /** Whether a later step of the path is unlocked, so that skipping ahead is possible. */
    val canSkip: Boolean,
    val passed: PassedStep? = null,
)

/** The step was passed and its take ended; [next] is null when every step of the path is mastered. */
data class PassedStep(val next: PathPosition?)

/** The step of a section that a Learn session opens on. */
class LearnTarget(val sectionId: Long, val step: LearnStep)

sealed interface SessionUiState {
    data object Loading : SessionUiState

    /** [message] is null when there is nothing more specific to say than that the piece could not be opened. */
    data class Failed(val message: String?) : SessionUiState

    data class Ready(
        val score: Score,
        val noteColors: NoteColorState,
        val pianoKeys: PianoKeyState,
        val settings: Settings,
        /** What the tempo control edits: the tempo of the piece, or the target tempo of the section in Learn mode. */
        val userBpm: Double,
        val mode: SessionMode = SessionMode.PRACTICE,
        val isRunning: Boolean = false,
        val startMeasure: Int = 0,
        val loop: LoopRange? = null,
        val hands: HandSelection = HandSelection.BOTH,
        val accompany: Boolean = false,
        val playAlong: Boolean = false,
        /** A Play take is only listened to: not graded, and it needs no keyboard. */
        val listen: Boolean = false,
        val counters: PlayCounters = PlayCounters(),
        val lastPress: Judgement? = null,
        /** Result of the previous pass of a looping Play take. */
        val lastPass: PerformanceReport? = null,
        val result: TakeResult? = null,
        val deviceDialog: DeviceDialogState? = null,
        val learn: LearnState? = null,
        val hasBackingTrack: Boolean = false,
        val backingOffsetMs: Long = 0,
    ) : SessionUiState
}

sealed interface SessionMessage {
    data object ConnectionLost : SessionMessage
    data object ConnectionFailed : SessionMessage
    data object BackingTrackFailed : SessionMessage

    /** Auto-advance moved on to [next] after a passed step. */
    data class StepAdvanced(val next: PathPosition) : SessionMessage
}

/** A key press or release from the keyboard, with the time the keyboard reported it. */
private class KeyEvent(val pitch: Int, val isDown: Boolean, val timestampNanos: Long)

private const val TICK_INTERVAL_MS = 16L
private const val BPM_SAVE_DELAY_MS = 500L
private const val NANOS_PER_MILLI = 1_000_000L
private const val PERCENT = 100.0

/** A touch has no strength, so every key of the on-screen piano sounds alike. */
private const val SCREEN_KEY_VELOCITY = 80

class SessionViewModel(
    private val pieceId: Long,
    private val learnTarget: LearnTarget?,
    private val pieceDao: PieceDao,
    private val sectionDao: SectionDao,
    private val stepProgressDao: StepProgressDao,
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

    private val backingTrack = BackingTrackPlayer(viewModelScope)
    private val pianoKeys = PianoKeyState()

    private var controller: SessionController? = null
    private lateinit var piece: PieceEntity
    private var tickJob: Job? = null
    private var bpmSaveJob: Job? = null

    /** Null in a free session. */
    private var learnProgress: LearnProgress? = null

    /** The step that follows a passed one once the take has ended with it. */
    private var pendingAdvance: PathPosition? = null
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
                if (event.isDown) press(event.pitch, event.timestampNanos) else release(event.pitch)
            }
        }
        viewModelScope.launch {
            midiConnectionManager.connection.collect { connection ->
                if (connection == null) {
                    // The note-offs of keys held at this moment will never arrive.
                    controller?.releaseAllKeys()
                    pianoKeys.releaseAll()
                }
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

    /** Sounds at once and is judged on the same call, with no hop through the key event channel. */
    fun onScreenKeyDown(pitch: Int, timestampNanos: Long) {
        audioEngine.noteOn(pitch, SCREEN_KEY_VELOCITY)
        press(pitch, timestampNanos)
    }

    fun onScreenKeyUp(pitch: Int) {
        audioEngine.noteOff(pitch)
        release(pitch, latch = true)
    }

    fun onStart() = audioEngine.start()

    fun onStop() {
        controller?.stop()
        audioEngine.stop()
        flushBpmSave()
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

    /** A Learn pass must cover the whole section, so it always starts at its first measure. */
    fun onMeasureTap(measureIndex: Int) {
        if (learnProgress == null) controller?.tapMeasure(measureIndex)
    }

    fun onLoopToggle() {
        controller?.toggleLoop()
    }

    fun onLoopChange(loop: LoopRange) {
        if (learnProgress == null) controller?.setLoop(loop)
    }

    fun onNextStep() {
        val learn = (_uiState.value as? SessionUiState.Ready)?.learn ?: return
        learnProgress?.nextUnlocked(learn.section, learn.step)?.let(::enterStep)
    }

    fun onPassedNextStep() {
        (_uiState.value as? SessionUiState.Ready)?.learn?.passed?.next?.let(::enterStep)
    }

    fun onAutoAdvanceChange(enabled: Boolean) {
        updateSettings { it.copy(autoAdvance = enabled) }
        viewModelScope.launch { settingsStore.setAutoAdvance(enabled) }
    }

    fun onHandsChange(hands: HandSelection) {
        val ready = _uiState.value as? SessionUiState.Ready ?: return
        // Setting the hands stops a running take, so choosing the current ones again must do nothing.
        if (hands == ready.hands) return
        controller?.setHands(hands)
        updateReady { it.copy(hands = hands) }
    }

    fun onAccompanyChange(accompany: Boolean) {
        controller?.setAccompany(accompany)
        updateReady { it.copy(accompany = accompany) }
    }

    fun onPlayAlongChange(playAlong: Boolean) {
        controller?.setPlayAlong(playAlong)
        updateReady { it.copy(playAlong = playAlong) }
    }

    fun onListenChange(listen: Boolean) {
        controller?.setListen(listen)
        updateReady { it.copy(listen = listen) }
    }

    fun onBpmChange(bpm: Double) {
        val controller = controller ?: return
        val learn = (_uiState.value as? SessionUiState.Ready)?.learn
        val clamped = bpm.coerceIn(MIN_BPM.toDouble(), MAX_BPM.toDouble())
        if (learn == null) {
            piece = piece.copy(userBpm = clamped)
            controller.tempoScale = clamped / piece.baseBpm
        } else {
            learnProgress = learnProgress?.withTargetBpm(learn.section.id, clamped)
            controller.tempoScale = learnTempoScale(clamped, learn.step)
        }
        updateReady { it.copy(userBpm = clamped) }
        bpmSaveJob?.cancel()
        bpmSaveJob = viewModelScope.launch {
            delay(BPM_SAVE_DELAY_MS)
            saveBpm()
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

    /** Moves the recording against the score; it takes effect with the next take. */
    fun onBackingOffsetChange(deltaMs: Int) {
        piece = piece.copy(backingOffsetMs = piece.backingOffsetMs + deltaMs)
        backingTrack.offsetMs = piece.backingOffsetMs
        updateReady { it.copy(backingOffsetMs = piece.backingOffsetMs) }
        val updated = piece
        viewModelScope.launch { pieceDao.update(updated) }
    }

    fun onLocalEchoChange(enabled: Boolean) {
        updateSettings { it.copy(localEcho = enabled) }
        viewModelScope.launch { settingsStore.setLocalEcho(enabled) }
    }

    fun onPlayOnPhoneChange(enabled: Boolean) {
        // Stopped before the change, so that no note is left sounding on the output it was started on.
        controller?.stop()
        updateSettings { it.copy(playOnPhone = enabled) }
        viewModelScope.launch { settingsStore.setPlayOnPhone(enabled) }
    }

    /** Showing or hiding the piano leaves a running take alone. */
    fun onScreenPianoChange(enabled: Boolean) {
        updateSettings { it.copy(screenPiano = enabled) }
        if (enabled) onDevicesDismissed()
        viewModelScope.launch { settingsStore.setScreenPiano(enabled) }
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
        backingTrack.release()
        audioEngine.stop()
    }

    private suspend fun load() {
        val loaded = pieceDao.getById(pieceId)
        if (loaded == null) {
            _uiState.value = SessionUiState.Failed(null)
            return
        }
        val score = try {
            // The name the user gave the song wins over the title written in the file.
            withContext(Dispatchers.IO) { ScoreLoader.load(File(loaded.filePath), loaded.format, loaded.title) }
                .copy(title = loaded.title)
        } catch (e: ImportException) {
            _uiState.value = SessionUiState.Failed(e.message)
            return
        } catch (e: IOException) {
            _uiState.value = SessionUiState.Failed(null)
            return
        }
        var start: PathPosition? = null
        if (learnTarget != null) {
            val progress = LearnProgress(
                score,
                sectionDao.getSections(pieceId).map { it.toDomain() },
                stepProgressDao.observeProgress(pieceId).first().toRecords(),
            )
            start = progress.positionOf(learnTarget.sectionId, learnTarget.step)
            if (start == null) {
                _uiState.value = SessionUiState.Failed(null)
                return
            }
            learnProgress = progress
        }
        piece = loaded
        settings = settingsStore.settings.first()
        applyMixer()

        val noteColors = NoteColorState(score.notes.size)
        val clock = TransportClock(score.tempoMap)
        val sink = SessionSink(
            audioEngine,
            midiConnectionManager,
            pianoChannel = { settings.piano },
            playOnPhone = { settings.playOnPhone },
        )
        val scheduler = PlaybackScheduler(score, clock, sink)
        controller = SessionController(
            score = score,
            clock = clock,
            scheduler = scheduler,
            latencyNanos = { audioEngine.outputLatencyNanos + settings.latencyTrimMs * NANOS_PER_MILLI },
            now = System::nanoTime,
            output = outputFor(score, noteColors, PlaybackRunner(scheduler)),
            backingTrack = backingTrack,
        ).also { it.tempoScale = loaded.userBpm / loaded.baseBpm }
        _uiState.value = SessionUiState.Ready(
            score,
            noteColors,
            pianoKeys,
            settings,
            loaded.userBpm,
            mode = if (start != null) SessionMode.PLAY else SessionMode.PRACTICE,
            hasBackingTrack = loaded.backingTrackPath != null,
            backingOffsetMs = loaded.backingOffsetMs,
        )
        // After the state exists: a file that cannot be loaded clears hasBackingTrack, possibly at once.
        loaded.backingTrackPath?.let { path ->
            backingTrack.offsetMs = loaded.backingOffsetMs
            backingTrack.load(path, score.tempoMap) {
                updateReady { it.copy(hasBackingTrack = false) }
                messageChannel.trySend(SessionMessage.BackingTrackFailed)
            }
        }
        start?.let(::enterStep)
        // Reading the score needs no keyboard, so the dialog may be dismissed; starting a graded take re-opens it.
        if (needsKeyboard()) openDeviceDialog()
    }

    /** No keyboard is connected and the on-screen piano is not there in its place. */
    private fun needsKeyboard() = !settings.screenPiano && midiConnectionManager.connection.value == null

    private fun press(pitch: Int, timestampNanos: Long) =
        pianoKeys.press(pitch, controller?.onNoteOn(pitch, timestampNanos) ?: NoteColor.DEFAULT)

    private fun release(pitch: Int, latch: Boolean = false) {
        pianoKeys.release(pitch)
        controller?.onNoteOff(pitch, latch)
    }

    private fun startTake() {
        val ready = _uiState.value as? SessionUiState.Ready ?: return
        val listening = ready.mode == SessionMode.PLAY && ready.listen
        if (!listening && needsKeyboard()) {
            openDeviceDialog()
            return
        }
        updateReady { it.copy(lastPress = null, lastPass = null, result = null) }
        controller?.start(ready.mode)
    }

    /** Stops and points the controller at the step: the measures of its section as the loop, its hands and its tempo. */
    private fun enterStep(position: PathPosition) {
        val controller = controller ?: return
        val progress = learnProgress ?: return
        val (section, step) = position
        flushBpmSave()
        controller.setHands(step.hands)
        controller.setLoop(LoopRange.Measures(section.startMeasure..section.endMeasure))
        controller.backToStart()
        controller.tempoScale = learnTempoScale(section.targetBpm, step)
        updateReady {
            it.copy(
                hands = step.hands,
                userBpm = section.targetBpm,
                lastPress = null,
                lastPass = null,
                result = null,
                learn = LearnState(section, step, canSkip = progress.nextUnlocked(section, step) != null),
            )
        }
    }

    /** Records the pass of the current step; the answer says whether the loop plays on. */
    private fun onLearnPass(learn: LearnState, accuracy: Float): AfterPass {
        val progress = checkNotNull(learnProgress)
        val record = LearnPath.recordResult(progress.recordOf(learn.section, learn.step), accuracy)
        val updated = progress.withRecord(learn.section, learn.step, record)
        learnProgress = updated
        val entity = StepProgressEntity(
            sectionId = learn.section.id,
            hands = learn.step.hands,
            speedPercent = learn.step.speedPercent,
            bestAccuracy = record.bestAccuracy,
            passed = record.passed,
            updatedAt = System.currentTimeMillis(),
        )
        viewModelScope.launch { stepProgressDao.upsert(entity) }
        val decision = LearnPath.afterPass(accuracy, settings.autoAdvance, updated.next(learn.section))
        val passed = (decision as? PassDecision.Finish)?.let { PassedStep(it.next) }
        updateReady {
            it.copy(learn = learn.copy(canSkip = updated.nextUnlocked(learn.section, learn.step) != null, passed = passed))
        }
        if (decision is PassDecision.Advance) pendingAdvance = decision.next
        return if (decision == PassDecision.Repeat) AfterPass.REPEAT else AfterPass.FINISH
    }

    private fun learnTempoScale(targetBpm: Double, step: LearnStep) =
        targetBpm * step.speedPercent / PERCENT / piece.baseBpm

    private fun openDeviceDialog() {
        viewModelScope.launch {
            val dialog = deviceConnector.dialogState()
            updateReady { it.copy(deviceDialog = dialog) }
        }
    }

    private fun outputFor(score: Score, noteColors: NoteColorState, runner: PlaybackRunner) = object : SessionOutput {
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

        override fun onPositionChanged(startMeasure: Int, loop: LoopRange?) =
            updateReady { it.copy(startMeasure = startMeasure, loop = loop) }

        override fun onCursor(tick: Int) {
            restingCursorTick = tick.toDouble()
        }

        override fun colorNotes(noteIds: IntArray, color: NoteColor) = noteColors.setAll(noteIds, color)

        override fun clearColors() = noteColors.clear()

        override fun markWrongPress(pitch: Int, tick: Double) =
            noteColors.addWrongPress(pitch, tick, score.measureAt(tick.toInt()).key)

        override fun releaseWrongPress(pitch: Int) = noteColors.removeWrongPress(pitch)

        override fun onExpectedKeys(pitches: Set<Int>) {
            pianoKeys.expected = pitches
        }

        override fun onPlayProgress(counters: PlayCounters, press: Judgement?) =
            updateReady { it.copy(counters = counters, lastPress = press ?: it.lastPress) }

        override fun onPassCompleted(report: PerformanceReport): AfterPass {
            updateReady { it.copy(lastPass = report) }
            val learn = (_uiState.value as? SessionUiState.Ready)?.learn ?: return AfterPass.REPEAT
            return onLearnPass(learn, report.accuracy)
        }

        override fun onFinished(result: TakeResult) {
            val next = pendingAdvance
            if (next == null) {
                updateReady { it.copy(result = result) }
                return
            }
            // The take has ended, so the controller may be reconfigured and started again from here.
            pendingAdvance = null
            enterStep(next)
            messageChannel.trySend(SessionMessage.StepAdvanced(next))
            startTake()
        }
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
        backingTrack.setVolume(settings.backing.gain())
    }

    private fun flushBpmSave() {
        if (bpmSaveJob?.isActive == true) {
            bpmSaveJob?.cancel()
            saveBpm()
        }
    }

    /** Saves what the tempo control shows: to the section in Learn mode, else to the piece. */
    private fun saveBpm() {
        val ready = _uiState.value as? SessionUiState.Ready ?: return
        val sectionId = ready.learn?.section?.id
        val piece = piece
        viewModelScope.launch {
            if (sectionId == null) pieceDao.update(piece) else sectionDao.updateTargetBpm(sectionId, ready.userBpm)
        }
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
