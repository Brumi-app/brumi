package app.brumi.ui.menu

import androidx.compose.runtime.Composable
import app.brumi.core.model.MapItem
import app.brumi.core.model.PoiKind
import app.brumi.ui.components.Explanation
import app.brumi.ui.components.GroupTitle
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.ToggleRow

/** Everything the driver can put on the map or take off it, on the phone and in the car alike. */
@Composable
internal fun MapPage(state: MenuUiState, actions: MenuActions) {
    Explanation("Kies wat je op de kaart ziet. Je route, je auto en je bestemming blijven altijd staan.")
    GroupTitle("Laden en tanken")
    ToggleRow("Laadpalen", state.showCharging, actions.onShowCharging)
    ToggleRow("Tankstations", state.showFuel, actions.onShowFuel)
    PlacesSample(state)

    GroupTitle("Andere plekken")
    PoiKind.entries.forEach { kind ->
        ToggleRow(kind.label, kind in state.mapPois, { on -> actions.onPoi(kind, on) })
    }
    Explanation(
        "Je ziet ze als je inzoomt, met hun naam als die bekend is en er ruimte voor is.",
        muted = true,
    )

    GroupTitle("Verkeer en meldingen")
    ToggleRow("Files en drukte", state.showTraffic, actions.onShowTraffic)
    Items(state, actions, MapItem.REPORTS, MapItem.CLOSURES, MapItem.MATRIX_SIGNS, MapItem.SPEED_LIMITS, MapItem.LANES)
    Explanation(
        "Dit gaat alleen over de kaart: waarschuwingen in beeld en geluid blijven. Per soort melding kies je dat " +
            "bij Waarschuwingen.",
        muted = true,
    )

    GroupTitle("Kaart zelf")
    Items(state, actions, MapItem.ROAD_NUMBERS, MapItem.ROAD_NAMES, MapItem.PLACE_NAMES, MapItem.ROAD_MARKINGS)
    Items(state, actions, MapItem.BUILDINGS)
    if (MapItem.BUILDINGS !in state.mapHidden) ToggleRow("Gebouwen in 3D", state.map3d, actions.onMap3d)
    Items(state, actions, MapItem.DECORATION)

    if (state.mapHidden.isNotEmpty() || !state.showTraffic) {
        ListRow(
            title = "Alles weer tonen",
            subtitle = "Zet alles terug wat je van de kaart hebt gehaald",
            onClick = {
                actions.onMapItems(MapItem.entries.toSet(), true)
                actions.onShowTraffic(true)
            },
        )
    }
}

@Composable
private fun Items(state: MenuUiState, actions: MenuActions, vararg items: MapItem) {
    items.forEach { item ->
        ToggleRow(item.label, item !in state.mapHidden, { on -> actions.onMapItems(setOf(item), on) })
    }
}
