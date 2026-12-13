package app.brumi.ui.menu

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.brumi.BuildConfig
import app.brumi.core.data.routing.RoutePreference
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.data.settings.AppSettings
import app.brumi.core.data.settings.MAX_MY_PLACES
import app.brumi.core.data.settings.MyPlace
import app.brumi.core.data.settings.PLACE_ICONS
import app.brumi.core.data.settings.SavedPlace
import app.brumi.core.map.IMAGERY_CREDITS
import app.brumi.core.map.MapSample
import app.brumi.core.map.PlaceholderMap
import app.brumi.core.map.PlaceholderScene
import app.brumi.core.model.Connector
import app.brumi.core.model.DayNightMode
import app.brumi.core.model.Drive
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Hazard
import app.brumi.core.model.Instruction
import app.brumi.core.model.Lane
import app.brumi.core.model.LaneDirection
import app.brumi.core.model.Maneuver
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.PlaceKind
import app.brumi.core.model.ReportType
import app.brumi.core.model.Vehicle
import app.brumi.core.model.VehicleType
import app.brumi.core.model.VoiceDetail
import app.brumi.core.model.WarningPref
import app.brumi.core.model.WarningPrefs
import app.brumi.core.model.WarningSound
import app.brumi.core.model.formatSize
import app.brumi.core.model.parseSize
import app.brumi.core.navigation.RoadAhead
import app.brumi.core.navigation.VoiceGuide
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.ThemeSpec
import app.brumi.core.theme.components.Motion
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.core.theme.slots.InstructionParams
import app.brumi.core.theme.slots.LaneGuidanceParams
import app.brumi.core.theme.slots.MapPlaceParams
import app.brumi.core.theme.slots.VehicleParams
import app.brumi.ui.AppViewModel
import app.brumi.ui.components.BACK_BUTTON
import app.brumi.ui.components.Explanation
import app.brumi.ui.components.GroupTitle
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.SectionTitle
import app.brumi.ui.components.StepperRow
import app.brumi.ui.components.TextInputRow
import app.brumi.ui.components.ThemedBackground
import app.brumi.ui.components.ToggleRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.math.roundToInt

data class MenuUiState(
    val themes: List<ThemeSpec>,
    val selectedThemeId: String,
    val dayNightMode: DayNightMode,
    val spokenInstructions: Boolean,
    val avoidMotorways: Boolean,
    val askReportConfirmation: Boolean,
    val navigating: Boolean,
    val avoidTolls: Boolean = false,
    val avoidFerries: Boolean = false,
    val avoidEnforcement: Boolean = false,
    val home: Place? = null,
    val work: Place? = null,
    val speedMarginKmh: Int = 2,
    val speedWarningSound: Boolean = true,
    val showCharging: Boolean = false,
    val showFuel: Boolean = false,
    /** Shown in debug builds only. */
    val simulationSpeed: Float? = null,
    val trackPoints: Int = 0,
    val testRangeKm: Int = 0,
    val stops: List<Place> = emptyList(),
    val appVersion: String = "",
    val vehicles: List<Vehicle> = emptyList(),
    val activeVehicleId: String? = null,
    /** Thuis, Werk and the driver's own places, in the driver's order. */
    val myPlaces: List<MyPlace> = emptyList(),
    val routePreference: RoutePreference = RoutePreference.FASTEST,
    val voiceDetail: VoiceDetail = VoiceDetail.NORMAL,
    val laneGuidance: Boolean = true,
    val warnings: WarningPrefs = WarningPrefs(),
)

