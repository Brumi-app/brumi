package app.brumi.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.map.MapAnchor
import app.brumi.core.map.MapCamera
import app.brumi.core.map.PlaceholderScene
import app.brumi.core.map.ThemedMap
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.LaneGuide
import app.brumi.core.model.MapArea
import app.brumi.core.model.MapMark
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.ReportType
import app.brumi.core.model.SoundMode
import app.brumi.core.model.ToastMessage
import app.brumi.core.navigation.DemoNavigation
import app.brumi.core.navigation.NavigationUiState
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Edge
import app.brumi.core.theme.components.SlideIn
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.NavigationHudActions
import app.brumi.core.theme.slots.NavigationHudParams
import app.brumi.ui.components.PlaceDetailsPage
import app.brumi.ui.components.isLandscape
import kotlinx.coroutines.delay

/** Screen-only state on top of the navigation state: overlays and toasts. */
data class NavigationScreenState(
    val nav: NavigationUiState,
    val sound: SoundMode,
    val showTraffic: Boolean,
    val reportOpen: Boolean = false,
    val toast: ToastMessage? = null,
    val showDemoControls: Boolean = false,
    /** Real map camera; null shows the placeholder map with the demo scenes. */
    val camera: MapCamera? = null,
    val routePoints: List<GeoPoint> = emptyList(),
    /** The lanes of the junction ahead, drawn on the map while lane guidance shows. */
    val laneGuide: LaneGuide? = null,
    /** The other route on offer, drawn beside the route while the advice is shown. */
    val rerouteLine: List<GeoPoint> = emptyList(),
    /** In or near Germany: no speed cameras or police, shown or reported (StVO § 23 lid 1c). */
    val enforcementRestricted: Boolean = false,
    /** Open route overview (from tapping the arrival time), or null. */
    val overview: RouteOverview? = null,
    /** Live traffic around the car as GeoJSON for the map layer. */
    val trafficGeoJson: String? = null,
    /** No action needed soon: the instruction is folded small next to the speed. */
    val instructionCollapsed: Boolean = false,
    /** Just reported: the sheet shows subtypes, undo and a countdown. */
    val reportDone: ReportDone? = null,
    /** Reports and gantries ahead, drawn on the map at their place. */
    val mapMarks: List<MapMark> = emptyList(),
    /** The report sheet closes by itself; off in screenshot tests. */
    val autoClose: Boolean = true,
    /** A charging location or fuel station tapped on the map. */
    val selectedPlace: MapPlace? = null,
    /** The vehicle driven charges: chargers are offered near the destination as well as parking. */
    val charges: Boolean = false,
)

private const val SOUND_HINT_MS = 2_000L

/** From this distance to the destination, parking (and chargers) around it are offered. */
const val NEAR_DESTINATION_METERS = 2_000

data class NavigationActions(
    val onReport: () -> Unit = {},
    val onReportType: (ReportType) -> Unit = {},
    val onCloseReport: () -> Unit = {},
    val onToggleSound: () -> Unit = {},
    val onLocate: () -> Unit = {},
    val onMapMoved: () -> Unit = {},
    val onOpenMenu: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onEta: () -> Unit = {},
    val onAddStop: (() -> Unit)? = null,
    /** Parking or chargers around the destination. */
    val onNearDestination: ((PlaceCategory) -> Unit)? = null,
    val onToggleInstruction: () -> Unit = {},
    val onCloseOverview: () -> Unit = {},
    val onAcceptReroute: () -> Unit = {},
    val onDismissReroute: () -> Unit = {},
    val onUndoToast: () -> Unit = {},
    val onToastSecondary: () -> Unit = {},
    val reportDone: ReportDoneActions = ReportDoneActions(),
    val onNextDemoStep: () -> Unit = {},
    val onMapArea: (MapArea) -> Unit = {},
    val onPlaceClick: (MapPlace?) -> Unit = {},
    /** Adds the tapped place as a stop on the way. */
    val onAddStopAt: (Place) -> Unit = {},
)

