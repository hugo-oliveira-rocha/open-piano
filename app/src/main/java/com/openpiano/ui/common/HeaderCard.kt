package com.openpiano.ui.common

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.openpiano.ui.theme.OpenPianoTheme

private val CARD_MARGIN = 8.dp
private val CARD_SHAPE = RoundedCornerShape(16.dp)
private val HEADER_GAP = 4.dp
private val HEADER_HEIGHT = 64.dp
private val LANDSCAPE_HEADER_HEIGHT = 52.dp // landscape height is short

/** Insets a score from the screen edges and the bars around it, and rounds its paper into a card. */
internal fun Modifier.scoreCard(): Modifier = padding(CARD_MARGIN).clip(CARD_SHAPE)

/**
 * The top bar of every screen: a card inset from the edges with a centred title. The card itself keeps clear of the
 * status bar and of a cutout or side bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeaderCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val titleStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    val subtitleStyle = MaterialTheme.typography.labelSmall
    val minHeight = if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        LANDSCAPE_HEADER_HEIGHT
    } else {
        HEADER_HEIGHT
    }
    // The app bar clips to its height, so a large font must be given room.
    val textHeight = with(LocalDensity.current) {
        titleStyle.lineHeight.toDp() + if (subtitle == null) 0.dp else subtitleStyle.lineHeight.toDp()
    }
    Surface(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(start = CARD_MARGIN, top = HEADER_GAP, end = CARD_MARGIN),
        shape = CARD_SHAPE,
        color = MaterialTheme.colorScheme.surface,
    ) {
        CenterAlignedTopAppBar(
            title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    subtitle?.let { Text(it, style = subtitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            },
            navigationIcon = navigationIcon,
            actions = actions,
            expandedHeight = maxOf(minHeight, textHeight),
            windowInsets = WindowInsets(0, 0, 0, 0),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
    }
}

@Preview(widthDp = 360)
@Composable
private fun HeaderCardPreview() {
    OpenPianoTheme {
        HeaderCard(
            title = "Gymnopédie No. 1, a rather long title",
            subtitle = "Connected to Digital Piano",
            navigationIcon = {
                IconButton(onClick = {}) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) }
            },
            actions = { IconButton(onClick = {}) { Icon(Icons.Default.MoreVert, contentDescription = null) } },
        )
    }
}
