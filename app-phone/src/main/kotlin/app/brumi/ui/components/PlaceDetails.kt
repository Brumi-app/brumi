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
import app.brumi.core.model.ChargingTariff
import app.brumi.core.model.Format
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.PlaceKind
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import java.util.Locale
import kotlin.math.roundToInt

/**
 * A sheet at the bottom with everything known about a charging location or fuel station tapped on the map, and a button to drive
 * there ([primaryLabel]). Fuel: name, brand, address and fuels. Charging: location, operator, address, free points,
 * power, plugs and every fee.
 */
@Composable
fun PlaceDetailsPage(
    place: MapPlace,
    from: GeoPoint?,
    primaryLabel: String,
    onPrimary: (Place) -> Unit,
    onClose: () -> Unit,
) {
    val t = BrumiTheme.current
    val charging = place.kind == PlaceKind.CHARGING
    BackHandler(onBack = onClose)
    // A sheet at the bottom over the map, like the other sheets; the map stays visible and usable above it.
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(if (charging) "Laadlocatie" else "Tankstation", Modifier.weight(1f))
                t.slots.actionButton(
                    ActionButtonParams(null, "close", onClose, contentDescription = "Sluiten"),
                    Modifier,
                )
            }
            ListRow(
                title = displayName(place),
                subtitle = place.address,
                trailing = from?.let { Format.distance(it.distanceTo(place.point).roundToInt()) },
                iconKey = place.kind.icon,
            )
            t.slots.actionButton(
                ActionButtonParams(primaryLabel, "route", { onPrimary(asPlace(place)) }, ButtonEmphasis.Primary),
                Modifier.fillMaxWidth(),
            )
            sections(place).forEach { (heading, lines) ->
                Text(t.typography.transform(heading), style = t.typography.title, color = t.colors.onPanel)
                lines.forEach { line ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            line.label,
                            style = t.typography.body,
                            color = t.colors.onPanelMuted,
                            modifier = Modifier.weight(0.45f),
                        )
                        Row(
                            Modifier.weight(0.55f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            line.icon?.let { ThemedIcon(it, t.colors.onPanel, size = 24.dp) }
                            Text(line.value, style = t.typography.body, color = t.colors.onPanel)
                        }
                    }
                }
            }
        }
    }
}

private fun displayName(place: MapPlace): String =
    place.title ?: place.name ?: if (place.kind == PlaceKind.CHARGING) "Laadlocatie" else "Tankstation"

/** A label and its value, with an optional icon before the value (a plug). */
internal data class DetailLine(val label: String, val value: String, val icon: String? = null)

private infix fun String.line(value: String) = DetailLine(this, value)

/** Headed groups of lines for the page. The brand is in the name already, so it has no line of its own. */
internal fun sections(place: MapPlace): List<Pair<String, List<DetailLine>>> {
    if (place.kind == PlaceKind.FUEL) {
        val about =
            listOfNotNull(
                place.address?.let { "Adres" line it },
                ("Brandstoffen" line place.fuels.sortedBy { it.ordinal }.joinToString(", ") { it.label })
                    .takeIf { place.fuels.isNotEmpty() },
            )
        return listOf("Gegevens" to about.ifEmpty { listOf("Brandstoffen" line "Niet bekend") })
    }
    val about = listOfNotNull(place.address?.let { "Adres" line it })
    val total = place.total
    val free =
        when {
            total == null -> null
            place.available != null -> "${place.available} van $total vrij"
            else -> "$total ${if (total == 1) "laadplek" else "laadplekken"}, bezetting onbekend"
        }
    val charging =
        listOfNotNull(
            free?.let { "Laadplekken" line it },
            place.maxKw?.let { "Laadcapaciteit" line "tot $it kW" },
        ) +
            place.connectors.entries
                .sortedByDescending { it.value ?: 0 }
                .map { (c, kw) -> DetailLine("Stekker", if (kw != null) "${c.label} · $kw kW" else c.label, c.icon) }
    val prices = prices(place.tariff ?: place.pricePerKwh?.let { ChargingTariff(perKwh = it) })
    return listOfNotNull(
        ("Gegevens" to about).takeIf { about.isNotEmpty() },
        ("Laden" to charging).takeIf { charging.isNotEmpty() },
        "Prijzen" to prices,
    )
}

private fun prices(t: ChargingTariff?): List<DetailLine> {
    if (t == null) return listOf("Tarief" line "Niet bekend")
    val lines =
        listOfNotNull(
            t.perKwh?.let { "Per kWh" line euro(it) },
            t.perSession?.let { "Starttarief" line "${euro(it)} per sessie" },
            t.perHour?.let { "Laadtijd" line "${euro(it)} per uur" },
            t.idlePerHour?.let { idle ->
                "Blokkeertarief" line
                    ("${euro(idle)} per uur" + (t.idleAfterMinutes?.let { " na ${minutes(it)}" } ?: ""))
            },
        )
    return lines.ifEmpty { listOf("Tarief" line "Niet bekend") }
}

private fun minutes(m: Int): String = if (m % 60 == 0) "${m / 60} uur" else "$m min"

private fun euro(v: Double): String = "€ " + String.format(Locale.forLanguageTag("nl-NL"), "%.2f", v)

/** The place to plan a route to. */
fun asPlace(place: MapPlace): Place =
    Place(
        name = displayName(place),
        detail = place.address ?: place.summary.orEmpty(),
        point = place.point,
    )