/** Plays the fixed demo states. The real navigation engine replaces this in phase 5. */
@Composable
fun NavigationRoute(
    destination: String,
    sound: SoundMode,
    showTraffic: Boolean,
    showDemoControls: Boolean,
    onToggleSound: () -> Unit,
    onOpenMenu: () -> Unit,
    onStop: () -> Unit,
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var reportOpen by rememberSaveable { mutableStateOf(false) }
    var rerouteDismissed by rememberSaveable { mutableStateOf(false) }
    var toast by remember { mutableStateOf<ToastMessage?>(ToastMessage("Route naar $destination gestart")) }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(3_500)
            toast = null
        }
    }
    val base = DemoNavigation.steps[step].copy(destinationName = destination)
    val nav = if (rerouteDismissed) base.copy(reroute = null) else base
    NavigationScreen(
        state =
            NavigationScreenState(
                nav = nav,
                sound = sound,
                showTraffic = showTraffic,
                reportOpen = reportOpen,
                toast = toast,
                showDemoControls = showDemoControls,
            ),
        actions =
            NavigationActions(
                onReport = { reportOpen = true },
                onReportType = { type ->
                    reportOpen = false
                    toast = ToastMessage("${type.label} gemeld. Bedankt!", undoLabel = "Ongedaan maken")
                },
                onCloseReport = { reportOpen = false },
                onToggleSound = onToggleSound,
                onLocate = { toast = ToastMessage("Kaart gecentreerd") },
                onOpenMenu = onOpenMenu,
                onStop = onStop,
                onEta = { toast = ToastMessage("Het route-overzicht werkt tijdens een echte rit") },
                onAcceptReroute = {
                    rerouteDismissed = true
                    toast = ToastMessage("Snellere route gekozen")
                },
                onDismissReroute = { rerouteDismissed = true },
                onUndoToast = { toast = ToastMessage("Melding ingetrokken") },
                onNextDemoStep = {
                    step = (step + 1) % DemoNavigation.steps.size
                    rerouteDismissed = false
                },
            ),
    )
}

