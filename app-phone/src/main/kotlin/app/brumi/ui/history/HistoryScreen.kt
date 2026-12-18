package app.brumi.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.brumi.core.data.history.RecentDestination
import app.brumi.core.model.Format
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.ui.components.BACK_BUTTON
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.SectionTitle
import app.brumi.ui.components.ThemedBackground
import app.brumi.ui.home.visitedLabel

data class HistoryActions(
    val onBack: () -> Unit = {},
    val onOpen: (RecentDestination) -> Unit = {},
    val onDelete: (RecentDestination) -> Unit = {},
    val onClear: () -> Unit = {},
)

/** All destinations driven to, stored on this device only. */
@Composable
fun HistoryScreen(history: List<RecentDestination>, actions: HistoryActions) {
    val t = BrumiTheme.current
    ThemedBackground(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(12.dp)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .themedSurface()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                t.slots.actionButton(
                    ActionButtonParams(null, "back", actions.onBack, contentDescription = "Terug"),
                    Modifier.size(BACK_BUTTON),
                )
                SectionTitle("Geschiedenis", Modifier.weight(1f), large = true)
                if (history.isNotEmpty()) {
                    t.slots.actionButton(
                        // Only the icon, so the title keeps its room.
                        ActionButtonParams(
                            null,
                            "trash",
                            actions.onClear,
                            ButtonEmphasis.Danger,
                            contentDescription = "Geschiedenis wissen",
                        ),
                        Modifier,
                    )
                }
            }
            Text(
                "Alleen op deze telefoon bewaard.",
                style = t.typography.caption,
                color = t.colors.onPanel,
            )
            if (history.isEmpty()) {
                Text("Nog geen ritten.", style = t.typography.body, color = t.colors.onPanel)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(history, key = { it.id }) { r ->
                    ListRow(
                        title = r.name,
                        subtitle =
                            listOf(
                                r.address,
                                visitedLabel(r.visitedAtEpochMillis),
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                        trailing = Format.distance(r.distanceMeters),
                        iconKey = "clock",
                        onClick = { actions.onOpen(r) },
                        actionIcon = "trash",
                        actionLabel = "${r.name} verwijderen",
                        onAction = { actions.onDelete(r) },
                    )
                }
            }
        }
    }
}
