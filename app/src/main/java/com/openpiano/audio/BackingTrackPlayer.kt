package com.openpiano.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import com.openpiano.domain.model.TempoMap
import com.openpiano.session.BackingSync
import com.openpiano.session.BackingTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.time.Duration.Companion.nanoseconds

/**
 * Plays the audio file attached to a piece alongside a Play take, through a [MediaPlayer] so that any format Android
 * decodes works. The take starts it at the position of its first tick (see [BackingSync]) at the wall-clock time the
 * score reaches that tick. The output latency of a [MediaPlayer] is unknown; it roughly cancels that of the metronome,
 * and the difference that remains, together with the few tens of milliseconds by which [MediaPlayer.start] can be off,
 * is what [offsetMs] lets the user compensate.
 *
 * Use from the main thread only: the [MediaPlayer] reports to the thread that created it.
 */
class BackingTrackPlayer(private val scope: CoroutineScope) : BackingTrack {
    private var player: MediaPlayer? = null
    private var isPrepared = false
    private var tempoMap: TempoMap? = null
    private var gain = 1f
    private var startJob: Job? = null

    /** How far into the recording the first tick of the score lies; negative when the recording starts later. */
    var offsetMs = 0L

    /** Prepares [path] in the background; [onFailed] is called when it is missing or cannot be decoded. */
    fun load(path: String, tempoMap: TempoMap, onFailed: () -> Unit) {
        release()
        this.tempoMap = tempoMap
        val created = MediaPlayer()
        player = created
        created.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        created.setVolume(gain, gain)
        created.setOnPreparedListener { isPrepared = true }
        created.setOnErrorListener { _, _, _ ->
            release()
            onFailed()
            true
        }
        try {
            created.setDataSource(path)
            created.prepareAsync()
        } catch (e: IOException) {
            release()
            onFailed()
        }
    }

    fun setVolume(gain: Float) {
        this.gain = gain
        player?.setVolume(gain, gain)
    }

    override fun startAt(tick: Int, wallNanos: Long, tempoScale: Double) {
        stop()
        val current = player?.takeIf { isPrepared } ?: return
        val map = tempoMap ?: return
        if (!BackingSync.isPlayable(tempoScale)) return
        val start = BackingSync.startFor(map, offsetMs, tick, tempoScale)
        current.seekTo(start.positionMs, MediaPlayer.SEEK_CLOSEST)
        val startNanos = wallNanos + start.delayNanos
        startJob = scope.launch {
            delay((startNanos - System.nanoTime()).coerceAtLeast(0).nanoseconds)
            // Set only now: changing the speed of a paused player must not be able to start it early.
            current.playbackParams = PlaybackParams().setSpeed(tempoScale.toFloat())
            current.start()
        }
    }

    override fun stop() {
        startJob?.cancel()
        player?.takeIf { isPrepared && it.isPlaying }?.pause()
    }

    fun release() {
        startJob?.cancel()
        player?.release()
        player = null
        isPrepared = false
    }
}