@Composable
fun NavigationScreen(state: NavigationScreenState, actions: NavigationActions) {
    val t = BrumiTheme.current
    val nav = state.nav
    // After a tap on the sound button its new mode shows beside it for a moment.
    var soundHint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(soundHint) {
        if (soundHint != null) {
            delay(SOUND_HINT_MS)
            soundHint = null
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = isLandscape
        val hazard = nav.hazardAhead?.takeUnless { state.enforcementRestricted && it.type.isEnforcement }
        ThemedMap(
            Modifier.fillMaxSize(),
            camera = state.camera,
            route = state.routePoints,
            lanes = state.laneGuide,
            alternatives =
                if (nav.reroute != null &&
                    state.rerouteLine.size > 1
                ) {
                    listOf(state.rerouteLine)
                } else {
                    emptyList()
                },
            anchor =
                when {
                    state.overview != null -> MapAnchor(0.5f, 0.3f)
                    landscape -> MapAnchor(0.66f, 0.7f)
                    // A bigger block at the bottom (lanes, reroute advice, a message): move the car up so it stays visible.
                    nav.lanes.isNotEmpty() || nav.reroute != null || state.toast != null -> MapAnchor(0.5f, 0.52f)
                    // Well above the speed sign and the folded instruction, which some themes put side by side.
                    else -> MapAnchor(0.5f, 0.6f)
                },
            showVehicle = state.overview == null,
            onUserMovedMap = actions.onMapMoved,
            placeholderScene = if (nav.onMotorway) PlaceholderScene.Motorway else PlaceholderScene.City,
            placeholderRoute = true,
            showTraffic = state.showTraffic,
            hazard = hazard,
            traffic = state.trafficGeoJson,
            marks = state.mapMarks,
            onVisibleArea = actions.onMapArea,
            onPlaceClick = actions.onPlaceClick,
        )
        val near = nav.eta.remainingMeters in 1..NEAR_DESTINATION_METERS
        t.slots.navigationHud(
            NavigationHudParams(
                instruction = nav.instruction,
                hazard = hazard,
                speed = nav.speed,
                eta = nav.eta,
                progress = nav.progress,
                lanes = nav.lanes,
                matrixBoard = nav.matrixBoard,
                sectionCheck = nav.sectionCheck,
                instructionCollapsed = state.instructionCollapsed && nav.lanes.isEmpty(),
                reroute = nav.reroute,
                toast = state.toast,
                sound = state.sound,
                soundHint = soundHint,
                landscape = landscape,
                currentRoad = nav.currentRoad,
                actions =
                    NavigationHudActions(
                        onReport = actions.onReport,
                        onToggleSound = {
                            soundHint = state.sound.next().label
                            actions.onToggleSound()
                        },
                        onLocate = actions.onLocate,
                        onMenu = actions.onOpenMenu,
                        onStop = actions.onStop,
                        onEta = actions.onEta,
                        onAddStop = actions.onAddStop,
                        onFindParking =
                            actions.onNearDestination
                                ?.takeIf { near }
                                ?.let { find -> { find(PlaceCategory.PARKING) } },
                        onFindCharging =
                            actions.onNearDestination
                                ?.takeIf { near && state.charges }
                                ?.let { find -> { find(PlaceCategory.CHARGING) } },
                        onToggleInstruction = actions.onToggleInstruction,
                        onAcceptReroute = actions.onAcceptReroute,
                        onDismissReroute = actions.onDismissReroute,
                        onUndoToast = actions.onUndoToast,
                        onToastSecondary = actions.onToastSecondary,
                    ),
                debugContent =
                    if (state.showDemoControls) {
                        { DemoStepButton(nav.demoLabel, actions.onNextDemoStep) }
                    } else {
                        null
                    },
            ),
            Modifier.fillMaxSize(),
        )

        val reporting = state.reportOpen || state.reportDone != null
        AnimatedVisibility(reporting, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(t.colors.scrim).clickable(onClick = actions.onCloseReport))
        }
        SlideIn(reporting, Edge.BOTTOM, Modifier.align(Alignment.BottomCenter)) {
            ReportSheet(
                types = ReportType.reportable.filterNot { state.enforcementRestricted && it.isEnforcement },
                onReport = actions.onReportType,
                onClose = actions.onCloseReport,
                done = state.reportDone,
                doneActions = actions.reportDone,
                autoClose = state.autoClose,
                modifier =
                    Modifier
                        .then(if (landscape) Modifier.width(560.dp) else Modifier.fillMaxWidth()),
            )
        }
        SlideIn(state.selectedPlace, Edge.BOTTOM) { place ->
            PlaceDetailsPage(
                place,
                state.camera?.let { it.vehicle ?: it.target },
                "Als tussenstop",
                onPrimary = {
                    actions.onPlaceClick(null)
                    actions.onAddStopAt(it)
                },
                onClose = { actions.onPlaceClick(null) },
            )
        }
        AnimatedVisibility(state.overview != null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(t.colors.scrim).clickable(onClick = actions.onCloseOverview))
        }
        SlideIn(state.overview, Edge.BOTTOM, Modifier.align(Alignment.BottomCenter)) { overview ->
            RouteOverviewSheet(
                overview = overview,
                onClose = actions.onCloseOverview,
                modifier =
                    Modifier
                        .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * OVERVIEW_HEIGHT)
                        .then(if (landscape) Modifier.width(560.dp) else Modifier.fillMaxWidth()),
            )
        }
    }
}

/** The overview sheet leaves the top part of the map (with the whole route) visible. */
private const val OVERVIEW_HEIGHT = 0.58f

/** Debug builds only: steps through the demo states. */
@Composable
private fun DemoStepButton(label: String?, onClick: () -> Unit) {
    val t = BrumiTheme.current
    Text(
        "Demo: ${label.orEmpty()} · volgende stap",
        style = t.typography.caption,
        color = t.colors.onPanel,
        modifier =
            Modifier
                .themedSurface(shape = t.shapes.controlShape, withEffect = false)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

/** Shown until the first position is known. */
@Composable
internal fun LoadingNavigation(error: String?, onStop: () -> Unit) {
    val t = BrumiTheme.current
    Box(Modifier.fillMaxSize().background(t.colors.background), contentAlignment = Alignment.Center) {
        Text(
            error ?: "Wachten op je locatie…",
            style = t.typography.title,
            color = t.colors.onPanel,
            modifier =
                Modifier
                    .themedSurface()
                    .clickable(role = Role.Button, onClick = onStop)
                    .padding(20.dp),
        )
    }
}
