package app.brumi.ui.menu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.selected
import app.brumi.core.model.Hazard
import app.brumi.core.model.ReportType
import app.brumi.core.model.WarningPref
import app.brumi.core.model.WarningSound
import app.brumi.core.navigation.RoadAhead
import app.brumi.core.theme.BrumiTheme
import app.brumi.ui.components.Explanation
import app.brumi.ui.components.GroupTitle
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.ToggleRow

/** Every kind of warning, with what the driver chose for it; tap one to change it. */
@Composable
internal fun WarningKinds(
    state: MenuUiState,
    actions: MenuActions,
    onOpen: (ReportType) -> Unit,
) {
    val t = BrumiTheme.current
    GroupTitle("Per soort")
    Explanation(
        "Kies per soort of je hem op de kaart ziet en wat je hoort. Zo hou je alleen over wat jij belangrijk vindt.",
    )
    WARNING_ORDER.forEach { type ->
        val pref = state.warnings[type]
        ListRow(
            title = type.fullName,
            subtitle = warningSummary(pref),
            trailing = "›",
            onClick = { onOpen(type) },
            // Hear what this kind sounds like now, without opening it.
            actionIcon = "volume".takeIf { pref.sound != WarningSound.NONE },
            actionLabel = "Beluister ${type.fullName.lowercase()}",
            onAction = { actions.onPreviewWarning(type, pref.sound) }.takeIf { pref.sound != WarningSound.NONE },
        )
    }
}

/** On the map or not, and no sound, a tone, or a tone with a spoken line, for one kind of warning. */
@Composable
internal fun WarningPage(type: ReportType, state: MenuUiState, actions: MenuActions) {
    val t = BrumiTheme.current
    val pref = state.warnings[type]
    GroupTitle(type.fullName)
    ToggleRow(
        "Op de kaart tonen",
        pref.onMap,
        { on -> actions.onWarnings(state.warnings.with(type, pref.copy(onMap = on))) },
    )
    MapPreview(
        if (pref.onMap) "Zo staat het op de kaart." else "Niet op de kaart.",
        hazard = if (pref.onMap) sampleHazard(type) else null,
        stretch = pref.onMap && (type in RoadAhead.STRETCH_TYPES || type == ReportType.AVERAGE_SPEED_CHECK),
        end =
            Hazard(type, RoadAhead.SECTION_END, 0).takeIf {
                pref.onMap && type == ReportType.AVERAGE_SPEED_CHECK
            },
    )
    GroupTitle("Wat je hoort")
    // Every choice with a sound can be heard before choosing it, with the speaker at the end of its row.
    WarningSound.entries.forEach { sound ->
        val audible = sound != WarningSound.NONE
        ListRow(
            title = sound.label,
            subtitle = sound.description,
            selected = sound == pref.sound,
            onClick = { actions.onWarnings(state.warnings.with(type, pref.copy(sound = sound))) },
            actionIcon = "volume".takeIf { audible },
            actionLabel = "Beluister ${sound.label.lowercase()}".takeIf { audible },
            onAction = { actions.onPreviewWarning(type, sound) }.takeIf { audible },
        )
    }
    // The end of a section follows the same choice: a closing tone, the average spoken, and a summary in view.
    if (type == ReportType.AVERAGE_SPEED_CHECK && pref.sound != WarningSound.NONE) {
        GroupTitle("Aan het einde")
        ListRow(
            title = "Einde trajectcontrole",
            subtitle =
                if (pref.sound == WarningSound.SPOKEN) {
                    "Een toon, je gemiddelde snelheid gesproken en in beeld"
                } else {
                    "Een toon en je gemiddelde snelheid in beeld"
                },
            actionIcon = "volume",
            actionLabel = "Beluister het einde",
            onAction = { actions.onPreviewSectionEnd(pref.sound) },
        )
    }
    if (type.isEnforcement) {
        Explanation(
            "In Duitsland toont Brumi geen flitsers en controles, wat je hier ook kiest.",
        )
    }
}

/** The switch for the tone when driving too fast, with a speaker to hear it first. */
@Composable
internal fun SpeedingRow(state: MenuUiState, actions: MenuActions) {
    ToggleRow(
        "Geluid bij te hard rijden",
        state.speedWarningSound,
        actions.onSpeedWarningSound,
        actionIcon = "volume",
        actionLabel = "Beluister de toon",
        onAction = actions.onPreviewSpeeding,
    )
}

/**
 * A warning of [type] with the text the map gives it: a jam its delay (as RoadAhead), roadworks and closures the
 * description from NDW with how long they last, a driver's report its kind.
 */
internal fun sampleHazard(type: ReportType) =
    when (type) {
        ReportType.TRAFFIC_JAM -> Hazard(type, "Vertraging +8 min", 0)
        ReportType.ROADWORK ->
            Hazard(type, RoadAhead.eventLabel(type, "Werkzaamheden", 1_200.0), 0, until = "tot vr 18:00")
        ReportType.AVERAGE_SPEED_CHECK -> Hazard(type, "${type.fullName} · 4,2 km", 0)
        ReportType.ROAD_CLOSED ->
            Hazard(type, RoadAhead.eventLabel(type, "Weg dicht", 800.0), 0, until = "tot morgen 06:00")
        else -> Hazard(type, type.fullName, 0)
    }

internal fun warningSummary(pref: WarningPref): String =
    listOf(if (pref.onMap) "Op de kaart" else "Niet op de kaart", pref.sound.label.lowercase()).joinToString(" · ")

internal val WARNING_ORDER =
    listOf(
        ReportType.SPEED_CAMERA,
        ReportType.AVERAGE_SPEED_CHECK,
        ReportType.POLICE,
        ReportType.TRAFFIC_JAM,
        ReportType.ACCIDENT,
        ReportType.ROAD_CLOSED,
        ReportType.ROADWORK,
        ReportType.HAZARD,
        ReportType.STOPPED_VEHICLE,
        ReportType.BREAKDOWN,
        ReportType.BAD_ROAD,
    )
