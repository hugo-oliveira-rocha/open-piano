package com.openpiano.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val NANOS_PER_SECOND = 1_000_000_000L

// Event kinds, packed into the low byte of a command long.
private const val NOTE_ON = 0
private const val NOTE_OFF = 1
private const val SUSTAIN = 2
private const val CLICK = 3
private const val ALL_NOTES_OFF = 4

private fun pack(kind: Int, first: Int, second: Int): Long =
    kind.toLong() or (first.coerceIn(0, 127).toLong() shl 8) or (second.coerceIn(0, 127).toLong() shl 16)

private fun kindOf(command: Long): Int = (command and 0xFF).toInt()

private fun firstOf(command: Long): Int = ((command shr 8) and 0xFF).toInt()

private fun secondOf(command: Long): Int = ((command shr 16) and 0xFF).toInt()

private const val LIMITER_KNEE = 0.6f

/** Above [LIMITER_KNEE] the signal is compressed smoothly towards +-1 instead of clipping. */
private fun softLimit(x: Float): Float {
    val magnitude = abs(x)
    if (magnitude <= LIMITER_KNEE) return x
    val excess = (magnitude - LIMITER_KNEE) / (1f - LIMITER_KNEE)
    val limited = LIMITER_KNEE + (1f - LIMITER_KNEE) * excess / (1f + excess)
    return if (x < 0f) -limited else limited
}

/**
 * Low-latency mono output: a render thread synthesises piano and metronome audio into an
 * [AudioTrack] one native burst at a time.
 *
 * Events are posted from any thread with a [System.nanoTime] timestamp for when they should be
 * rendered (0 = as soon as possible) and are applied with sample accuracy: the render loop
 * splits each burst at every due event and applies the event at its exact frame.
 *
 * Timing: the render thread keeps `nextBurstNanos`, the nanoTime at which the next burst starts
 * rendering. It advances by the exact burst duration each loop (the sub-nanosecond remainder is
 * carried, so there is no drift from truncation), and is pulled towards the real time at which
 * the burst is reached by 1/[TRACKING_DIVISOR] of the difference. The grid therefore follows the
 * mean write time with no dead band or constant bias, while per-burst wake-up jitter moves events
 * by only tens of microseconds. A difference above [RESYNC_THRESHOLD_NANOS] (a stall or underrun)
 * snaps the grid to the real time.
 *
 * Posting: [SpscLongQueue] allows one producer, but notes come from the MIDI thread, the
 * playback scheduler thread and the UI, so producers take [producerLock]. The audio thread
 * never takes it. Each event uses two queue slots (time, command) which are offered together;
 * if the queue is full the event is dropped.
 */
