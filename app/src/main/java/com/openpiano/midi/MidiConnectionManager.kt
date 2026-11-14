package com.openpiano.midi

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiReceiver
import android.util.Log
import com.openpiano.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.Closeable
import java.io.IOException
import kotlin.coroutines.resume

private const val TAG = "MidiConnectionManager"
private const val CHANNEL_1_NOTE_OFF = 0x80
private const val CHANNEL_1_NOTE_ON = 0x90
private const val CHANNEL_1_CONTROL_CHANGE = 0xB0
private const val CC_SUSTAIN = 64
private const val CC_ALL_NOTES_OFF = 123

/** App-lifetime owner of the MIDI devices: tracks hot-plug and holds the single open keyboard connection. */
class MidiConnectionManager(context: Context) {
    private val appContext = context.applicationContext
    private val midiManager: MidiManager? = appContext.getSystemService(MidiManager::class.java)

    private val _ports = MutableStateFlow(MidiPorts(emptyList(), emptyList()))
    val ports: StateFlow<MidiPorts> = _ports.asStateFlow()

    private val _connection = MutableStateFlow<MidiConnection?>(null)
    val connection: StateFlow<MidiConnection?> = _connection.asStateFlow()

    @Volatile
    private var listener: MidiInputListener? = null

    private val listenerForwarder = object : MidiInputListener {
        override fun onNoteOn(pitch: Int, velocity: Int, timestampNanos: Long) {
            listener?.onNoteOn(pitch, velocity, timestampNanos)
        }

        override fun onNoteOff(pitch: Int, timestampNanos: Long) {
            listener?.onNoteOff(pitch, timestampNanos)
        }

        override fun onSustain(down: Boolean, timestampNanos: Long) {
            listener?.onSustain(down, timestampNanos)
        }
    }

    private val lock = Any()
    private var session: Session? = null // guarded by lock
    private val sendBuffer = ByteArray(3) // guarded by lock

    init {
        refreshPorts()
        midiManager?.registerDeviceCallback(
            MidiManager.TRANSPORT_MIDI_BYTE_STREAM,
            appContext.mainExecutor,
            object : MidiManager.DeviceCallback() {
                override fun onDeviceAdded(device: MidiDeviceInfo) = refreshPorts()

                override fun onDeviceRemoved(device: MidiDeviceInfo) {
                    refreshPorts()
                    val active = connection.value
                    if (active != null && device.id in listOfNotNull(active.input.deviceId, active.output?.deviceId)) {
                        disconnect()
                    }
                }
            },
        )
    }

    fun setListener(listener: MidiInputListener?) {
        this.listener = listener
    }

    /** Opens the given ports, closing any previous connection first. Returns false if a device or port could not be opened. */
    suspend fun connect(input: MidiPortRef, output: MidiPortRef?): Boolean {
        disconnect()
        val manager = midiManager ?: return false
        val resources = mutableListOf<Closeable>()
        var established = false
        try {
            val newSession = openSession(manager, input, output, resources) ?: return false
            replaceSession(newSession)
            established = true
            return true
        } finally {
            if (!established) resources.closeAll()
        }
    }

    fun disconnect() = replaceSession(null)

    fun sendNoteOn(pitch: Int, velocity: Int, atNanos: Long = 0) =
        withKeyboardPort { it.sendMessage(CHANNEL_1_NOTE_ON, pitch, velocity, atNanos) }

    fun sendNoteOff(pitch: Int, atNanos: Long = 0) =
        withKeyboardPort { it.sendMessage(CHANNEL_1_NOTE_OFF, pitch, 0, atNanos) }

    fun sendAllNotesOff() = withKeyboardPort {
        it.flush()
        it.sendMessage(CHANNEL_1_CONTROL_CHANGE, CC_ALL_NOTES_OFF, 0, 0)
        it.sendMessage(CHANNEL_1_CONTROL_CHANGE, CC_SUSTAIN, 0, 0)
    }

