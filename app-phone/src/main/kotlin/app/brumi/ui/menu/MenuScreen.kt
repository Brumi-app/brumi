package app.brumi.ui.menu

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.brumi.BuildConfig
import app.brumi.core.data.routing.RoutePreference
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.data.settings.AppSettings
import app.brumi.core.data.settings.MAX_MY_PLACES
import app.brumi.core.data.settings.MyPlace
import app.brumi.core.data.settings.SavedPlace
import app.brumi.core.model.DayNightMode
import app.brumi.core.model.MapItem
import app.brumi.core.model.Place
import app.brumi.core.model.PoiKind
import app.brumi.core.model.ReportType
import app.brumi.core.model.Vehicle
import app.brumi.core.model.VoiceDetail
import app.brumi.core.model.WarningPrefs
import app.brumi.core.model.WarningSound
import app.brumi.core.model.capitalized
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.ThemeSpec
import app.brumi.core.theme.components.Motion
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.ui.AppViewModel
import app.brumi.ui.components.BACK_BUTTON
import app.brumi.ui.components.Explanation
import app.brumi.ui.components.GroupTitle
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.SectionTitle
import app.brumi.ui.components.StepperRow
import app.brumi.ui.components.StopsEditor
import app.brumi.ui.components.ThemedBackground
import app.brumi.ui.components.ToggleRow
import app.brumi.ui.components.stopsSummary

data class MenuUiState(
    val themes: List<ThemeSpec>,
    val selectedThemeId: String,
    val dayNightMode: DayNightMode,
    val themedAppIcon: Boolean = true,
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
    val map3d: Boolean = false,
    val showTraffic: Boolean = true,
    val mapHidden: Set<MapItem> = emptySet(),
    val mapPois: Set<PoiKind> = PoiKind.DEFAULT,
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
    val brightInstructions: Boolean = true,
    val warnings: WarningPrefs = WarningPrefs(),
)

