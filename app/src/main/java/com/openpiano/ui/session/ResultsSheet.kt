package com.openpiano.ui.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.openpiano.R
import com.openpiano.domain.eval.PerformanceReport
import com.openpiano.domain.eval.PracticeReport
import com.openpiano.domain.eval.Verdict
import com.openpiano.domain.model.Spelling
import com.openpiano.session.MeasureErrors
import com.openpiano.session.TakeResult
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.roundToInt

private const val STEP_NAMES = "CDEFGAB"
private const val NANOS_PER_MILLI = 1_000_000.0

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultsSheet(
    result: TakeResult,
    passedStep: PassedStep?,
    onRetry: () -> Unit,
    onNextStep: () -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (passedStep != null) {
                Text(stringResource(R.string.results_passed), style = MaterialTheme.typography.headlineSmall)
                if (passedStep.next == null) Text(stringResource(R.string.results_path_complete))
            }
            when (result) {
                is TakeResult.Practice -> PracticeSummary(result.report)
                is TakeResult.Play -> PlaySummary(result.report, result.errors, Modifier.weight(1f, fill = false))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = onClose) { Text(stringResource(R.string.results_close)) }
                if (passedStep?.next != null) {
                    OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.results_retry)) }
                    Button(onClick = onNextStep) { Text(stringResource(R.string.results_next_step)) }
                } else {
                    Button(onClick = onRetry) { Text(stringResource(R.string.results_retry)) }
                }
            }
        }
    }
}

@Composable
private fun PracticeSummary(report: PracticeReport) {
    Text(stringResource(R.string.results_chords_completed, report.completedChords, report.totalChords))
    Text(stringResource(R.string.results_clean_chords, (report.accuracy * 100).roundToInt()))
    Text(stringResource(R.string.results_wrong_presses, report.wrongPresses))
}

@Composable
private fun PlaySummary(report: PerformanceReport, errors: List<MeasureErrors>, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.results_accuracy, (report.accuracy * 100).roundToInt()),
        style = MaterialTheme.typography.titleLarge,
    )
    Text(stringResource(R.string.results_wrong_notes, report.wrongNotes))
    Text(stringResource(R.string.results_early, report.early))
    Text(stringResource(R.string.results_late, report.late))
    Text(stringResource(R.string.results_mean_offset, (report.meanOffsetNanos / NANOS_PER_MILLI).roundToInt()))
    LazyColumn(modifier) {
        for (measure in errors) {
            item(key = "measure${measure.measureNumber}") {
                Text(
                    text = stringResource(R.string.results_measure, measure.measureNumber),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(measure.errors) { error ->
                Text("${error.note.spelling.label()}  ${stringResource(error.verdict.labelRes())}")
            }
        }
    }
}

private fun Verdict.labelRes(): Int = when (this) {
    Verdict.CORRECT -> R.string.feedback_on_time
    Verdict.WRONG_NOTE -> R.string.feedback_wrong_note
    Verdict.EARLY -> R.string.results_category_early
    Verdict.LATE -> R.string.results_category_late
}

private fun Spelling.label(): String {
    val accidental = if (alter >= 0) "♯".repeat(alter) else "♭".repeat(-alter)
    return "${STEP_NAMES[step]}$accidental$octave"
}

@Preview(showBackground = true)
@Composable
private fun PracticeResultsPreview() {
    OpenPianoTheme {
        Column(Modifier.padding(16.dp)) { PracticeSummary(PracticeReport(totalChords = 20, completedChords = 20, wrongPresses = 3, cleanChords = 17)) }
    }
}
