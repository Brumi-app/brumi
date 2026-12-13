package app.brumi.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.brumi.core.model.Place
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis

/**
 * The stops of a trip in one place: in driving order, sorted by dragging, each with its own remove button, and a
 * button to add one. Used in the route preview and during the trip.
 */
@Composable
fun StopsSheet(
    stops: List<Place>,
    onMove: (Place, Int) -> Unit,
    onRemove: (Place) -> Unit,
    onAdd: () -> Unit,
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
            SectionTitle("Tussenstops", Modifier.weight(1f))
            t.slots.actionButton(ActionButtonParams("Klaar", null, onClose, ButtonEmphasis.Primary), Modifier)
        }
        StopsEditor(stops, onMove, onRemove, onAdd)
    }
}

/** The stops in driving order, sortable by dragging, each removable, and the button to add one. */
@Composable
fun StopsEditor(
    stops: List<Place>,
    onMove: (Place, Int) -> Unit,
    onRemove: (Place) -> Unit,
    onAdd: () -> Unit,
) {
    val t = BrumiTheme.current
    Explanation(
        when {
            stops.isEmpty() -> "Nog geen tussenstops. Een nieuwe stop komt op zijn plek langs de route."
            stops.size == 1 -> "Een nieuwe stop komt op zijn plek langs de route."
            else -> "Je rijdt ze in deze volgorde. Versleep een stop aan het streepjes-icoon om te sorteren."
        },
        muted = true,
    )
    ReorderableRows(
        items = stops,
        key = { "${it.name}@${it.point.lat},${it.point.lon}" },
        label = { it.name },
        onMove = onMove,
    ) { stop, i, dragging ->
        ListRow(
            title = stop.name,
            subtitle = listOf("Stop ${i + 1}", stop.detail).filter { it.isNotBlank() }.joinToString(" · "),
            iconKey = "pin",
            selected = dragging,
            actionIcon = "trash",
            actionLabel = "${stop.name} weghalen",
            onAction = { onRemove(stop) },
            modifier = Modifier.weight(1f),
        )
    }
    t.slots.actionButton(
        ActionButtonParams("Tussenstop toevoegen", "pin_add", onAdd),
        Modifier.fillMaxWidth(),
    )
}

/** "Shell Breukelen", "Shell Breukelen en Bakkerij Bart", "Shell Breukelen en 2 andere". */
fun stopsSummary(stops: List<Place>): String =
    when (stops.size) {
        0 -> ""
        1 -> stops[0].name
        2 -> "${stops[0].name} en ${stops[1].name}"
        else -> "${stops[0].name} en ${stops.size - 1} andere"
    }
