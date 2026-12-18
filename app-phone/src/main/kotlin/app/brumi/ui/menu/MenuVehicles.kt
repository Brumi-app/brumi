package app.brumi.ui.menu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import app.brumi.core.model.Connector
import app.brumi.core.model.Drive
import app.brumi.core.model.Vehicle
import app.brumi.core.model.VehicleType
import app.brumi.core.model.formatSize
import app.brumi.core.model.parseSize
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.ui.components.Explanation
import app.brumi.ui.components.GroupTitle
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.TextInputRow
import app.brumi.ui.components.ToggleRow
import java.util.UUID

@Composable
internal fun VehiclesPage(state: MenuUiState, actions: MenuActions, onEdit: (Vehicle) -> Unit) {
    val t = BrumiTheme.current
    Text(
        "Tik op een voertuig om ermee te rijden. De kaart toont dan alleen laadpunten met een passende stekker en " +
            "tankstations met de juiste brandstof.",
        style = t.typography.body,
        color = t.colors.onPanel,
    )
    state.vehicles.forEach { v ->
        ListRow(
            title = v.title.ifEmpty { "Voertuig" },
            subtitle = v.summary.ifEmpty { "Geen gegevens" },
            selected = v.id == state.activeVehicleId,
            onClick = { actions.onSelectVehicle(v.id) },
            actionIcon = "edit",
            actionLabel = "${v.title} wijzigen",
            onAction = { onEdit(v) },
        )
    }
    ListRow(
        title = "Geen voertuig",
        subtitle = "Alle laad- en tankstations zichtbaar",
        selected = state.activeVehicleId == null || state.vehicles.none { it.id == state.activeVehicleId },
        onClick = { actions.onSelectVehicle(null) },
    )
    t.slots.actionButton(
        ActionButtonParams(
            "Voertuig toevoegen",
            "pin_add",
            { onEdit(Vehicle(id = UUID.randomUUID().toString(), description = "")) },
        ),
        Modifier.fillMaxWidth(),
    )
}

/**
 * Description, licence plate, type, drive and, for a vehicle that charges, its plugs; then its size and weight,
 * which the routes keep to.
 */
