package app.brumi.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.ProgressBar
import app.brumi.core.theme.components.Text

/** Something is being worked on: what, with a running bar under it. Screen readers hear the text once. */
@Composable
fun Busy(text: String, modifier: Modifier = Modifier) {
    val t = BrumiTheme.current
    Column(
        modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text, style = t.typography.body, color = t.colors.onPanel)
        // A still frame where nothing may keep moving (previews, screenshot tests): the bar stands still.
        ProgressBar(
            Modifier.fillMaxWidth(),
            color = t.colors.accent,
            trackColor = t.colors.panelAlt,
            progress = if (LocalInspectionMode.current) ({ STILL }) else null,
        )
    }
}

private const val STILL = 0.4f
