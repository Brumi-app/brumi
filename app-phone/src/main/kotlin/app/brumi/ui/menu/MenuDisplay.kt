package app.brumi.ui.menu

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.brumi.core.map.MapSample
import app.brumi.core.map.PlaceholderMap
import app.brumi.core.map.PlaceholderScene
import app.brumi.core.model.DayNightMode
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Hazard
import app.brumi.core.model.Instruction
import app.brumi.core.model.Lane
import app.brumi.core.model.LaneDirection
import app.brumi.core.model.Maneuver
import app.brumi.core.model.MapPlace
import app.brumi.core.model.PlaceKind
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.ThemeSpec
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.InstructionParams
import app.brumi.core.theme.slots.LaneGuidanceParams
import app.brumi.core.theme.slots.MapPlaceParams
import app.brumi.core.theme.slots.VehicleParams
import app.brumi.ui.components.Explanation
import app.brumi.ui.components.GroupTitle
import app.brumi.ui.components.ToggleRow

@Composable
internal fun DisplayPage(state: MenuUiState, actions: MenuActions) {
    val t = BrumiTheme.current
    GroupTitle("Dag en nacht")
    DayNightMode.entries.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { mode ->
                t.slots.actionButton(
                    ActionButtonParams(
                        mode.short,
                        null,
                        { actions.onDayNight(mode) },
                        contentDescription = mode.label,
                        selected = mode == state.dayNightMode,
                    ),
                    Modifier.weight(1f),
                )
            }
        }
    }

    ToggleRow("Scherm feller bij een instructie", state.brightInstructions, actions.onBrightInstructions)
    GroupTitle("Thema")
    ToggleRow("App-icoon in de stijl van het thema", state.themedAppIcon, actions.onThemedAppIcon)
    Explanation("Het icoon verandert zodra je de app verlaat, niet tijdens een rit.", muted = true)
    state.themes.groupBy { it.group }.forEach { (group, themes) ->
        Text(t.typography.transform(group), style = t.typography.caption, color = t.colors.onPanel)
        themes.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { spec ->
                    ThemeTile(
                        spec = spec,
                        selected = spec.id == state.selectedThemeId,
                        isNight = t.isNight,
                        onClick = { actions.onTheme(spec.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** Small live preview of a theme: its own map colours, vehicle and a panel, drawn by that theme itself. */
@Composable
internal fun ThemeTile(spec: ThemeSpec, selected: Boolean, isNight: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val outer = BrumiTheme.current
    Column(
        modifier
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val frame = if (selected) Modifier.border(3.dp, outer.colors.accent, outer.shapes.controlShape) else Modifier
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.3f)
                .then(frame)
                .padding(3.dp)
                .clip(outer.shapes.controlShape),
        ) {
            BrumiTheme(spec, isNight) {
                val inner = BrumiTheme.current
                PlaceholderMap(Modifier.fillMaxSize(), PlaceholderScene.City, showRoute = true, zoom = 1.6f)
                inner.slots.vehicle(VehicleParams(size = 26.dp), Modifier.align(Alignment.Center))
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .themedSurface(shape = inner.shapes.badgeShape, withEffect = false)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text("Aa", style = inner.typography.caption, color = inner.colors.onPanel)
                }
            }
        }
        Text(spec.name, style = outer.typography.caption, color = outer.colors.onPanel, maxLines = 2)
    }
}

/** What lane guidance adds: the instruction as the trip shows it, with the lanes below it when it is on. */
@Composable
internal fun LanesSample(on: Boolean) {
    val t = BrumiTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        t.slots.instructionBanner(InstructionParams(SAMPLE_TURN), Modifier.fillMaxWidth())
        if (on) t.slots.laneGuidance(LaneGuidanceParams(SAMPLE_LANES), Modifier)
        Explanation(
            if (on) "Zo zie je bij een afslag welke rijstroken je kunt nemen." else "Zonder rijstroken bij de afslag.",
            muted = true,
        )
    }
}

/** An exit with what follows it, as on the road: the banner shows the next step under it, in every theme. */
internal val SAMPLE_TURN =
    Instruction(
        Maneuver.SLIGHT_RIGHT,
        600,
        "A12",
        towards = "Utrecht",
        thenManeuver = Maneuver.RIGHT,
        thenRoad = "N228",
        thenDistanceMeters = 400,
        exitNumber = "16",
    )

internal val SAMPLE_LANES =
    listOf(
        Lane(listOf(LaneDirection.THROUGH), recommended = false),
        Lane(listOf(LaneDirection.THROUGH), recommended = false),
        Lane(listOf(LaneDirection.THROUGH, LaneDirection.SLIGHT_RIGHT), recommended = true),
        Lane(listOf(LaneDirection.SLIGHT_RIGHT), recommended = true),
    )

/** The charging locations and fuel stations the switches put on the map, as the map draws them zoomed in. */
@Composable
internal fun PlacesSample(state: MenuUiState) {
    val places =
        listOfNotNull(
            SAMPLE_CHARGER.takeIf { state.showCharging },
            SAMPLE_FUEL.takeIf { state.showFuel },
        )
    MapPreview(
        if (places.isEmpty()) {
            "Geen laadpalen of tankstations op de kaart."
        } else {
            "Zo staan ze op de kaart als je inzoomt: vrije plekken, vermogen en prijs, en dichtbij de beheerder of het merk."
        },
        places = places.map { MapPlaceParams(it, expanded = true, count = true) },
    )
}

/** A small piece of map in the theme with [hazard] or [places] on it, and what it shows in words. */
@Composable
internal fun MapPreview(
    caption: String,
    hazard: Hazard? = null,
    places: List<MapPlaceParams> = emptyList(),
    stretch: Boolean = false,
    end: Hazard? = null,
) {
    val t = BrumiTheme.current
    GroupTitle("Voorbeeld")
    MapSample(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(t.shapes.controlShape),
        hazard = hazard,
        places = places,
        stretch = stretch,
        end = end,
    )
    Explanation(
        caption,
        muted = true,
        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
    )
}

internal val SAMPLE_CHARGER =
    MapPlace(
        id = "sample-charger",
        kind = PlaceKind.CHARGING,
        point = GeoPoint(0.0, 0.0),
        name = "Fastned",
        available = 3,
        total = 8,
        maxKw = 300,
        pricePerKwh = 0.59,
    )

internal val SAMPLE_FUEL =
    MapPlace(id = "sample-fuel", kind = PlaceKind.FUEL, point = GeoPoint(0.0, 0.0), name = "Shell")
