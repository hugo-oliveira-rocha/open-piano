package com.openpiano.ui.session

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.openpiano.R
import com.openpiano.domain.learn.LearnPath
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LearnStep
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind
import com.openpiano.ui.learn.labelRes
import com.openpiano.ui.theme.OpenPianoTheme
import kotlin.math.roundToInt

private const val PERCENT = 100

/** The step being practised: its section, hands, speed and the tempo that results, and the accuracy needed to pass. */
@Composable
fun LearnBanner(learn: LearnState, targetBpm: Double, modifier: Modifier = Modifier) {
    val step = learn.step
    Column(modifier.fillMaxWidth()) {
        Text(
            text = stringResource(
                R.string.learn_banner_step,
                learn.section.label,
                stringResource(step.hands.labelRes()),
                step.speedPercent,
                (targetBpm * step.speedPercent / PERCENT).roundToInt(),
            ),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(R.string.learn_pass_threshold, (LearnPath.PASS_ACCURACY * PERCENT).roundToInt()),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LearnBannerPreview() {
    OpenPianoTheme {
        LearnBanner(
            learn = LearnState(
                section = Section(1, 1, "Bars 1–2", SectionKind.MINCED, 0, 1, HandSelection.BOTH, 96.0, 0),
                step = LearnStep(HandSelection.RIGHT, 60),
                canSkip = true,
            ),
            targetBpm = 96.0,
        )
    }
}
