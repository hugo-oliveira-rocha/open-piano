package com.openpiano.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.openpiano.notation.view.ScoreViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

private const val DEFAULT_VOLUME = 0.8f

enum class MixerChannel { METRONOME, PIANO, BACKING }

data class ChannelSettings(val volume: Float = DEFAULT_VOLUME, val muted: Boolean = false)

data class Settings(
    val metronome: ChannelSettings = ChannelSettings(),
    val piano: ChannelSettings = ChannelSettings(),
    val backing: ChannelSettings = ChannelSettings(),
    val latencyTrimMs: Int = 0,
    /** Plays the keys the user presses through the phone's own synth. */
    val localEcho: Boolean = false,
    /** Sounds the notes the app plays on the phone, even when the keyboard has an output port. */
    val playOnPhone: Boolean = false,
    /** Shows the on-screen piano in a session, which then needs no keyboard. */
    val screenPiano: Boolean = false,
    val scoreViewMode: ScoreViewMode = ScoreViewMode.VERTICAL,
    val lastInputPortKey: String? = null,
    val lastOutputPortKey: String? = null,
    /** In Learn mode, a passed step is followed by the next one without stopping. */
    val autoAdvance: Boolean = true,
)

class SettingsStore(context: Context) {
    private val dataStore = context.applicationContext.dataStore

    val settings: Flow<Settings> = dataStore.data.map { prefs ->
        Settings(
            metronome = prefs.channel(MixerChannel.METRONOME),
            piano = prefs.channel(MixerChannel.PIANO),
            backing = prefs.channel(MixerChannel.BACKING),
            latencyTrimMs = prefs[LATENCY_TRIM_MS] ?: 0,
            localEcho = prefs[LOCAL_ECHO] ?: false,
            playOnPhone = prefs[PLAY_ON_PHONE] ?: false,
            screenPiano = prefs[SCREEN_PIANO] ?: false,
            scoreViewMode = prefs[SCORE_VIEW_MODE]?.let { name -> ScoreViewMode.entries.firstOrNull { it.name == name } }
                ?: ScoreViewMode.VERTICAL,
            lastInputPortKey = prefs[LAST_INPUT_PORT],
            lastOutputPortKey = prefs[LAST_OUTPUT_PORT],
            autoAdvance = prefs[AUTO_ADVANCE] ?: true,
        )
    }

    suspend fun setVolume(channel: MixerChannel, volume: Float) {
        dataStore.edit { it[volumeKey(channel)] = volume.coerceIn(0f, 1f) }
    }

    suspend fun setMuted(channel: MixerChannel, muted: Boolean) {
        dataStore.edit { it[mutedKey(channel)] = muted }
    }

    suspend fun setLatencyTrimMs(trimMs: Int) {
        dataStore.edit { it[LATENCY_TRIM_MS] = trimMs }
    }

    suspend fun setLocalEcho(enabled: Boolean) {
        dataStore.edit { it[LOCAL_ECHO] = enabled }
    }

    suspend fun setPlayOnPhone(enabled: Boolean) {
        dataStore.edit { it[PLAY_ON_PHONE] = enabled }
    }

    suspend fun setScreenPiano(enabled: Boolean) {
        dataStore.edit { it[SCREEN_PIANO] = enabled }
    }

    suspend fun setScoreViewMode(mode: ScoreViewMode) {
        dataStore.edit { it[SCORE_VIEW_MODE] = mode.name }
    }

    suspend fun setAutoAdvance(enabled: Boolean) {
        dataStore.edit { it[AUTO_ADVANCE] = enabled }
    }

    suspend fun setLastInputPortKey(key: String?) {
        dataStore.edit { it.setOrRemove(LAST_INPUT_PORT, key) }
    }

    suspend fun setLastOutputPortKey(key: String?) {
        dataStore.edit { it.setOrRemove(LAST_OUTPUT_PORT, key) }
    }

    private fun Preferences.channel(channel: MixerChannel) = ChannelSettings(
        volume = this[volumeKey(channel)] ?: DEFAULT_VOLUME,
        muted = this[mutedKey(channel)] ?: false,
    )

    private fun MutablePreferences.setOrRemove(key: Preferences.Key<String>, value: String?) {
        if (value == null) remove(key) else this[key] = value
    }

    private fun volumeKey(channel: MixerChannel) = floatPreferencesKey("${channel.name.lowercase()}_volume")

    private fun mutedKey(channel: MixerChannel) = booleanPreferencesKey("${channel.name.lowercase()}_muted")

    private companion object {
        val LATENCY_TRIM_MS = intPreferencesKey("latency_trim_ms")
        val LOCAL_ECHO = booleanPreferencesKey("local_echo")
        val PLAY_ON_PHONE = booleanPreferencesKey("play_on_phone")
        val SCREEN_PIANO = booleanPreferencesKey("screen_piano")
        val SCORE_VIEW_MODE = stringPreferencesKey("score_view_mode")
        val AUTO_ADVANCE = booleanPreferencesKey("auto_advance")
        val LAST_INPUT_PORT = stringPreferencesKey("last_input_port_key")
        val LAST_OUTPUT_PORT = stringPreferencesKey("last_output_port_key")
    }
}