data class MenuActions(
    /** Plays the sample prompts of a level of spoken instructions. */
    val onPreviewVoice: (VoiceDetail) -> Unit = { _ -> },
    /** Plays what a kind of warning sounds like with the chosen sound. */
    val onPreviewWarning: (ReportType, WarningSound) -> Unit = { _, _ -> },
    val onTheme: (String) -> Unit = {},
    val onDayNight: (DayNightMode) -> Unit = {},
    val onSpoken: (Boolean) -> Unit = {},
    val onAvoidMotorways: (Boolean) -> Unit = {},
    val onAskReportConfirmation: (Boolean) -> Unit = {},
    val onStopNavigation: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onAvoidTolls: (Boolean) -> Unit = {},
    val onShowCharging: (Boolean) -> Unit = {},
    val onShowFuel: (Boolean) -> Unit = {},
    val onAvoidFerries: (Boolean) -> Unit = {},
    val onAvoidEnforcement: (Boolean) -> Unit = {},
    val onEditSaved: (SavedPlace) -> Unit = {},
    val onSpeedMargin: (Int) -> Unit = {},
    val onSpeedWarningSound: (Boolean) -> Unit = {},
    val onPreviewSpeeding: () -> Unit = {},
    val onPreviewSectionEnd: (WarningSound) -> Unit = {},
    val onSimulationSpeed: (Float) -> Unit = {},
    val onTestRange: (Int) -> Unit = {},
    val onLoadTrack: () -> Unit = {},
    val onAddStop: () -> Unit = {},
    val onNearDestination: (PlaceCategory) -> Unit = {},
    /** Takes one stop off the trip; the route is planned again without it. */
    val onRemoveStop: (Place) -> Unit = {},
    val onSelectVehicle: (String?) -> Unit = {},
    val onSaveVehicle: (Vehicle) -> Unit = {},
    val onRemoveVehicle: (String) -> Unit = {},
    val onRoutePreference: (RoutePreference) -> Unit = {},
    val onVoiceDetail: (VoiceDetail) -> Unit = {},
    val onLaneGuidance: (Boolean) -> Unit = {},
    val onWarnings: (WarningPrefs) -> Unit = {},
    val onSaveMyPlace: (MyPlace) -> Unit = {},
    val onRemoveMyPlace: (String) -> Unit = {},
    val onMoveMyPlace: (String, Int) -> Unit = { _, _ -> },
    /** Stores the place as it is and opens the search for its address. */
    val onMyPlaceAddress: (MyPlace) -> Unit = {},
)

@Composable
fun MenuRoute(
    themes: List<ThemeSpec>,
    settings: AppSettings,
    navigating: Boolean,
    appViewModel: AppViewModel,
    addPlace: Boolean = false,
    onClose: () -> Unit,
    onStopNavigation: () -> Unit,
    onEditSaved: (SavedPlace) -> Unit,
    showDeveloper: Boolean,
    onAddStop: () -> Unit = {},
    onNearDestination: (PlaceCategory) -> Unit = {},
    onMyPlaceAddress: (String) -> Unit = {},
) {
    val stops by appViewModel.stops.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val trackPoints by appViewModel.trackPoints.collectAsStateWithLifecycle()
    val pickTrack =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri ?: return@rememberLauncherForActivityResult
            context.contentResolver
                .openInputStream(uri)
                ?.bufferedReader()
                ?.use { it.readText() }
                ?.let(appViewModel::loadTrack)
        }
    MenuScreen(
        addPlace = addPlace,
        state =
            MenuUiState(
                themes = themes,
                selectedThemeId = BrumiTheme.current.spec.id,
                dayNightMode = settings.dayNightMode,
                spokenInstructions = settings.spokenInstructions,
                avoidMotorways = settings.avoidMotorways,
                askReportConfirmation = settings.askReportConfirmation,
                navigating = navigating,
                avoidTolls = settings.avoidTolls,
                avoidFerries = settings.avoidFerries,
                avoidEnforcement = settings.avoidEnforcement,
                home = settings.home,
                work = settings.work,
                speedMarginKmh = settings.speedMarginKmh,
                speedWarningSound = settings.speedWarningSound,
                showCharging = settings.showCharging,
                showFuel = settings.showFuel,
                simulationSpeed = settings.simulationSpeed.takeIf { showDeveloper },
                testRangeKm = settings.testRangeKm,
                trackPoints = trackPoints,
                stops = stops,
                appVersion = BuildConfig.VERSION_NAME,
                vehicles = settings.vehicles,
                activeVehicleId = settings.activeVehicleId,
                myPlaces = settings.myPlaces,
                routePreference = settings.routePreference,
                voiceDetail = settings.voiceDetail,
                laneGuidance = settings.laneGuidance,
                warnings = settings.warnings,
            ),
        actions =
            MenuActions(
                onTheme = appViewModel::setTheme,
                onDayNight = appViewModel::setDayNightMode,
                onSpoken = appViewModel::setSpokenInstructions,
                onAvoidMotorways = appViewModel::setAvoidMotorways,
                onAskReportConfirmation = appViewModel::setAskReportConfirmation,
                onStopNavigation = onStopNavigation,
                onClose = onClose,
                onAvoidTolls = appViewModel::setAvoidTolls,
                onShowCharging = appViewModel::setShowCharging,
                onShowFuel = appViewModel::setShowFuel,
                onAvoidFerries = appViewModel::setAvoidFerries,
                onAvoidEnforcement = appViewModel::setAvoidEnforcement,
                onEditSaved = onEditSaved,
                onSpeedMargin = appViewModel::setSpeedMargin,
                onSpeedWarningSound = appViewModel::setSpeedWarningSound,
                onPreviewSpeeding = appViewModel::previewSpeeding,
                onPreviewSectionEnd = appViewModel::previewSectionEnd,
                onSimulationSpeed = appViewModel::setSimulationSpeed,
                onTestRange = appViewModel::setTestRangeKm,
                onAddStop = onAddStop,
                onNearDestination = onNearDestination,
                onSelectVehicle = appViewModel::setActiveVehicle,
                onSaveVehicle = appViewModel::saveVehicle,
                onRemoveVehicle = appViewModel::removeVehicle,
                onRoutePreference = appViewModel::setRoutePreference,
                onVoiceDetail = appViewModel::setVoiceDetail,
                onPreviewVoice = appViewModel::previewVoice,
                onPreviewWarning = appViewModel::previewWarning,
                onLaneGuidance = appViewModel::setLaneGuidance,
                onWarnings = appViewModel::setWarnings,
                onSaveMyPlace = appViewModel::saveMyPlace,
                onRemoveMyPlace = appViewModel::removeMyPlace,
                onMoveMyPlace = appViewModel::moveMyPlace,
                onMyPlaceAddress = {
                    appViewModel.saveMyPlace(it)
                    onMyPlaceAddress(it.id)
                },
                onRemoveStop = appViewModel::removeStop,
                onLoadTrack = {
                    pickTrack.launch(
                        arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*"),
                    )
                },
            ),
    )
}

