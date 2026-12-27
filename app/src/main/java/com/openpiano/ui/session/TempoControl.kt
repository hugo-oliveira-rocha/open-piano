package com.openpiano.ui.session

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openpiano.R
import com.openpiano.session.MAX_BPM
import com.openpiano.session.MIN_BPM
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.roundToInt

private val BPM_RANGE = MIN_BPM.toFloat()..MAX_BPM.toFloat()
private val MIN_VALUE_SIZE = 14.sp

/**
 * The value with its steps and tap tempo above a slider that has the whole width. The tempo is whole beats per
 * minute; the slider rounds instead of stepping so that it shows no tick marks.
 */
@Composable
fun TempoControl(
    bpm: Double,
    enabled: Boolean,
    onBpmChange: (Double) -> Unit,
    onTapTempo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val wholeBpm = bpm.roundToInt()
    val valueStyle = MaterialTheme.typography.titleLarge
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onBpmChange(wholeBpm - 1.0) }, enabled = enabled) {
                Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.tempo_slower))
            }
            Text(
                text = stringResource(R.string.tempo_bpm, wholeBpm),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = valueStyle,
                maxLines = 1,
                // Shrinks rather than loses the unit where a large font leaves too little room.
                autoSize = TextAutoSize.StepBased(minFontSize = MIN_VALUE_SIZE, maxFontSize = valueStyle.fontSize),
            )
            IconButton(onClick = { onBpmChange(wholeBpm + 1.0) }, enabled = enabled) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.tempo_faster))
            }
            OutlinedButton(
                onClick = onTapTempo,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) { Text(stringResource(R.string.tempo_tap)) }
        }
        Slider(
            value = bpm.toFloat(),
            onValueChange = { onBpmChange(it.roundToInt().toDouble()) },
            valueRange = BPM_RANGE,
            enabled = enabled,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TempoControlPreview() {
    OpenPianoTheme {
        TempoControl(bpm = 96.0, enabled = true, onBpmChange = {}, onTapTempo = {})
    }
}