@Composable
internal fun VehicleEditor(vehicle: Vehicle, isNew: Boolean, onSave: (Vehicle) -> Unit, onDelete: () -> Unit) {
    val t = BrumiTheme.current
    val description = rememberTextFieldState(vehicle.description)
    val plate = rememberTextFieldState(vehicle.plate)
    var type by remember(vehicle.id) { mutableStateOf(vehicle.type) }
    var drive by remember(vehicle.id) { mutableStateOf(vehicle.drive) }
    var plugs by remember(vehicle.id) { mutableStateOf(vehicle.plugs) }
    val height = rememberTextFieldState(vehicle.heightM?.formatSize().orEmpty())
    val width = rememberTextFieldState(vehicle.widthM?.formatSize().orEmpty())
    val length = rememberTextFieldState(vehicle.lengthM?.formatSize().orEmpty())
    val weight = rememberTextFieldState(vehicle.weightT?.formatSize().orEmpty())
    val axleLoad = rememberTextFieldState(vehicle.axleLoadT?.formatSize().orEmpty())
    var trailer by remember(vehicle.id) { mutableStateOf(vehicle.trailer) }
    var hazmat by remember(vehicle.id) { mutableStateOf(vehicle.hazmat) }
    var tempo100 by remember(vehicle.id) { mutableStateOf(vehicle.tempo100) }
    TextInputRow("Omschrijving", description, placeholder = "Bijvoorbeeld: Tesla Model 3")
    TextInputRow("Kenteken", plate, placeholder = "AB-123-C", capitals = true)

    GroupTitle("Soort voertuig")
    TileGrid(VehicleType.entries, { it == type }, { it.label }, { it.icon }) { type = if (it == type) null else it }

    GroupTitle("Brandstof")
    Choices(Drive.entries, drive, { it.label }, { null }) { drive = it }

    if (drive?.charges == true) {
        GroupTitle("Stekkers")
        Explanation(
            "Kies alle stekkers die passen. Zonder keuze toont de kaart alle laadpunten.",
        )
        TileGrid(PLUG_ORDER, { it in plugs }, { it.longLabel }, { it.icon }) { c ->
            plugs = if (c in plugs) plugs - c else plugs + c
        }
    }

    val heavy = type == VehicleType.TRUCK || type == VehicleType.BUS
    if (type != VehicleType.MOTORCYCLE) {
        GroupTitle("Afmetingen en gewicht")
        Explanation(
            "De route mijdt bruggen, tunnels en wegen waar je voertuig te hoog, te breed, te lang of te zwaar " +
                "voor is, en onderweg zie je de snelheid die voor je voertuig geldt. Gewicht is het toegestane " +
                "totaalgewicht van het kentekenbewijs. Vul in wat je weet; leeg laten mag." +
                if (type == VehicleType.TRUCK) " Onbekende maten rekenen als de grootste vrachtwagen." else "",
        )
        if (!heavy) ToggleRow("Met aanhanger of caravan", trailer, { trailer = it })
        val combined = if (trailer) " (met aanhanger)" else ""
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextInputRow("Hoogte in m$combined", height, Modifier.weight(1f), placeholder = "2,1", decimal = true)
            TextInputRow("Breedte in m$combined", width, Modifier.weight(1f), placeholder = "2,3", decimal = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextInputRow("Lengte in m$combined", length, Modifier.weight(1f), placeholder = "12", decimal = true)
            TextInputRow(
                "Max. gewicht in ton$combined",
                weight,
                Modifier.weight(1f),
                placeholder = "3,5",
                decimal = true,
            )
        }
        if (heavy) {
            TextInputRow("Asdruk in ton (zwaarste as)", axleLoad, placeholder = "11,5", decimal = true)
        }
        if (type == VehicleType.TRUCK) ToggleRow("Gevaarlijke stoffen (ADR)", hazmat, { hazmat = it })
        if (type == VehicleType.BUS || trailer) {
            ToggleRow(
                if (type == VehicleType.BUS) "Tempo 100 (100 km/u-keuring)" else "Tempo 100-plaat op de aanhanger",
                tempo100,
                { tempo100 = it },
            )
        }
    }

    t.slots.actionButton(
        ActionButtonParams(
            "Opslaan",
            "check",
            {
                onSave(
                    vehicle.copy(
                        description = description.text.toString().trim(),
                        plate =
                            plate.text
                                .toString()
                                .trim()
                                .uppercase(),
                        type = type,
                        drive = drive,
                        plugs = if (drive?.charges == true) plugs else emptySet(),
                        heightM = parseSize(height.text, 1.0..5.0).takeIf { type != VehicleType.MOTORCYCLE },
                        widthM = parseSize(width.text, 1.0..3.5).takeIf { type != VehicleType.MOTORCYCLE },
                        lengthM = parseSize(length.text, 2.0..30.0).takeIf { type != VehicleType.MOTORCYCLE },
                        weightT = parseSize(weight.text, 0.3..60.0).takeIf { type != VehicleType.MOTORCYCLE },
                        axleLoadT = parseSize(axleLoad.text, 1.0..20.0).takeIf { heavy },
                        trailer = trailer && !heavy && type != VehicleType.MOTORCYCLE,
                        hazmat = hazmat && type == VehicleType.TRUCK,
                        tempo100 = tempo100 && (type == VehicleType.BUS || (trailer && !heavy)),
                    ),
                )
            },
            ButtonEmphasis.Primary,
        ),
        Modifier.fillMaxWidth(),
    )
    if (!isNew) {
        t.slots.actionButton(
            ActionButtonParams("Verwijderen", "trash", onDelete, ButtonEmphasis.Danger),
            Modifier.fillMaxWidth(),
        )
    }
}

internal val PLUG_ORDER =
    listOf(Connector.CCS2, Connector.TYPE2, Connector.CHADEMO, Connector.TESLA, Connector.TYPE1, Connector.CCS1)

internal val Connector.longLabel: String
    get() =
        when (this) {
            Connector.CCS2 -> "CCS snelladen"
            Connector.TYPE2 -> "Type 2 laadpaal"
            Connector.CHADEMO -> "CHAdeMO snelladen"
            Connector.TESLA -> "Tesla"
            Connector.TYPE1 -> "Type 1"
            Connector.CCS1 -> "CCS1"
        }
