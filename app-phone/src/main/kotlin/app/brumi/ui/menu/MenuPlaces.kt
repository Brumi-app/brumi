package app.brumi.ui.menu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import app.brumi.core.data.settings.MAX_MY_PLACES
import app.brumi.core.data.settings.MyPlace
import app.brumi.core.data.settings.PLACE_ICONS
import app.brumi.core.model.Place
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.ui.components.GroupTitle
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.ReorderableRows
import app.brumi.ui.components.TextInputRow
import java.util.UUID

/** My places in their order: tap to change, drag the handle to move, a button to add one (up to [MAX_MY_PLACES]). */
@Composable
internal fun PlacesPage(state: MenuUiState, actions: MenuActions, onEdit: (MyPlace) -> Unit) {
    val t = BrumiTheme.current
    Text(
        "Thuis, Werk en je eigen plaatsen. Ze staan bovenaan als je gaat zoeken, de meest gebruikte eerst. " +
            "Alleen op deze telefoon bewaard.",
        style = t.typography.body,
        color = t.colors.onPanel,
    )
    // Drag a row by its handle to move it; the others make room while it moves.
    ReorderableRows(
        items = state.myPlaces,
        key = { it.id },
        label = { it.name },
        onMove = { p, by -> actions.onMoveMyPlace(p.id, by) },
    ) { p, _, dragging ->
        ListRow(
            title = p.name.ifEmpty { "Plaats" },
            subtitle = p.place?.let { addressOf(it) } ?: "Nog geen adres",
            iconKey = p.icon,
            selected = dragging,
            onClick = { onEdit(p) },
            modifier = Modifier.weight(1f),
        )
    }
    if (state.myPlaces.size < MAX_MY_PLACES) {
        t.slots.actionButton(
            ActionButtonParams(
                "Plaats toevoegen",
                "pin_add",
                { onEdit(newMyPlace()) },
            ),
            Modifier.fillMaxWidth(),
        )
    } else {
        Text("Je hebt het maximum van $MAX_MY_PLACES plaatsen.", style = t.typography.caption, color = t.colors.onPanel)
    }
}

/** Name and icon (Thuis and Werk keep theirs), and the address, chosen in the search. */
@Composable
internal fun PlaceEditor(
    place: MyPlace,
    isNew: Boolean,
    onAddress: (MyPlace) -> Unit,
    onSave: (MyPlace) -> Unit,
    onDelete: () -> Unit,
) {
    val t = BrumiTheme.current
    val name = rememberTextFieldState(place.name)
    var icon by remember(place.id) { mutableStateOf(place.icon) }

    fun current() =
        place.copy(
            name =
                name.text
                    .toString()
                    .trim()
                    .ifEmpty { "Plaats" },
            icon = icon,
        )
    if (!place.fixed) {
        TextInputRow("Naam", name, placeholder = "Bijvoorbeeld: Sportschool")
        GroupTitle("Icoon")
        PLACE_ICONS.chunked(ICONS_PER_ROW).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    t.slots.actionButton(
                        ActionButtonParams(null, key, { icon = key }, contentDescription = key, selected = key == icon),
                        Modifier.weight(1f),
                    )
                }
                repeat(ICONS_PER_ROW - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    GroupTitle("Adres")
    ListRow(
        title = place.place?.name ?: "Nog geen adres",
        subtitle = place.place?.detail?.ifBlank { null },
        iconKey = "pin",
        trailing = if (place.place == null) "Kiezen ›" else "Wijzigen ›",
        onClick = { onAddress(current()) },
    )
    t.slots.actionButton(
        ActionButtonParams("Opslaan", "check", { onSave(current()) }, ButtonEmphasis.Primary),
        Modifier.fillMaxWidth(),
    )
    if (!isNew && (!place.fixed || place.place != null)) {
        t.slots.actionButton(
            ActionButtonParams(
                if (place.fixed) "Adres wissen" else "Verwijderen",
                "trash",
                onDelete,
                ButtonEmphasis.Danger,
            ),
            Modifier.fillMaxWidth(),
        )
    }
}

internal const val ICONS_PER_ROW = 5

internal fun addressOf(p: Place): String = listOf(p.name, p.detail).filter { it.isNotBlank() }.joinToString(", ")

/** An empty place for My places, with a fresh id. */
internal fun newMyPlace() = MyPlace(id = UUID.randomUUID().toString(), name = "", icon = "star")