data class MenuActions(
    /** Plays the sample prompts of a level of spoken instructions. */
    val onPreviewVoice: (VoiceDetail) -> Unit = { _ -> },
    /** Plays what a kind of warning sounds like with the chosen sound. */
    val onPreviewWarning: (ReportType, WarningSound) -> Unit = { _, _ -> },
    val onTheme: (String) -> Unit = {},
    val onThemedAppIcon: (Boolean) -> Unit = {},
    val onDayNight: (DayNightMode) -> Unit = {},
    val onSpoken: (Boolean) -> Unit = {},
    val onAvoidMotorways: (Boolean) -> Unit = {},
    val onAskReportConfirmation: (Boolean) -> Unit = {},
    val onStopNavigation: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onAvoidTolls: (Boolean) -> Unit = {},
    val onShowCharging: (Boolean) -> Unit = {},
    val onShowFuel: (Boolean) -> Unit = {},
    val onMap3d: (Boolean) -> Unit = {},
    val onShowTraffic: (Boolean) -> Unit = {},
    /** Puts these on the map, or takes them off. */
    val onMapItems: (Set<MapItem>, Boolean) -> Unit = { _, _ -> },
    val onPoi: (PoiKind, Boolean) -> Unit = { _, _ -> },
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
    /** Moves a stop earlier (negative) or later in the trip. */
    val onMoveStop: (Place, Int) -> Unit = { _, _ -> },
    val onSelectVehicle: (String?) -> Unit = {},
    val onSaveVehicle: (Vehicle) -> Unit = {},
    val onRemoveVehicle: (String) -> Unit = {},
    val onRoutePreference: (RoutePreference) -> Unit = {},
    val onVoiceDetail: (VoiceDetail) -> Unit = {},
    val onLaneGuidance: (Boolean) -> Unit = {},
    val onBrightInstructions: (Boolean) -> Unit = {},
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
                themedAppIcon = settings.themedAppIcon,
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
                map3d = settings.map3d,
                showTraffic = settings.showTraffic,
                mapHidden = settings.mapHidden,
                mapPois = settings.mapPois,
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
                brightInstructions = settings.brightInstructions,
                warnings = settings.warnings,
            ),
        actions =
            MenuActions(
                onTheme = appViewModel::setTheme,
                onThemedAppIcon = appViewModel::setThemedAppIcon,
                onDayNight = appViewModel::setDayNightMode,
                onSpoken = appViewModel::setSpokenInstructions,
                onAvoidMotorways = appViewModel::setAvoidMotorways,
                onAskReportConfirmation = appViewModel::setAskReportConfirmation,
                onStopNavigation = onStopNavigation,
                onClose = onClose,
                onAvoidTolls = appViewModel::setAvoidTolls,
                onShowCharging = appViewModel::setShowCharging,
                onShowFuel = appViewModel::setShowFuel,
                onMap3d = appViewModel::setMap3d,
                onShowTraffic = appViewModel::setShowTraffic,
                onMapItems = appViewModel::setOnMap,
                onPoi = appViewModel::setPoi,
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
                onBrightInstructions = appViewModel::setBrightInstructions,
                onWarnings = appViewModel::setWarnings,
                onSaveMyPlace = appViewModel::saveMyPlace,
                onRemoveMyPlace = appViewModel::removeMyPlace,
                onMoveMyPlace = appViewModel::moveMyPlace,
                onMyPlaceAddress = {
                    appViewModel.saveMyPlace(it)
                    onMyPlaceAddress(it.id)
                },
                onRemoveStop = appViewModel::removeStop,
                onMoveStop = appViewModel::moveStop,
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
    STOPS("Tussenstops"),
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

internal const val AVOID_ENFORCEMENT_TEXT =
    "Brumi rijdt om flitsers, politiecontroles en trajectcontroles heen, hoe ver dat ook omrijden is. " +
        "Alleen als er geen weg omheen is, blijft de route zoals hij is. " +
        "In Duitsland niet: daar gebruikt Brumi geen flitsers en controles."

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
    // Each page has its own scroll position, so back shows the page at once where it was (one shared position
    // first fitted the short page that was left and then jumped). A page opened anew starts at the top.
    val scrolls = remember { mutableMapOf<MenuPage, ScrollState>() }

    fun open(to: MenuPage) {
        if (to.depth >= page.depth) scrolls.remove(to)
        page = to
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
                modifier = Modifier.weight(1f, fill = false),
                targetState = page,
                transitionSpec = {
                    val forward = targetState.depth > initialState.depth
                    Motion.pageEnter(forward) togetherWith Motion.pageExit(forward)
                },
                label = "menu",
            ) { target ->
                val scroll = scrolls.getOrPut(target) { ScrollState(0) }
                Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        MenuPage.MAP -> MapPage(state, actions)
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
                        MenuPage.STOPS ->
                            StopsEditor(state.stops, actions.onMoveStop, actions.onRemoveStop, actions.onAddStop)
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
internal fun MainPage(state: MenuUiState, actions: MenuActions, open: (MenuPage) -> Unit) {
    val t = BrumiTheme.current
    if (state.navigating) {
        GroupTitle("Rit")
        ListRow(
            title = if (state.stops.isEmpty()) "Tussenstop toevoegen" else "Tussenstops",
            subtitle =
                stopsSummary(state.stops).ifEmpty { "Zoeken, of tanken, laden en parkeren langs de route" },
            iconKey = if (state.stops.isEmpty()) "pin_add" else "pin",
            trailing = if (state.stops.isEmpty()) null else "Wijzig ›",
            onClick = { if (state.stops.isEmpty()) actions.onAddStop() else open(MenuPage.STOPS) },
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
    ToggleRow("Geluid en gesproken instructies", state.spokenInstructions, actions.onSpoken)
    // Which instructions only matters while they are spoken.
    if (state.spokenInstructions) {
        ListRow(
            title = "Instructies: ${state.voiceDetail.label.lowercase()}",
            subtitle = state.voiceDetail.description,
            iconKey = "volume",
            trailing = "Kiezen ›",
            onClick = { open(MenuPage.VOICE) },
        )
    } else {
        Explanation(
            "Onderweg hoor je niets, ook geen waarschuwingen; die zie je wel in beeld. Wil je alleen waarschuwingen " +
                "horen? Zet het geluid aan en kies Alleen meldingen.",
            muted = true,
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

/** A row that opens a page, with its current settings below the name. */
@Composable
internal fun PageRow(page: MenuPage, summary: String, open: (MenuPage) -> Unit) {
    ListRow(title = page.title, subtitle = summary, trailing = "›", onClick = { open(page) })
}

internal fun MenuUiState.routeSummary(): String =
    listOfNotNull(
        "${routePreference.label} route",
        "geen snelwegen".takeIf { avoidMotorways },
        "geen tol".takeIf { avoidTolls },
        "geen veerboten".takeIf { avoidFerries },
        "geen controles".takeIf { avoidEnforcement },
    ).joinToString(", ").capitalized()

internal fun MenuUiState.mapSummary(): String =
    listOfNotNull(
        "3D".takeIf { map3d && MapItem.BUILDINGS !in mapHidden },
        "laadpalen".takeIf { showCharging },
        "tankstations".takeIf { showFuel },
        when (mapPois.size) {
            0 -> null
            1 -> "1 soort plekken"
            else -> "${mapPois.size} soorten plekken"
        },
        "${mapHidden.size + if (showTraffic) 0 else 1} verborgen".takeIf { mapHidden.isNotEmpty() || !showTraffic },
    ).joinToString(", ")
        .ifEmpty { "Geen extra's" }
        .capitalized()

/** Short name for the day and night buttons, so it fits on one line in wide fonts too. */
internal val DayNightMode.short: String
    get() =
        when (this) {
            DayNightMode.SUN -> "Automatisch"
            DayNightMode.SYSTEM -> "Systeem"
            DayNightMode.DAY -> "Dag"
            DayNightMode.NIGHT -> "Nacht"
        }
