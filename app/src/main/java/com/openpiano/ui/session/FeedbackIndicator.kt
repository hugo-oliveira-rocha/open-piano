package com.openpiano.ui.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.openpiano.R
import com.openpiano.domain.eval.Judgement
import com.openpiano.domain.eval.PerformanceReport
import com.openpiano.domain.eval.Verdict
import com.openpiano.session.PlayCounters
import com.openpiano.ui.theme.OpenPianoTheme
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private const val PRESS_VISIBLE_MS = 1_500L
private const val NANOS_PER_MILLI = 1_000_000.0

/**
 * The judgement of the latest key press for a moment, the running counters and the result of the previous pass.
 * [neededAccuracy] is the accuracy a pass must reach in Learn mode, null in a free session.
 */
@Composable
fun FeedbackIndicator(
    counters: PlayCounters,
    press: Judgement?,
    lastPass: PerformanceReport?,
    neededAccuracy: Float?,
    modifier: Modifier = Modifier,
) {
    var pressVisible by remember(press) { mutableStateOf(press != null) }
    LaunchedEffect(press) {
        delay(PRESS_VISIBLE_MS)
        pressVisible = false
    }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = if (pressVisible && press != null) press.label() else "",
                style = MaterialTheme.typography.titleMedium,
                color = if (press?.verdict == Verdict.CORRECT) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Text(
                text = stringResource(
                    R.string.feedback_counters,
                    counters.correct,
                    counters.wrongNote,
                    counters.early,
                    counters.late,
                ),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (lastPass != null) {
            val accuracy = (lastPass.accuracy * 100).roundToInt()
            Text(
                text = if (neededAccuracy == null) {
                    stringResource(R.string.feedback_last_pass, accuracy)
                } else {
                    stringResource(R.string.feedback_last_pass_need, accuracy, (neededAccuracy * 100).roundToInt())
                },
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun Judgement.label(): String {
    val millis = (abs(offsetNanos) / NANOS_PER_MILLI).roundToInt()
    return when (verdict) {
        Verdict.CORRECT -> stringResource(R.string.feedback_on_time)
        Verdict.EARLY -> stringResource(R.string.feedback_early, millis)
        Verdict.LATE -> stringResource(R.string.feedback_late, millis)
        Verdict.WRONG_NOTE -> stringResource(R.string.feedback_wrong_note)
    }
}

@Preview(showBackground = true)
@Composable
private fun FeedbackIndicatorPreview() {
    OpenPianoTheme {
        FeedbackIndicator(
            counters = PlayCounters(correct = 12, wrongNote = 1, early = 2, late = 3),
            press = Judgement(Verdict.EARLY, intArrayOf(0), -132_000_000),
            lastPass = null,
            neededAccuracy = null,
        )
    }
}