    private suspend fun openSession(
        manager: MidiManager,
        input: MidiPortRef,
        output: MidiPortRef?,
        resources: MutableList<Closeable>,
    ): Session? {
        val inputDevice = manager.openDeviceById(input.deviceId)?.also { resources += it } ?: return null
        val keyboardPort = if (output == null) {
            null
        } else {
            val outputDevice = if (output.deviceId == input.deviceId) {
                inputDevice
            } else {
                manager.openDeviceById(output.deviceId)?.also { resources += it } ?: return null
            }
            outputDevice.openInputPort(output.portNumber)?.also { resources += it } ?: return null
        }
        val devicePort = inputDevice.openOutputPort(input.portNumber)?.also { resources += it } ?: return null

        val parser = MidiMessageParser(listenerForwarder)
        devicePort.connect(object : MidiReceiver() {
            override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                parser.feed(msg, offset, count, if (timestamp == 0L) System.nanoTime() else timestamp)
            }
        })
        return Session(MidiConnection(input, output), keyboardPort, resources)
    }

    private fun replaceSession(newSession: Session?) {
        val old = synchronized(lock) { session.also { session = newSession } }
        old?.resources?.closeAll()
        _connection.value = newSession?.connection
    }

    /** Runs [block] on the open app -> keyboard port, if any; an [IOException] means the device vanished. */
    private inline fun withKeyboardPort(block: (MidiInputPort) -> Unit) {
        val sent = synchronized(lock) {
            val port = session?.keyboardPort ?: return
            try {
                block(port)
                true
            } catch (e: IOException) {
                Log.w(TAG, "Keyboard port failed, disconnecting", e)
                false
            }
        }
        if (!sent) disconnect()
    }

    // Must be called with [lock] held, because it uses the shared [sendBuffer].
    private fun MidiInputPort.sendMessage(status: Int, data1: Int, data2: Int, atNanos: Long) {
        sendBuffer[0] = status.toByte()
        sendBuffer[1] = data1.toByte()
        sendBuffer[2] = data2.toByte()
        send(sendBuffer, 0, sendBuffer.size, atNanos)
    }

    private fun refreshPorts() {
        val manager = midiManager ?: return
        val devices = manager.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM)
            .sortedByDescending { it.type == MidiDeviceInfo.TYPE_USB }
        // Android names ports from the device's view: its output ports feed our inputs and vice versa.
        _ports.value = MidiPorts(
            inputs = devices.flatMap { it.portRefs(MidiDeviceInfo.PortInfo.TYPE_OUTPUT) },
            outputs = devices.flatMap { it.portRefs(MidiDeviceInfo.PortInfo.TYPE_INPUT) },
        )
    }

    private fun MidiDeviceInfo.portRefs(portType: Int): List<MidiPortRef> {
        val name = displayName()
        return ports.filter { it.type == portType }.map {
            MidiPortRef(id, name, it.portNumber, it.name.ifEmpty { null }, type == MidiDeviceInfo.TYPE_USB)
        }
    }

    private fun MidiDeviceInfo.displayName(): String = listOf(
        MidiDeviceInfo.PROPERTY_NAME,
        MidiDeviceInfo.PROPERTY_PRODUCT,
        MidiDeviceInfo.PROPERTY_MANUFACTURER,
    ).firstNotNullOfOrNull { properties.getString(it)?.takeIf(String::isNotBlank) }
        ?: appContext.getString(R.string.midi_device_unknown)

    private class Session(
        val connection: MidiConnection,
        val keyboardPort: MidiInputPort?,
        val resources: List<Closeable>,
    )
}

private suspend fun MidiManager.openDeviceById(deviceId: Int): MidiDevice? {
    val info = getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).firstOrNull { it.id == deviceId }
        ?: return null
    return suspendCancellableCoroutine { continuation ->
        openDevice(info, { device -> continuation.resume(device) { _, deviceToClose, _ -> deviceToClose?.closeQuietly() } }, null)
    }
}

/** Closes the most recently opened first, so ports go before the devices they belong to. */
private fun List<Closeable>.closeAll() = asReversed().forEach { it.closeQuietly() }

private fun Closeable.closeQuietly() {
    try {
        close()
    } catch (e: IOException) {
        Log.w(TAG, "Failed to close MIDI resource", e)
    }
}
