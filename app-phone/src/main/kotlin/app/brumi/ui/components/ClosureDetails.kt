package app.brumi.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.brumi.core.model.Format
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.ReportType
import app.brumi.core.model.RoadClosure
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.ReportBadge
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** A closure or roadworks tapped on the map, with the road it is on once the address lookup answered. */
data class ClosureInfo(
    val closure: RoadClosure,
    /** The road at its place ("Rijksweg A12", "Biltstraat, Utrecht"); null while looking it up or unknown. */
    val road: String? = null,
    val lookingUp: Boolean = true,
)

/**
 * A sheet at the bottom with what is known about a closure or roadworks tapped on the free map: what it is, on
 * which road, since and until when, how long the stretch is and how far it is from you.
 */
@Composable
fun ClosureDetailsPage(info: ClosureInfo, from: GeoPoint?, onClose: () -> Unit) {
    val t = BrumiTheme.current
    val c = info.closure
    BackHandler(onBack = onClose)
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
        val landscape = maxWidth > maxHeight
        Column(
            Modifier
                .align(if (landscape) Alignment.BottomStart else Alignment.BottomCenter)
                .widthIn(max = if (landscape) 400.dp else 640.dp)
                .heightIn(max = maxHeight * if (landscape) 1f else 0.6f)
                .fillMaxWidth()
                .themedSurface()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ReportBadge(c.type, size = 40.dp)
                SectionTitle(closureTitle(c), Modifier.weight(1f))
                t.slots.actionButton(
                    ActionButtonParams(null, "close", onClose, contentDescription = "Sluiten"),
                    Modifier,
                )
            }
            closureLines(info, from).forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        line.label,
                        style = t.typography.body,
                        color = t.colors.onPanelMuted,
                        modifier = Modifier.weight(0.35f),
                    )
                    Text(
                        line.value,
                        style = t.typography.body,
                        color = t.colors.onPanel,
                        modifier = Modifier.weight(0.65f),
                    )
                }
            }
        }
    }
}

/** "Werkzaamheden", "Weg dicht": the description when there is one, else the kind. */
internal fun closureTitle(c: RoadClosure): String =
    c.description.ifBlank {
        when (c.type) {
            ReportType.ROADWORK -> "Werkzaamheden"
            else -> c.type.label
        }
    }

/** The lines of the sheet, in reading order; unknown facts are left out. */
internal fun closureLines(
    info: ClosureInfo,
    from: GeoPoint?,
    zone: ZoneId = ZoneId.systemDefault(),
): List<DetailLine> {
    val c = info.closure
    val road =
        when {
            info.road != null -> info.road
            info.lookingUp -> "Wordt opgezocht…"
            else -> null
        }
    return listOfNotNull(
        road?.let { DetailLine("Weg", it) },
        DetailLine(
            "Gevolg",
            when (c.type) {
                ReportType.ROAD_CLOSED -> "Weg afgesloten, je kunt er niet langs"
                ReportType.ROADWORK -> "Rijstroken dicht of versmald, reken op vertraging"
                ReportType.TRAFFIC_JAM -> "File"
                ReportType.ACCIDENT -> "Ongeluk, reken op vertraging"
                else -> c.type.label
            },
        ),
        c.lengthMeters?.let { DetailLine("Lengte", Format.distance(it)) },
        c.since?.let { DetailLine("Sinds", dateTime(it, zone)) },
        DetailLine("Tot", c.until?.let { dateTime(it, zone) } ?: "Onbekend"),
        from?.let { DetailLine("Afstand", "${Format.distance(it.distanceTo(c.point).roundToInt())} van je af") },
    )
}

private val DATE_TIME = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.forLanguageTag("nl-NL"))

private fun dateTime(epochMs: Long, zone: ZoneId): String = DATE_TIME.format(Instant.ofEpochMilli(epochMs).atZone(zone))
