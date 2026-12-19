package app.brumi.ui.menu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import app.brumi.core.map.IMAGERY_CREDITS
import app.brumi.core.model.VoiceDetail
import app.brumi.core.navigation.VoiceGuide
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Text
import app.brumi.ui.components.GroupTitle
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.StepperRow

@Composable
internal fun DeveloperPage(state: MenuUiState, actions: MenuActions) {
    val speed = state.simulationSpeed ?: return
    StepperRow(
        "Snelheid simulatie",
        "${speed.formatFactor()}×",
        onMinus = { actions.onSimulationSpeed(SIM_SPEEDS.lastOrNull { it < speed } ?: speed) },
        onPlus = { actions.onSimulationSpeed(SIM_SPEEDS.firstOrNull { it > speed } ?: speed) },
    )
    // A pretend electric car, to try charging stops without Android Auto.
    StepperRow(
        "Test-actieradius",
        if (state.testRangeKm == 0) "uit" else "${state.testRangeKm} km",
        onMinus = { actions.onTestRange(state.testRangeKm - 25) },
        onPlus = { actions.onTestRange(state.testRangeKm + 25) },
    )
    ListRow(
        title = "GPS-spoor (GPX) laden",
        subtitle =
            if (state.trackPoints > 0) {
                "${state.trackPoints} punten geladen: kies Spoor bij de route"
            } else {
                "Speelt een opgenomen rit af in plaats van GPS"
            },
        iconKey = "route",
        onClick = actions.onLoadTrack,
    )
}

@Composable
internal fun AboutPage(state: MenuUiState) {
    val t = BrumiTheme.current
    Text(
        "Brumi is een navigatie-app voor Nederland, België, Luxemburg en Duitsland, voor telefoon en Android Auto, " +
            "met live verkeer, snelheidslimieten, matrixborden en meldingen.",
        style = t.typography.body,
        color = t.colors.onPanel,
    )
    ListRow(title = "Versie", trailing = state.appVersion)

    GroupTitle("Privacy")
    Text(
        "Je ritten blijven op je telefoon. De server krijgt alleen wat nodig is voor verkeer, limieten en meldingen, " +
            "en bewaart geen ritgeschiedenis die naar jou te herleiden is.",
        style = t.typography.body,
        color = t.colors.onPanel,
    )

    GroupTitle("Bronnen")
    ABOUT_SOURCES.forEach { (title, what) ->
        Column {
            Text(title, style = t.typography.label, color = t.colors.onPanel)
            Text(what, style = t.typography.caption, color = t.colors.onPanel)
        }
    }
}

internal val ABOUT_SOURCES =
    listOf(
        "OpenStreetMap" to "Kaartgegevens, tankstations en snelheidslimieten · © OpenStreetMap-bijdragers (ODbL)",
        "OpenFreeMap" to "Kaarttegels",
        "Valhalla (FOSSGIS)" to "Routes",
        "Photon (Komoot)" to "Zoeken naar adressen en plaatsen",
        "NDW" to "Verkeer, files, matrixborden en laadpalen in Nederland",
        "Luchtfoto's" to IMAGERY_CREDITS.removePrefix("Luchtfoto's: "),
        "MapLibre" to "Kaartweergave",
    )

internal val SIM_SPEEDS = listOf(0.5f, 1f, 2f, 4f, 8f)

internal fun Float.formatFactor(): String = if (this % 1f == 0f) toInt().toString() else toString().replace('.', ',')

/** Kort, normaal or uitgebreid, each with sample prompts made by the voice guide itself. */
@Composable
internal fun VoicePage(state: MenuUiState, actions: MenuActions) {
    val t = BrumiTheme.current
    VoiceDetail.entries.forEach { d ->
        ListRow(
            title = d.label,
            subtitle = d.description,
            selected = d == state.voiceDetail,
            onClick = { actions.onVoiceDetail(d) },
            actionIcon = "volume",
            actionLabel = "Beluister ${d.label.lowercase()}",
            onAction = { actions.onPreviewVoice(d) },
        )
        Text(
            VoiceGuide.examples(d).joinToString("\n") { "“$it”" },
            style = t.typography.caption,
            color = t.colors.onPanelMuted,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
        )
    }
}