class AudioEngine(context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val queue = SpscLongQueue(QUEUE_SLOTS)
    private val producerLock = Any()
    private var renderLoop: RenderLoop? = null

    /** 0..1; the mixer sets 0 when the piano is muted. */
    @Volatile
    var pianoGain = 1f

    @Volatile
    var metronomeGain = 1f

    /** Best current estimate of the delay between rendering a frame and hearing it. */
    @Volatile
    var outputLatencyNanos = 0L
        private set

    @Synchronized
    fun start() {
        if (renderLoop != null) return
        val sampleRate = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
            ?: DEFAULT_SAMPLE_RATE
        val burst = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()
            ?: DEFAULT_BURST_FRAMES
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(
                AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_FLOAT,
                ),
            )
            .build()
        track.setBufferSizeInFrames(burst * BURSTS_PER_BUFFER)
        outputLatencyNanos = track.bufferSizeInFrames * NANOS_PER_SECOND / sampleRate
        renderLoop = RenderLoop(track, sampleRate, burst).also { it.start() }
    }

    @Synchronized
    fun stop() {
        renderLoop?.stop()
        renderLoop = null
    }

    fun noteOn(pitch: Int, velocity: Int, atNanos: Long = 0) = post(atNanos, NOTE_ON, pitch, velocity)

    fun noteOff(pitch: Int, atNanos: Long = 0) = post(atNanos, NOTE_OFF, pitch, 0)

    fun sustain(down: Boolean, atNanos: Long = 0) = post(atNanos, SUSTAIN, if (down) 1 else 0, 0)

    fun click(accent: Boolean, atNanos: Long = 0) = post(atNanos, CLICK, if (accent) 1 else 0, 0)

    /** Silences everything now and discards scheduled note events that have not been applied yet. */
    fun allNotesOff() = post(0, ALL_NOTES_OFF, 0, 0)

    private fun post(atNanos: Long, kind: Int, first: Int, second: Int) {
        val command = pack(kind, first, second)
        synchronized(producerLock) { queue.offer(atNanos, command) }
    }

    /** Everything the audio thread touches is allocated in the constructor; [run] allocates nothing. */
    private inner class RenderLoop(
        private val track: AudioTrack,
        private val sampleRate: Int,
        private val burst: Int,
    ) : Runnable {
        @Volatile
        private var running = true
        private val thread = Thread(this, "OpenPiano-Audio")

        private val synth = PianoSynth(sampleRate)
        private val metronome = MetronomeVoice(sampleRate)
        private val pianoBuffer = FloatArray(burst)
        private val metronomeBuffer = FloatArray(burst)
        private val output = FloatArray(burst)

        // Events drained from the queue, waiting for their frame. Kept in arrival order.
        private val pendingTimes = LongArray(PENDING_CAPACITY)
        private val pendingCommands = LongArray(PENDING_CAPACITY)
        private var pendingCount = 0

        private val chunkNanos = burst * NANOS_PER_SECOND / sampleRate
        private val gainStep = 1f / (GAIN_RAMP_SECONDS * sampleRate)
        private var pianoLevel = pianoGain
        private var metronomeLevel = metronomeGain

        private val burstNanos = burst * NANOS_PER_SECOND / sampleRate
        private val burstRemainder = burst * NANOS_PER_SECOND % sampleRate
        private var nextBurstNanos = 0L
        private var remainderCarry = 0L
        private var framesWritten = 0L
        private var lastTimestampFrames = 0L
        private val timestamp = AudioTimestamp()

        fun start() = thread.start()

        fun stop() {
            running = false
            thread.join()
            track.release()
        }

        override fun run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            track.play()
            nextBurstNanos = System.nanoTime()
            while (running) {
                renderBurst(burstStartNanos())
                // A negative result is an error (e.g. dead object); stop instead of spinning.
                if (track.write(output, 0, burst, AudioTrack.WRITE_BLOCKING) < 0) break
                framesWritten += burst
                if (framesWritten - lastTimestampFrames >= sampleRate / 2) {
                    lastTimestampFrames = framesWritten
                    updateLatency()
                }
            }
        }

        private fun burstStartNanos(): Long {
            val drift = System.nanoTime() - nextBurstNanos
            nextBurstNanos += if (abs(drift) > RESYNC_THRESHOLD_NANOS) drift else drift / TRACKING_DIVISOR
            val start = nextBurstNanos
            nextBurstNanos += burstNanos
            remainderCarry += burstRemainder
            if (remainderCarry >= sampleRate) {
                nextBurstNanos++
                remainderCarry -= sampleRate
            }
            return start
        }

        private fun updateLatency() {
            if (!track.getTimestamp(timestamp)) return
            val queuedNanos = (framesWritten - timestamp.framePosition) * NANOS_PER_SECOND / sampleRate
            val sinceTimestampNanos = System.nanoTime() - timestamp.nanoTime
            outputLatencyNanos = max(0L, queuedNanos - sinceTimestampNanos)
        }

        private fun renderBurst(startNanos: Long) {
            drainQueue()
            var from = 0
            while (from < burst) {
                val next = nextDueEvent(startNanos)
                val to = if (next < 0) burst else max(from, frameOffset(pendingTimes[next], startNanos))
                mix(from, to)
                from = to
                if (next >= 0) applyPending(next)
            }
        }

        private fun drainQueue() {
            while (pendingCount < PENDING_CAPACITY) {
                val time = queue.poll()
                if (time == SpscLongQueue.EMPTY) return
                val command = queue.poll()
                if (kindOf(command) == ALL_NOTES_OFF) {
                    discardPendingNotes()
                    synth.allNotesOff()
                } else {
                    pendingTimes[pendingCount] = time
                    pendingCommands[pendingCount] = command
                    pendingCount++
                }
            }
        }

        private fun discardPendingNotes() {
            var kept = 0
            for (i in 0 until pendingCount) {
                val kind = kindOf(pendingCommands[i])
                if (kind == NOTE_ON || kind == NOTE_OFF) continue
                pendingTimes[kept] = pendingTimes[i]
                pendingCommands[kept] = pendingCommands[i]
                kept++
            }
            pendingCount = kept
        }

        /** Frame within the burst at which an event due at [time] applies; [burst] if it is not due yet. */
        private fun frameOffset(time: Long, startNanos: Long): Int {
            val delta = time - startNanos
            return when {
                delta <= 0 -> 0
                delta >= chunkNanos -> burst
                else -> (delta * sampleRate / NANOS_PER_SECOND).toInt()
            }
        }

        /** Index of the pending event that applies first within this burst, or -1. Ties keep arrival order. */
        private fun nextDueEvent(startNanos: Long): Int {
            var best = -1
            var bestFrame = burst
            for (i in 0 until pendingCount) {
                val frame = frameOffset(pendingTimes[i], startNanos)
                if (frame < bestFrame) {
                    best = i
                    bestFrame = frame
                }
            }
            return best
        }

        private fun applyPending(index: Int) {
            val command = pendingCommands[index]
            val remaining = pendingCount - index - 1
            System.arraycopy(pendingTimes, index + 1, pendingTimes, index, remaining)
            System.arraycopy(pendingCommands, index + 1, pendingCommands, index, remaining)
            pendingCount--
            when (kindOf(command)) {
                NOTE_ON -> synth.noteOn(firstOf(command), secondOf(command))
                NOTE_OFF -> synth.noteOff(firstOf(command))
                SUSTAIN -> synth.sustain(firstOf(command) != 0)
                CLICK -> metronome.trigger(firstOf(command) != 0)
            }
        }

        /** Renders frames [from, to) of the burst into [output]. */
        private fun mix(from: Int, to: Int) {
            if (to == from) return
            pianoBuffer.fill(0f, from, to)
            metronomeBuffer.fill(0f, from, to)
            synth.render(pianoBuffer, from, to - from)
            metronome.render(metronomeBuffer, from, to - from)
            val pianoTarget = pianoGain
            val metronomeTarget = metronomeGain
            for (i in from until to) {
                pianoLevel = approach(pianoLevel, pianoTarget)
                metronomeLevel = approach(metronomeLevel, metronomeTarget)
                output[i] = softLimit(pianoBuffer[i] * pianoLevel + metronomeBuffer[i] * metronomeLevel)
            }
        }

        /** Moves [level] towards [target] by at most one ramp step so gain changes do not zipper. */
        private fun approach(level: Float, target: Float): Float =
            if (level < target) min(level + gainStep, target) else max(level - gainStep, target)
    }

    private companion object {
        const val DEFAULT_SAMPLE_RATE = 48_000
        const val DEFAULT_BURST_FRAMES = 256
        const val BURSTS_PER_BUFFER = 2

        /** Two slots per event. */
        const val QUEUE_SLOTS = 1024
        const val PENDING_CAPACITY = 256
        const val GAIN_RAMP_SECONDS = 0.005f
        const val RESYNC_THRESHOLD_NANOS = 50_000_000L
        const val TRACKING_DIVISOR = 64
    }
}
