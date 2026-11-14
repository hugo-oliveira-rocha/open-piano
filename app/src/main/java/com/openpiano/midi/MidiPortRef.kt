package com.openpiano.midi

/**
 * A MIDI port in this app's terms: an "input" carries keyboard -> app data, an "output" carries app -> keyboard data.
 * Android names ports from the device's point of view, so an app input is a device output port and vice versa.
 */
data class MidiPortRef(
    val deviceId: Int,
    val deviceName: String,
    val portNumber: Int,
    val portName: String?,
    val isUsb: Boolean,
) {
    /** Survives re-plugging, unlike [deviceId], which Android reassigns. */
    val key: String get() = "$deviceName#$portNumber"
}

data class MidiPorts(val inputs: List<MidiPortRef>, val outputs: List<MidiPortRef>)

data class MidiConnection(val input: MidiPortRef, val output: MidiPortRef?)
