package com.openpiano.ui.devices

import com.openpiano.data.SettingsStore
import com.openpiano.midi.MidiConnectionManager
import com.openpiano.midi.MidiPortRef
import kotlinx.coroutines.flow.first

/** An open device confirmation dialog, with the ports remembered from the last connection. */
data class DeviceDialogState(val rememberedInputKey: String?, val rememberedOutputKey: String?)

/** The logic behind [DeviceConfirmationDialog]: what it starts with and what confirming it does. */
class DeviceConnector(
    private val midiConnectionManager: MidiConnectionManager,
    private val settingsStore: SettingsStore,
) {
    suspend fun dialogState(): DeviceDialogState {
        val settings = settingsStore.settings.first()
        return DeviceDialogState(settings.lastInputPortKey, settings.lastOutputPortKey)
    }

    /** Connects the ports and remembers them for next time; returns false if they could not be opened. */
    suspend fun connect(input: MidiPortRef, output: MidiPortRef?): Boolean {
        if (!midiConnectionManager.connect(input, output)) return false
        settingsStore.setLastInputPortKey(input.key)
        settingsStore.setLastOutputPortKey(output?.key)
        return true
    }
}
