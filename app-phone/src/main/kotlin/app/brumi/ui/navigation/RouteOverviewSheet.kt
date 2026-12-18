package app.brumi.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.brumi.core.model.EtaInfo
import app.brumi.core.model.Format
import app.brumi.core.model.Maneuver
import app.brumi.core.model.capitalized
import app.brumi.core.navigation.UpcomingManeuver
import app.brumi.core.navigation.VoiceGuide
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.SectionTitle

/** One line in the route overview. */
data class OverviewRow(
    val title: String,
    val subtitle: String?,
    val distanceMeters: Int,
    val iconKey: String,
)

/** The route overview opened from the arrival time: what is still ahead on this trip. */
data class RouteOverview(
    val destination: String,
    val eta: EtaInfo,
    val rows: List<OverviewRow>,
) {
    companion object {
        fun of(
            destination: String,
            eta: EtaInfo,
            ahead: List<UpcomingManeuver>,
        ) = RouteOverview(
            destination,
            eta,
            ahead.take(MAX_ROWS).map { u ->
                val m = u.maneuver
                val arrive = m.maneuver == Maneuver.ARRIVE
                OverviewRow(
                    title =
                        if (arrive) {
                            destination
                        } else {
                            VoiceGuide
                                .action(
                                    m,
                                    withNames = false,
                                ).capitalized()
                        },
                    subtitle =
                        when {
                            arrive -> "Bestemming"
                            else ->
                                listOfNotNull(
                                    m.road.takeIf { it.isNotBlank() && !it.startsWith("Afrit") },
                                    m.towards?.takeIf { it.isNotBlank() }?.let { "richting $it" },
                                ).joinToString(" � ").ifEmpty { null }
                        },
                    distanceMeters = u.distanceMeters.toInt(),
                    iconKey = m.maneuver.iconKey,
                )
            },
        )

        private const val MAX_ROWS = 12
    }
}

@Composable
fun RouteOverviewSheet(
    overview: RouteOverview,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = BrumiTheme.current
    Column(
        modifier
            .themedSurface()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Route naar ${overview.destination}", Modifier.weight(1f))
            t.slots.actionButton(ActionButtonParams("Sluiten", null, onClose), Modifier)
        }
        val e = overview.eta
        Text(
            "${e.remainingMinutes} min · ${Format.distance(e.remainingMeters)} · aankomst ${e.arrivalTime}",
            style = t.typography.body,
            color = t.colors.onPanelMuted,
        )
        overview.rows.forEach { r ->
            ListRow(
                title = r.title,
                subtitle = r.subtitle,
                trailing = Format.distance(r.distanceMeters),
                iconKey = r.iconKey,
            )
        }
    }
}
