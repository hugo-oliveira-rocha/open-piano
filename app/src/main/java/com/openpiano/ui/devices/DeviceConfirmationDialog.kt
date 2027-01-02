package com.openpiano.ui.devices

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.midi.MidiPortRef
import com.openpiano.midi.MidiPorts
import com.openpiano.ui.theme.OpenPianoTheme

/**
 * The mandatory step before a session: the user explicitly picks the keyboard input and the playback output.
 * Initial selections are only defaults; nothing is connected until [onConfirm]. [onUseScreenPiano], where given, offers
 * to go on without a keyboard.
 */
@Composable
fun DeviceConfirmationDialog(
    ports: MidiPorts,
    initialInputKey: String?,
    initialOutputKey: String?,
    onConfirm: (input: MidiPortRef, output: MidiPortRef?) -> Unit,
    onDismiss: () -> Unit,
    onUseScreenPiano: (() -> Unit)? = null,
) {
    val (initialInput, initialOutput) = remember { defaultSelection(ports, initialInputKey, initialOutputKey) }
    var inputKey by remember { mutableStateOf(initialInput?.key) }
    var outputKey by remember { mutableStateOf(initialOutput?.key) }
    // The device behind a selection may be unplugged while the dialog is open.
    LaunchedEffect(ports) {
        if (ports.inputs.none { it.key == inputKey }) inputKey = null
        if (ports.outputs.none { it.key == outputKey }) outputKey = null
    }
    val selectedInput = ports.inputs.firstOrNull { it.key == inputKey }
    val selectedOutput = ports.outputs.firstOrNull { it.key == outputKey }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.devices_dialog_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SectionTitle(stringResource(R.string.devices_input_title))
                if (ports.inputs.isEmpty()) {
                    Text(stringResource(R.string.devices_no_input), style = MaterialTheme.typography.bodyMedium)
                }
                ports.inputs.forEach { port ->
                    PortOption(port, selected = port.key == inputKey, onClick = { inputKey = port.key })
                }
                SectionTitle(stringResource(R.string.devices_output_title))
                PortOption(port = null, selected = outputKey == null, onClick = { outputKey = null })
                ports.outputs.forEach { port ->
                    PortOption(port, selected = port.key == outputKey, onClick = { outputKey = port.key })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selectedInput != null,
                onClick = { selectedInput?.let { onConfirm(it, selectedOutput) } },
            ) { Text(stringResource(R.string.common_confirm)) }
        },
        // Not in a Row of their own, so that the dialog can wrap the three buttons on a narrow screen.
        dismissButton = {
            onUseScreenPiano?.let {
                TextButton(onClick = it) { Text(stringResource(R.string.devices_use_screen_piano)) }
            }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/** Prefers the remembered ports; otherwise the only USB input and the output on the same device. */
private fun defaultSelection(
    ports: MidiPorts,
    rememberedInputKey: String?,
    rememberedOutputKey: String?,
): Pair<MidiPortRef?, MidiPortRef?> {
    val remembered = ports.inputs.firstOrNull { it.key == rememberedInputKey }
    if (remembered != null) return remembered to ports.outputs.firstOrNull { it.key == rememberedOutputKey }
    val usbInput = ports.inputs.singleOrNull { it.isUsb } ?: return null to null
    return usbInput to ports.outputs.firstOrNull { it.deviceId == usbInput.deviceId }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

/** A radio row for [port], or for the "no output" choice when [port] is null. */
@Composable
private fun PortOption(port: MidiPortRef?, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(port?.deviceName ?: stringResource(R.string.devices_output_none)) },
        supportingContent = port?.let { { Text(it.portName ?: stringResource(R.string.devices_port_number, it.portNumber)) } },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        trailingContent = if (port?.isUsb == true) {
            { Icon(Icons.Default.Usb, contentDescription = stringResource(R.string.devices_usb)) }
        } else {
            null
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    )
}

private val previewKeyboard = MidiPortRef(1, "FP-30X", 0, "FP-30X MIDI 1", isUsb = true)

@Preview(showBackground = true)
@Composable
private fun DeviceConfirmationDialogPreview() {
    OpenPianoTheme {
        DeviceConfirmationDialog(
            ports = MidiPorts(
                inputs = listOf(previewKeyboard),
                outputs = listOf(previewKeyboard, MidiPortRef(2, "Synth", 1, null, isUsb = false)),
            ),
            initialInputKey = null,
            initialOutputKey = null,
            onConfirm = { _, _ -> },
            onDismiss = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun DeviceConfirmationDialogEmptyPreview() {
    OpenPianoTheme {
        DeviceConfirmationDialog(
            ports = MidiPorts(emptyList(), emptyList()),
            initialInputKey = null,
            initialOutputKey = null,
            onConfirm = { _, _ -> },
            onDismiss = {},
            onUseScreenPiano = {},
        )
    }
}