/** The menu's pages: a short main page, and one page per group of settings. */
enum class MenuPage(val title: String) {
    MAIN("Menu"),
    DISPLAY("Weergave"),
    ROUTE("Route"),
    MAP("Kaart"),
    WARNINGS("Waarschuwingen"),
    DEVELOPER("Ontwikkelaar"),
    ABOUT("Over Brumi"),
    VEHICLES("Voertuigen"),
    VEHICLE("Voertuig"),
    PLACES("Mijn plaatsen"),
    PLACE("Plaats"),
    VOICE("Gesproken instructies"),
    WARNING("Waarschuwing"),
    ;

    /** Where back goes. */
    val parent: MenuPage
        get() =
            when (this) {
                VEHICLE -> VEHICLES
                PLACE -> PLACES
                WARNING -> WARNINGS
                else -> MAIN
            }

    /** How deep the page is: deeper pages slide in from the right. */
    val depth: Int get() = if (this == MAIN) 0 else parent.depth + 1
}

private const val AVOID_ENFORCEMENT_TEXT =
    "Brumi rijdt om flitsers, politiecontroles en trajectcontroles heen, hoe ver dat ook omrijden is. " +
        "Alleen als er geen weg omheen is, blijft de route zoals hij is. " +
        "In Duitsland niet: daar gebruikt Brumi geen flitsers en controles."

/** How long returning to a page waits for it to be laid out before scrolling back. */
private const val RESTORE_WAIT_MS = 1_000L

@Composable
fun MenuScreen(
    state: MenuUiState,
    actions: MenuActions,
    initialPage: MenuPage = MenuPage.MAIN,
    /** The kind of warning on the warning page, when it opens there. */
    initialWarning: ReportType = ReportType.SPEED_CAMERA,
    /** Open the editor for a new place in My places; back leads to the list of places. */
    addPlace: Boolean = false,
) {
    val t = BrumiTheme.current
    var page by rememberSaveable { mutableStateOf(if (addPlace) MenuPage.PLACE else initialPage) }
    // The vehicle being edited; a new one has an id that is not in the list yet.
    var editing by remember { mutableStateOf(state.vehicles.firstOrNull()) }
    // The place being edited, by id so it survives choosing its address in the search; a new one is a draft until
    // it is saved.
    val newPlace = remember { if (addPlace) newMyPlace() else null }
    var placeId by rememberSaveable { mutableStateOf(newPlace?.id) }
    var draft by remember { mutableStateOf(newPlace) }
    var warningType by rememberSaveable { mutableStateOf(initialWarning) }
    // Each page keeps where it was scrolled to: back returns there, a page opened anew starts at the top.
    val scroll = rememberScrollState()
    val positions = remember { mutableMapOf<MenuPage, Int>() }
    var returning by remember { mutableStateOf(false) }

    fun open(to: MenuPage) {
        positions[page] = scroll.value
        returning = to.depth < page.depth
        if (!returning) positions.remove(to)
        page = to
    }
    LaunchedEffect(page) {
        val target = if (returning) positions[page] ?: 0 else 0
        if (target == 0) {
            scroll.scrollTo(0)
            return@LaunchedEffect
        }
        // The page grows to its full height while it slides in: wait until it is long enough to scroll back to
        // where it was (or give up after the animation), else the position is cut short.
        withTimeoutOrNull(RESTORE_WAIT_MS) { snapshotFlow { scroll.maxValue }.first { it >= target } }
        scroll.scrollTo(target)
    }
    BackHandler(enabled = page != MenuPage.MAIN) { open(page.parent) }
    ThemedBackground(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(12.dp)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .themedSurface()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page != MenuPage.MAIN) {
                    t.slots.actionButton(
                        ActionButtonParams(null, "back", { open(page.parent) }, contentDescription = "Terug"),
                        Modifier.size(BACK_BUTTON),
                    )
                }
                SectionTitle(page.title, Modifier.weight(1f), large = true)
            }
            AnimatedContent(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(scroll),
                targetState = page,
                transitionSpec = {
                    val forward = targetState.depth > initialState.depth
                    Motion.pageEnter(forward) togetherWith Motion.pageExit(forward)
                },
                label = "menu",
            ) { target ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (target) {
                        MenuPage.MAIN -> MainPage(state, actions) { open(it) }
                        MenuPage.DISPLAY -> DisplayPage(state, actions)
                        MenuPage.ROUTE -> {
                            GroupTitle("Standaard route")
                            RoutePreference.standard.forEach { p ->
                                ListRow(
                                    title = p.label,
                                    subtitle = p.description,
                                    selected = p == state.routePreference,
                                    onClick = { actions.onRoutePreference(p) },
                                )
                            }
                            GroupTitle("Vermijden")
                            ToggleRow("Snelwegen vermijden", state.avoidMotorways, actions.onAvoidMotorways)
                            ToggleRow("Tol vermijden", state.avoidTolls, actions.onAvoidTolls)
                            ToggleRow("Veerboten vermijden", state.avoidFerries, actions.onAvoidFerries)
                            ToggleRow(
                                "Flitsers en controles vermijden",
                                state.avoidEnforcement,
                                actions.onAvoidEnforcement,
                            )
                            if (state.avoidEnforcement) {
                                Explanation(AVOID_ENFORCEMENT_TEXT, muted = true)
                            }
                        }
                        MenuPage.VOICE -> VoicePage(state, actions)
                        MenuPage.MAP -> {
                            ToggleRow("Laadpalen tonen", state.showCharging, actions.onShowCharging)
                            ToggleRow("Tankstations tonen", state.showFuel, actions.onShowFuel)
                            PlacesSample(state)
                        }
                        MenuPage.WARNINGS -> {
                            StepperRow(
                                "Snelheidsmarge",
                                "${state.speedMarginKmh} km/u",
                                onMinus = { actions.onSpeedMargin(state.speedMarginKmh - 1) },
                                onPlus = { actions.onSpeedMargin(state.speedMarginKmh + 1) },
                            )
                            SpeedingRow(state, actions)
                            ToggleRow(
                                "Vragen of meldingen kloppen",
                                state.askReportConfirmation,
                                actions.onAskReportConfirmation,
                            )
                            WarningKinds(state, actions) {
                                warningType = it
                                open(MenuPage.WARNING)
                            }
                        }
                        MenuPage.WARNING -> WarningPage(warningType, state, actions)
                        MenuPage.DEVELOPER -> DeveloperPage(state, actions)
                        MenuPage.ABOUT -> AboutPage(state)
                        MenuPage.VEHICLES ->
                            VehiclesPage(
                                state,
                                actions,
                                onEdit = {
                                    editing = it
                                    open(MenuPage.VEHICLE)
                                },
                            )
                        MenuPage.PLACES ->
                            PlacesPage(
                                state,
                                actions,
                                onEdit = {
                                    draft = it
                                    placeId = it.id
                                    open(MenuPage.PLACE)
                                },
                            )
                        MenuPage.PLACE ->
                            (state.myPlaces.firstOrNull { it.id == placeId } ?: draft?.takeIf { it.id == placeId })
                                ?.let { place ->
                                    PlaceEditor(
                                        place = place,
                                        isNew = state.myPlaces.none { it.id == place.id },
                                        onAddress = actions.onMyPlaceAddress,
                                        onSave = {
                                            actions.onSaveMyPlace(it)
                                            open(MenuPage.PLACES)
                                        },
                                        onDelete = {
                                            actions.onRemoveMyPlace(place.id)
                                            open(MenuPage.PLACES)
                                        },
                                    )
                                }
                        MenuPage.VEHICLE ->
                            editing?.let { vehicle ->
                                VehicleEditor(
                                    vehicle = vehicle,
                                    isNew = state.vehicles.none { it.id == vehicle.id },
                                    onSave = {
                                        actions.onSaveVehicle(it)
                                        open(MenuPage.VEHICLES)
                                    },
                                    onDelete = {
                                        actions.onRemoveVehicle(vehicle.id)
                                        open(MenuPage.VEHICLES)
                                    },
                                )
                            }
                    }
                }
            }
            // Below the page, always in reach: everything is stored as it is chosen, this closes the menu.
            t.slots.actionButton(
                ActionButtonParams("Klaar", null, actions.onClose, ButtonEmphasis.Primary),
                Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun MainPage(state: MenuUiState, actions: MenuActions, open: (MenuPage) -> Unit) {
    val t = BrumiTheme.current
    if (state.navigating) {
        GroupTitle("Rit")
        ListRow(
            title = "Tussenstop toevoegen",
            subtitle = "Zoeken, of tanken, laden en parkeren langs de route",
            iconKey = "pin_add",
            onClick = actions.onAddStop,
        )
        ListRow(
            title = "Parkeren bij je bestemming",
            subtitle = "Kies een plek en je rijdt er meteen heen",
            iconKey = "parking",
            onClick = { actions.onNearDestination(PlaceCategory.PARKING) },
        )
        if (state.vehicles
                .firstOrNull { it.id == state.activeVehicleId }
                ?.drive
                ?.charges == true
        ) {
            ListRow(
                title = "Laden bij je bestemming",
                subtitle = "Laadpunten met een passende stekker",
                iconKey = "charge",
                onClick = { actions.onNearDestination(PlaceCategory.CHARGING) },
            )
        }
        // Each stop in driving order, to take off the route on its own.
        state.stops.forEachIndexed { i, stop ->
            ListRow(
                title = stop.name,
                subtitle = "Tussenstop ${i + 1} · tik om van de route te halen",
                iconKey = "trash",
                onClick = { actions.onRemoveStop(stop) },
            )
        }
        t.slots.actionButton(
            ActionButtonParams("Navigatie stoppen", "stop", actions.onStopNavigation, ButtonEmphasis.Danger),
            Modifier.fillMaxWidth(),
        )
    }

    GroupTitle("Voertuig")
    val active = state.vehicles.firstOrNull { it.id == state.activeVehicleId }
    ListRow(
        title = active?.title ?: "Geen voertuig gekozen",
        subtitle = active?.summary?.ifEmpty { null } ?: "Alle laad- en tankstations zichtbaar",
        trailing = "Wisselen ›",
        onClick = { open(MenuPage.VEHICLES) },
    )

    GroupTitle("Snel")
    ToggleRow("Gesproken instructies", state.spokenInstructions, actions.onSpoken)
    // Which instructions only matters while they are spoken.
    if (state.spokenInstructions) {
        ListRow(
            title = "Instructies: ${state.voiceDetail.label.lowercase()}",
            subtitle = state.voiceDetail.description,
            iconKey = "volume",
            trailing = "Kiezen ›",
            onClick = { open(MenuPage.VOICE) },
        )
    }
    ToggleRow("Rijstrookbegeleiding", state.laneGuidance, actions.onLaneGuidance)
    LanesSample(state.laneGuidance)
    SpeedingRow(state, actions)

    GroupTitle("Mijn plaatsen")
    ListRow(
        title = state.myPlaces.joinToString(", ") { it.name },
        subtitle = "${state.myPlaces.size} van $MAX_MY_PLACES plaatsen",
        iconKey = "star",
        trailing = "Beheren ›",
        onClick = { open(MenuPage.PLACES) },
    )

    GroupTitle("Instellingen")
    val theme = state.themes.firstOrNull { it.id == state.selectedThemeId }?.name
    PageRow(
        MenuPage.DISPLAY,
        listOfNotNull(
            theme,
            state.dayNightMode.label.replaceFirstChar {
                it.lowercase()
            },
        ).joinToString(" · "),
        open,
    )
    PageRow(MenuPage.ROUTE, state.routeSummary(), open)
    PageRow(MenuPage.MAP, state.mapSummary(), open)
    PageRow(MenuPage.WARNINGS, "Marge ${state.speedMarginKmh} km/u", open)
    if (state.simulationSpeed != null) PageRow(MenuPage.DEVELOPER, "Simulatie, actieradius, GPS-spoor", open)
    PageRow(MenuPage.ABOUT, listOf("Versie ${state.appVersion}", "bronnen", "privacy").joinToString(" · "), open)
}

@Composable
private fun DisplayPage(state: MenuUiState, actions: MenuActions) {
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

    GroupTitle("Thema")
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

@Composable
private fun DeveloperPage(state: MenuUiState, actions: MenuActions) {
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
private fun AboutPage(state: MenuUiState) {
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

@Composable
private fun VehiclesPage(state: MenuUiState, actions: MenuActions, onEdit: (Vehicle) -> Unit) {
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
private fun VehicleEditor(vehicle: Vehicle, isNew: Boolean, onSave: (Vehicle) -> Unit, onDelete: () -> Unit) {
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

/** My places in their order: tap to change, drag the handle to move, a button to add one (up to [MAX_MY_PLACES]). */
@Composable
private fun PlacesPage(state: MenuUiState, actions: MenuActions, onEdit: (MyPlace) -> Unit) {
    val t = BrumiTheme.current
    Text(
        "Thuis, Werk en je eigen plaatsen. Ze staan bovenaan als je gaat zoeken, de meest gebruikte eerst. " +
            "Alleen op deze telefoon bewaard.",
        style = t.typography.body,
        color = t.colors.onPanel,
    )
    // Drag a row by its handle to move it; the others make room while it moves.
    val places = state.myPlaces
    val current by rememberUpdatedState(places)
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val tops = remember { mutableStateMapOf<String, Float>() }
    val step = if (places.size > 1) (tops[places[1].id] ?: 0f) - (tops[places[0].id] ?: 0f) else 0f
    val from = places.indexOfFirst { it.id == dragging }
    val target =
        if (from < 0 ||
            step <= 0f
        ) {
            from
        } else {
            (from + (offset / step).roundToInt()).coerceIn(0, places.lastIndex)
        }
    places.forEachIndexed { i, p ->
        val shift =
            when {
                p.id == dragging -> offset
                from < 0 -> 0f
                i in (from + 1)..target -> -step
                i in target until from -> step
                else -> 0f
            }
        Row(
            Modifier
                .zIndex(if (p.id == dragging) 1f else 0f)
                .onGloballyPositioned { if (dragging == null) tops[p.id] = it.positionInParent().y }
                .graphicsLayer { translationY = shift },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ListRow(
                title = p.name.ifEmpty { "Plaats" },
                subtitle = p.place?.let { addressOf(it) } ?: "Nog geen adres",
                iconKey = p.icon,
                selected = p.id == dragging,
                onClick = { onEdit(p) },
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(52.dp)
                    .pointerInput(p.id) {
                        detectDragGestures(
                            onDragStart = {
                                dragging = p.id
                                offset = 0f
                            },
                            onDragEnd = {
                                val list = current
                                val start = list.indexOfFirst { it.id == p.id }
                                val gap = if (list.size > 1) (tops[list[1].id] ?: 0f) - (tops[list[0].id] ?: 0f) else 0f
                                if (start >= 0 && gap > 0f) {
                                    val end = (start + (offset / gap).roundToInt()).coerceIn(0, list.lastIndex)
                                    if (end != start) actions.onMoveMyPlace(p.id, end - start)
                                }
                                dragging = null
                                offset = 0f
                            },
                            onDragCancel = {
                                dragging = null
                                offset = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                offset += amount.y
                            },
                        )
                    }.semantics {
                        contentDescription = "${p.name} verslepen"
                        customActions =
                            listOfNotNull(
                                CustomAccessibilityAction("Omhoog") { actions.onMoveMyPlace(p.id, -1).let { true } }
                                    .takeIf { i > 0 },
                                CustomAccessibilityAction("Omlaag") { actions.onMoveMyPlace(p.id, 1).let { true } }
                                    .takeIf { i < places.lastIndex },
                            )
                    },
                contentAlignment = Alignment.Center,
            ) {
                ThemedIcon("menu", t.colors.onPanel, size = 24.dp)
            }
        }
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
private fun PlaceEditor(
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

private const val ICONS_PER_ROW = 5

private fun addressOf(p: Place): String = listOf(p.name, p.detail).filter { it.isNotBlank() }.joinToString(", ")

/** Buttons to pick one of [options]; tapping the chosen one again leaves it open. */
@Composable
private fun <T> Choices(
    options: List<T>,
    chosen: T?,
    label: (T) -> String,
    icon: (T) -> String?,
    onChoose: (T?) -> Unit,
) {
    val t = BrumiTheme.current
    options.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { o ->
                t.slots.actionButton(
                    ActionButtonParams(
                        label(o),
                        icon(o),
                        { onChoose(if (o == chosen) null else o) },
                        selected = o == chosen,
                    ),
                    Modifier.weight(1f),
                )
            }
            repeat(2 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

/** Square tiles, three to a row, with the icon above the name; [selected] tells which are on. */
@Composable
private fun <T> TileGrid(
    options: List<T>,
    selected: (T) -> Boolean,
    label: (T) -> String,
    icon: (T) -> String?,
    onTap: (T) -> Unit,
) {
    val t = BrumiTheme.current
    options.chunked(TILES_PER_ROW).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { o ->
                t.slots.actionButton(
                    ActionButtonParams(label(o), icon(o), { onTap(o) }, selected = selected(o), stacked = true),
                    Modifier.weight(1f).aspectRatio(1f),
                )
            }
            repeat(TILES_PER_ROW - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

private const val TILES_PER_ROW = 3

private val PLUG_ORDER =
    listOf(Connector.CCS2, Connector.TYPE2, Connector.CHADEMO, Connector.TESLA, Connector.TYPE1, Connector.CCS1)

private val Connector.longLabel: String
    get() =
        when (this) {
            Connector.CCS2 -> "CCS snelladen"
            Connector.TYPE2 -> "Type 2 laadpaal"
            Connector.CHADEMO -> "CHAdeMO snelladen"
            Connector.TESLA -> "Tesla"
            Connector.TYPE1 -> "Type 1"
            Connector.CCS1 -> "CCS1"
        }

/** A row that opens a page, with its current settings below the name. */
@Composable
private fun PageRow(page: MenuPage, summary: String, open: (MenuPage) -> Unit) {
    ListRow(title = page.title, subtitle = summary, trailing = "›", onClick = { open(page) })
}

private fun MenuUiState.routeSummary(): String =
    listOfNotNull(
        "${routePreference.label} route",
        "geen snelwegen".takeIf { avoidMotorways },
        "geen tol".takeIf { avoidTolls },
        "geen veerboten".takeIf { avoidFerries },
        "geen controles".takeIf { avoidEnforcement },
    ).joinToString(", ").replaceFirstChar { it.uppercase() }

private fun MenuUiState.mapSummary(): String =
    listOfNotNull("laadpalen".takeIf { showCharging }, "tankstations".takeIf { showFuel })
        .joinToString(", ")
        .ifEmpty { "Geen extra's" }
        .replaceFirstChar { it.uppercase() }

/** Short name for the day and night buttons, so it fits on one line in wide fonts too. */
private val DayNightMode.short: String
    get() =
        when (this) {
            DayNightMode.SUN -> "Automatisch"
            DayNightMode.SYSTEM -> "Systeem"
            DayNightMode.DAY -> "Dag"
            DayNightMode.NIGHT -> "Nacht"
        }

private val ABOUT_SOURCES =
    listOf(
        "OpenStreetMap" to "Kaartgegevens, tankstations en snelheidslimieten · © OpenStreetMap-bijdragers (ODbL)",
        "OpenFreeMap" to "Kaarttegels",
        "Valhalla (FOSSGIS)" to "Routes",
        "Photon (Komoot)" to "Zoeken naar adressen en plaatsen",
        "NDW" to "Verkeer, files, matrixborden en laadpalen in Nederland",
        "Luchtfoto's" to IMAGERY_CREDITS.removePrefix("Luchtfoto's: "),
        "MapLibre" to "Kaartweergave",
    )

private val SIM_SPEEDS = listOf(0.5f, 1f, 2f, 4f, 8f)

private fun Float.formatFactor(): String = if (this % 1f == 0f) toInt().toString() else toString().replace('.', ',')

/** Small live preview of a theme: its own map colours, vehicle and a panel, drawn by that theme itself. */
@Composable
private fun ThemeTile(spec: ThemeSpec, selected: Boolean, isNight: Boolean, onClick: () -> Unit, modifier: Modifier) {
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

/** An empty place for My places, with a fresh id. */
private fun newMyPlace() = MyPlace(id = UUID.randomUUID().toString(), name = "", icon = "star")

/** Every kind of warning, with what the driver chose for it; tap one to change it. */
@Composable
private fun WarningKinds(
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
private fun WarningPage(type: ReportType, state: MenuUiState, actions: MenuActions) {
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
private fun SpeedingRow(state: MenuUiState, actions: MenuActions) {
    ToggleRow(
        "Geluid bij te hard rijden",
        state.speedWarningSound,
        actions.onSpeedWarningSound,
        actionIcon = "volume",
        actionLabel = "Beluister de toon",
        onAction = actions.onPreviewSpeeding,
    )
}

/** What lane guidance adds: the instruction as the trip shows it, with the lanes below it when it is on. */
@Composable
private fun LanesSample(on: Boolean) {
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

private val SAMPLE_TURN = Instruction(Maneuver.SLIGHT_RIGHT, 600, "A12", towards = "Utrecht", exitNumber = "16")
private val SAMPLE_LANES =
    listOf(
        Lane(listOf(LaneDirection.THROUGH), recommended = false),
        Lane(listOf(LaneDirection.THROUGH), recommended = false),
        Lane(listOf(LaneDirection.THROUGH, LaneDirection.SLIGHT_RIGHT), recommended = true),
        Lane(listOf(LaneDirection.SLIGHT_RIGHT), recommended = true),
    )

/** The charging locations and fuel stations the switches put on the map, as the map draws them zoomed in. */
@Composable
private fun PlacesSample(state: MenuUiState) {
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
private fun MapPreview(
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

/**
 * A warning of [type] with the text the map gives it: a jam its delay (as RoadAhead), roadworks and closures the
 * description from NDW with how long they last, a driver's report its kind.
 */
private fun sampleHazard(type: ReportType) =
    when (type) {
        ReportType.TRAFFIC_JAM -> Hazard(type, "Vertraging +8 min", 0)
        ReportType.ROADWORK ->
            Hazard(type, RoadAhead.eventLabel(type, "Werkzaamheden", 1_200.0), 0, until = "tot vr 18:00")
        ReportType.AVERAGE_SPEED_CHECK -> Hazard(type, "${type.fullName} · 4,2 km", 0)
        ReportType.ROAD_CLOSED ->
            Hazard(type, RoadAhead.eventLabel(type, "Weg dicht", 800.0), 0, until = "tot morgen 06:00")
        else -> Hazard(type, type.fullName, 0)
    }

private val SAMPLE_CHARGER =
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

private val SAMPLE_FUEL =
    MapPlace(id = "sample-fuel", kind = PlaceKind.FUEL, point = GeoPoint(0.0, 0.0), name = "Shell")

private fun warningSummary(pref: WarningPref): String =
    listOf(if (pref.onMap) "Op de kaart" else "Niet op de kaart", pref.sound.label.lowercase()).joinToString(" · ")

private val WARNING_ORDER =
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

/** Kort, normaal or uitgebreid, each with sample prompts made by the voice guide itself. */
@Composable
private fun VoicePage(state: MenuUiState, actions: MenuActions) {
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
