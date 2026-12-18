package app.brumi.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.brumi.core.data.history.RecentDestination
import app.brumi.core.data.routing.CurvyLevel
import app.brumi.core.data.routing.RouteChoice
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.data.settings.MyPlace
import app.brumi.core.model.ChargingTariff
import app.brumi.core.model.Connector
import app.brumi.core.model.DayNightMode
import app.brumi.core.model.Drive
import app.brumi.core.model.FuelType
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Hazard
import app.brumi.core.model.MapPlace
import app.brumi.core.model.MatrixAspect
import app.brumi.core.model.MatrixBoardInfo
import app.brumi.core.model.PinKind
import app.brumi.core.model.Place
import app.brumi.core.model.PlaceKind
import app.brumi.core.model.ReportType
import app.brumi.core.model.Route
import app.brumi.core.model.SoundMode
import app.brumi.core.model.ToastMessage
import app.brumi.core.model.Vehicle
import app.brumi.core.model.VehicleEnergy
import app.brumi.core.model.VehicleType
import app.brumi.core.navigation.DemoNavigation
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.ThemeRegistry
import app.brumi.core.theme.slots.CalloutSide
import app.brumi.core.theme.slots.MapCalloutParams
import app.brumi.core.theme.slots.MapMarkerParams
import app.brumi.core.theme.slots.MapPinParams
import app.brumi.core.theme.slots.MapPlaceParams
import app.brumi.core.theme.slots.MatrixBoardParams
import app.brumi.trip.EnergyAdvice
import app.brumi.trip.TripSummary
import app.brumi.ui.ChosenLocation
import app.brumi.ui.arrival.ArrivalActions
import app.brumi.ui.arrival.ArrivalScreen
import app.brumi.ui.arrival.ArrivalState
import app.brumi.ui.components.PlaceDetailsPage
import app.brumi.ui.history.HistoryActions
import app.brumi.ui.history.HistoryScreen
import app.brumi.ui.home.HomeActions
import app.brumi.ui.home.HomeScreen
import app.brumi.ui.home.HomeUiState
import app.brumi.ui.menu.MenuActions
import app.brumi.ui.menu.MenuPage
import app.brumi.ui.menu.MenuScreen
import app.brumi.ui.menu.MenuUiState
import app.brumi.ui.navigation.NavigationActions
import app.brumi.ui.navigation.NavigationScreen
import app.brumi.ui.navigation.NavigationScreenState
import app.brumi.ui.navigation.OverviewRow
import app.brumi.ui.navigation.ReportDone
import app.brumi.ui.navigation.RouteOverview
import app.brumi.ui.onboarding.OnboardingScreen
import app.brumi.ui.route.PlanStep
import app.brumi.ui.route.RoutePreviewScreen
import app.brumi.ui.route.RoutePreviewState
import app.brumi.ui.route.TripLoad
import app.brumi.ui.search.SearchMode
import app.brumi.ui.search.SearchScreen
import app.brumi.ui.search.SearchUiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders every phone screen in every theme, in day and night, portrait and landscape.
 * A new theme that breaks a screen shows up here (see docs/ontwikkelplan.md, fase 1).
 *
 * Record new reference images with `gradlew recordRoborazziDebug`; CI runs `verifyRoborazziDebug`.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class)
class ScreenScreenshotTest(private val themeId: String, private val night: Boolean, private val landscape: Boolean) {
    private val registry by lazy {
        ThemeRegistry.fromAssets(ApplicationProvider.getApplicationContext(), includeInternal = true)
    }

    private val variant = "${themeId}_${if (night) "nacht" else "dag"}_${if (landscape) "liggend" else "staand"}"

    private fun shoot(screen: String, content: @Composable () -> Unit) {
        // The other themes (tokens from the prototype, no own screen code): the main screens only.
        Assume.assumeTrue(themeId in FULL || screen in GALLERY)
        FontCaches.clear()
        RuntimeEnvironment.setQualifiers(if (landscape) "w891dp-h411dp-land-xxhdpi" else "w411dp-h891dp-port-xxhdpi")
        val path = "src/test/screenshots/$screen/$variant.png"
        val capture = {
            captureRoboImage(path) {
                BrumiTheme(registry[themeId], night) { content() }
            }
        }
        if (System.getProperty("roborazzi.test.record") == "true") {
            // Robolectric now and then draws a text in another theme's font (see FontCaches). A reference is only
            // kept when two drawings with fresh fonts agree, so a stray font never becomes the reference.
            repeat(RECORD_TRIES) {
                capture()
                val first = File(path).readBytes()
                FontCaches.clear()
                capture()
                if (File(path).readBytes().contentEquals(first)) return
                FontCaches.clear()
            }
            error("$screen/$variant: the drawings keep differing")
        }
        try {
            capture()
        } catch (e: AssertionError) {
            // The same stray font while comparing: once more with fresh fonts; a real change fails again.
            FontCaches.clear()
            capture()
        }
    }

    /** What the map draws at a place: the nearest report with its tooltip, another report and a gantry. */
    @Test
    fun mapMarks() =
        shoot("kaart-markeringen") {
            val t = BrumiTheme.current
            val jam = Hazard(ReportType.STOPPED_VEHICLE, "Stilstaand voertuig", 450)
            Column(
                Modifier.fillMaxSize().background(t.map.land).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // The designs' tips: beside the road, a line to the dot on the exact place.
                t.slots.mapCallout(MapCalloutParams(hazard = jam), Modifier)
                t.slots.mapCallout(
                    MapCalloutParams(
                        hazard = Hazard(ReportType.SPEED_CAMERA, "Flitser", 1_200),
                        side = CalloutSide.LEFT,
                    ),
                    Modifier,
                )
                t.slots.mapCallout(MapCalloutParams(limitKmh = 80), Modifier)
                // A closure from NDW, with until when.
                t.slots.mapCallout(
                    MapCalloutParams(
                        hazard = Hazard(ReportType.ROAD_CLOSED, "Weg dicht (werk)", 0, until = "tot ma 05:00"),
                    ),
                    Modifier,
                )
                t.slots.matrixBoard(
                    MatrixBoardParams(
                        MatrixBoardInfo(
                            listOf(MatrixAspect.SpeedLimit(70), MatrixAspect.MoveLeft, MatrixAspect.LaneClosed),
                            null,
                        ),
                    ),
                    Modifier.scale(0.55f),
                )
                // Charging and fuel places: small, and as a card when zoomed in.
                val fast = MapPlace("a", PlaceKind.CHARGING, GeoPoint(52.0, 5.0), "Fastned", 3, 8, 300, 0.59)
                val slow = MapPlace("b", PlaceKind.CHARGING, GeoPoint(52.0, 5.0), "Vattenfall", 0, 2, 11, 0.42)
                val fuel = MapPlace("c", PlaceKind.FUEL, GeoPoint(52.0, 5.0), "Shell")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(fast, slow, fuel).forEach { t.slots.mapPlace(MapPlaceParams(it), Modifier) }
                    t.slots.mapPlace(MapPlaceParams(fast, count = true), Modifier)
                }
                t.slots.mapPlace(MapPlaceParams(fast, expanded = true), Modifier)
                t.slots.mapPlace(MapPlaceParams(fuel, expanded = true), Modifier)
                // Pins of a trip, each above a small dot on its place (the tip should touch it), and reports on
                // roads nearby: only their icon, in the colour of their kind.
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                    listOf(
                        MapPinParams(PinKind.START, "Vertrek"),
                        MapPinParams(PinKind.STOP, "Breukelen", 2),
                        MapPinParams(PinKind.DESTINATION, "Domplein 9"),
                    ).forEach { pin ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            t.slots.mapPin(pin, Modifier)
                            Box(Modifier.size(4.dp).background(t.colors.onPanel))
                        }
                    }
                    listOf(ReportType.ROAD_CLOSED, ReportType.ROADWORK, ReportType.TRAFFIC_JAM).forEach {
                        t.slots.mapMarker(MapMarkerParams(Hazard(it, it.label, 0)), Modifier)
                    }
                }
            }
        }

    @Test
    fun onboarding() = shoot("onboarding") { OnboardingScreen(onAllow = {}, onLater = {}) }

    @Test
    fun home() =
        shoot("start") {
            HomeScreen(HomeUiState(recent = SAMPLE_RECENT, showTraffic = true), HomeActions())
        }

    @Test
    fun homeEmpty() =
        shoot("start-leeg") {
            HomeScreen(
                HomeUiState(recent = emptyList(), showTraffic = false, toast = ToastMessage("Verkeer verborgen")),
                HomeActions(),
            )
        }

    @Test
    fun homeChosenLocation() =
        shoot("start-gekozen-locatie") {
            val point = GeoPoint(52.0907, 5.1214)
            HomeScreen(
                HomeUiState(
                    recent = SAMPLE_RECENT,
                    showTraffic = false,
                    chosen = ChosenLocation(point, Place("Domplein 9", "3512 JC Utrecht, Nederland", point)),
                ),
                HomeActions(),
            )
        }

    @Test
    fun homeResume() =
        shoot("start-hervatten") {
            HomeScreen(
                HomeUiState(
                    recent = SAMPLE_RECENT,
                    showTraffic = false,
                    resume = Place("Werk", "Stationsweg 12, Houten", GeoPoint(52.03, 5.17)),
                ),
                HomeActions(),
            )
        }

    @Test
    fun arrival() =
        shoot("aankomst") {
            ArrivalScreen(
                ArrivalState(
                    summary =
                        TripSummary(
                            destination = Place("Werk", "Stationsweg 12, 3991 AB Houten", GeoPoint(52.03, 5.17)),
                            arrivalTime = "08:42",
                            drivenMeters = 21_400,
                            drivingMinutes = 19,
                            reportsMade = 2,
                        ),
                    parking =
                        listOf(
                            Place("P+R Houten", "Stationsplein, Houten", GeoPoint(52.032, 5.168)),
                            Place("Parkeergarage Het Rond", "Het Rond, Houten", GeoPoint(52.028, 5.17)),
                        ),
                    charging = listOf(Place("Laadplein Houten", "Stationsweg, Houten", GeoPoint(52.031, 5.171))),
                    rating = 4,
                ),
                ArrivalActions(),
            )
        }

    @Test
    fun history() =
        shoot("geschiedenis") {
            HistoryScreen(SAMPLE_RECENT, HistoryActions())
        }

    @Test
    fun searchCategory() =
        shoot("zoeken-tanken") {
            val origin = GeoPoint(52.09, 5.12)
            SearchScreen(
                query = "",
                state =
                    SearchUiState(
                        results =
                            listOf(
                                Place("Esso", "Briljantlaan 15, 3523 CD Utrecht", GeoPoint(52.075, 5.13)),
                                Place("Shell Waterlinieweg", "Waterlinieweg, Utrecht", GeoPoint(52.087, 5.15)),
                                Place("Tango", "Europalaan 2, Utrecht", GeoPoint(52.07, 5.11)),
                            ),
                        origin = origin,
                    ),
                onQuery = {},
                onBack = {},
                onPick = {},
                mode = SearchMode(category = PlaceCategory.FUEL),
            )
        }

    @Test
    fun routeRange() =
        shoot("route-actieradius") {
            val to = Place("Maastricht", "Markt, Maastricht", GeoPoint(50.85, 5.69))
            val route =
                Route(
                    listOf(GeoPoint(52.09, 5.12), GeoPoint(51.44, 5.47), GeoPoint(50.85, 5.69)),
                    emptyList(),
                    212_000.0,
                    7_600.0,
                    to,
                )
            RoutePreviewScreen(
                state =
                    RoutePreviewState(
                        step = PlanStep.ROUTE,
                        destination = to,
                        choices = listOf(RouteChoice("Snelste route", route)),
                        loading = false,
                        energy =
                            EnergyAdvice(
                                VehicleEnergy(electric = true, percent = 45.0, rangeMeters = 180_000.0),
                                route.lengthMeters,
                            ),
                    ),
                showSimulate = false,
                onBack = {},
                onRetry = {},
                onStart = {},
                now = java.time.LocalTime.of(8, 30),
            )
        }

    @Test
    fun routeLorry() =
        shoot("route-vrachtwagen") {
            val to = Place("Distributiecentrum", "Tilburg", GeoPoint(51.56, 5.08))
            val route =
                Route(listOf(GeoPoint(52.09, 5.12), GeoPoint(51.56, 5.08)), emptyList(), 78_000.0, 4_200.0, to)
            RoutePreviewScreen(
                state =
                    RoutePreviewState(
                        destination = to,
                        choices = listOf(RouteChoice("Snelste route", route)),
                        loading = false,
                        vehicleNote = "Voor DAF XF",
                        tripLoad = TripLoad(27.5, 4.0),
                    ),
                showSimulate = false,
                onBack = {},
                onRetry = {},
                onStart = {},
                now = java.time.LocalTime.of(8, 30),
            )
        }

    @Test
    fun routeStops() =
        shoot("route-tussenstops") {
            RoutePreviewScreen(
                state = threeRoutes(PlanStep.TRIP),
                showSimulate = false,
                onBack = {},
                onRetry = {},
                onStart = {},
                now = java.time.LocalTime.of(8, 30),
            )
        }

    @Test
    fun routeChoice() =
        shoot("route-kiezen") {
            RoutePreviewScreen(
                state = threeRoutes(PlanStep.ROUTE),
                showSimulate = false,
                onBack = {},
                onRetry = {},
                onStart = {},
                now = java.time.LocalTime.of(8, 30),
            )
        }

    @Test
    fun routeBusy() =
        shoot("route-berekenen") {
            // A still bar: a running one never lets the test settle.
            CompositionLocalProvider(LocalInspectionMode provides true) {
                RoutePreviewScreen(
                    state = threeRoutes(PlanStep.TRIP).copy(choices = emptyList(), loading = true, stops = emptyList()),
                    showSimulate = false,
                    onBack = {},
                    onRetry = {},
                    onStart = {},
                    now = java.time.LocalTime.of(8, 30),
                )
            }
        }

    /** Amsterdam via two stops, three ways: step 1 (where to) or step 2 (which way). */
    private fun threeRoutes(step: PlanStep): RoutePreviewState {
        val to = Place("Amsterdam Centraal", "Amsterdam", GeoPoint(52.378, 4.9))

        fun route(via: GeoPoint, km: Double, min: Double) =
            Route(listOf(GeoPoint(52.09, 5.12), via, GeoPoint(52.378, 4.9)), emptyList(), km * 1_000, min * 60, to)
        return RoutePreviewState(
            step = step,
            destination = to,
            choices =
                listOf(
                    RouteChoice("Snelste", route(GeoPoint(52.2, 4.98), 46.0, 48.0)),
                    RouteChoice("Eco", route(GeoPoint(52.24, 5.06), 44.0, 52.0)),
                    RouteChoice("Kortste", route(GeoPoint(52.22, 4.9), 41.0, 55.0)),
                ),
            loading = false,
            vehicles =
                listOf(
                    Vehicle("golf", "Golf", type = VehicleType.CAR, drive = Drive.PETROL),
                    Vehicle("camper", "Camper", type = VehicleType.CAMPER),
                ),
            activeVehicleId = "golf",
            stops =
                listOf(
                    Place("Shell Breukelen", "A2", GeoPoint(52.17, 5.0)),
                    Place("Bakkerij Bart", "Amstelveen", GeoPoint(52.3, 4.86)),
                ),
        )
    }

    @Test
    fun routeCurvy() =
        shoot("route-bochtig") {
            val to = Place("Hohe Acht", "Adenau", GeoPoint(50.38, 7.0))

            fun route(km: Double, min: Double) =
                Route(
                    listOf(GeoPoint(50.30, 6.90), GeoPoint(50.34, 6.98), GeoPoint(50.38, 7.0)),
                    emptyList(),
                    km * 1_000,
                    min * 60,
                    to,
                )
            RoutePreviewScreen(
                state =
                    RoutePreviewState(
                        step = PlanStep.ROUTE,
                        destination = to,
                        choices = listOf(RouteChoice("Snelste", route(21.0, 19.0))),
                        loading = false,
                        curvyOffered = true,
                        curvyTab = true,
                        curvyLevel = CurvyLevel.VERY,
                        curvyRoutes =
                            mapOf(
                                CurvyLevel.CURVY to route(26.0, 27.0),
                                CurvyLevel.VERY to route(31.0, 35.0),
                            ),
                    ),
                showSimulate = false,
                onBack = {},
                onRetry = {},
                onStart = {},
                now = java.time.LocalTime.of(8, 30),
            )
        }

    @Test
    fun placeDetails() =
        shoot("laadpunt-details") {
            val t = BrumiTheme.current
            val place =
                MapPlace(
                    "a",
                    PlaceKind.CHARGING,
                    GeoPoint(52.087, 5.15),
                    "Fastned",
                    3,
                    8,
                    300,
                    0.69,
                    mapOf(Connector.CCS2 to 300, Connector.CHADEMO to 50, Connector.TYPE2 to 22),
                    address = "Waterlinieweg 2, Utrecht",
                    title = "Fastned Galgenwaard",
                    tariff =
                        ChargingTariff(
                            perKwh = 0.69,
                            perSession = 0.35,
                            idlePerHour = 6.0,
                            idleAfterMinutes = 60,
                        ),
                )
            PlaceDetailsPage(place, GeoPoint(52.09, 5.12), "Navigeer hierheen", onPrimary = {}, onClose = {})
        }

    @Test
    fun fuelDetails() =
        shoot("tankstation-details") {
            val place =
                MapPlace(
                    "f",
                    PlaceKind.FUEL,
                    GeoPoint(52.087, 5.15),
                    "Shell",
                    address = "Waterlinieweg 1, Utrecht",
                    title = "Shell Galgenwaard",
                    fuels = setOf(FuelType.PETROL, FuelType.DIESEL, FuelType.LPG),
                )
            PlaceDetailsPage(place, GeoPoint(52.09, 5.12), "Navigeer hierheen", onPrimary = {}, onClose = {})
        }

    @Test
    fun searchCharging() =
        shoot("zoeken-laden") {
            val origin = GeoPoint(52.09, 5.12)
            val fast = Place("Fastned Galgenwaard", "Waterlinieweg 2, Utrecht", GeoPoint(52.087, 5.15))
            val street = Place("Laadpunt", "Biltstraat 12, Utrecht", GeoPoint(52.093, 5.13))
            val unknown = Place("Laadplein Papendorp", "Papendorpseweg, Utrecht", GeoPoint(52.07, 5.09))
            SearchScreen(
                query = "",
                state =
                    SearchUiState(
                        results = listOf(fast, street, unknown),
                        origin = origin,
                        charging =
                            mapOf(
                                fast to MapPlace("a", PlaceKind.CHARGING, fast.point, "Fastned", 3, 8, 300, 0.69),
                                street to MapPlace("b", PlaceKind.CHARGING, street.point, "Vattenfall", 0, 2, 11, 0.42),
                            ),
                    ),
                onQuery = {},
                onBack = {},
                onPick = {},
                mode = SearchMode(category = PlaceCategory.CHARGING),
            )
        }

    @Test
    fun navigationCity() = shoot("navigatie-stad") { Navigation(4) }

    @Test
    fun navigationMatrix() = shoot("navigatie-matrixbord") { Navigation(1) }

    @Test
    fun navigationFolded() = shoot("navigatie-ingeklapt") { Navigation(1, collapsed = true) }

    @Test
    fun reportDone() =
        shoot("melden-subtype") { Navigation(0, reportDone = ReportDone(ReportType.SPEED_CAMERA, "x", "Mobiel")) }

    @Test
    fun navigationSection() = shoot("navigatie-trajectcontrole") { Navigation(5) }

    @Test
    fun navigationQuestion() =
        shoot("navigatie-vraag") { Navigation(4, toast = ToastMessage("Flitser nog aanwezig?", "Staat er nog", "Weg")) }

    @Test
    fun navigationHazardReroute() = shoot("navigatie-flitser-omleiding") { Navigation(2) }

    @Test
    fun navigationExitLanes() = shoot("navigatie-afrit-rijstroken") { Navigation(3) }

    @Test
    fun navigationReport() = shoot("melden") { Navigation(0, reportOpen = true) }

    /** In Germany the camera, police and average-speed tiles are gone and the camera warning is hidden. */
    @Test
    fun navigationReportGermany() = shoot("melden-duitsland") { Navigation(2, reportOpen = true, germany = true) }

    @Test
    fun navigationOverview() = shoot("route-overzicht") { Navigation(4, overview = SAMPLE_OVERVIEW) }

    @Test
    fun menu() = shoot("menu") { Menu(MenuPage.MAIN) }

    @Test
    fun menuDisplay() = shoot("menu-weergave") { Menu(MenuPage.DISPLAY) }

    @Test
    fun menuAbout() = shoot("menu-over") { Menu(MenuPage.ABOUT) }

    @Test
    fun menuVehicles() = shoot("menu-voertuigen") { Menu(MenuPage.VEHICLES) }

    @Test
    fun menuVehicle() = shoot("menu-voertuig") { Menu(MenuPage.VEHICLE) }

    @Test
    fun menuLorry() = shoot("menu-voertuig-vrachtwagen") { Menu(MenuPage.VEHICLE, vehicles = listOf(SAMPLE_LORRY)) }

    @Test
    fun menuStops() =
        shoot("menu-tussenstops") {
            Menu(
                MenuPage.STOPS,
                stops =
                    listOf(
                        Place("Shell Breukelen", "A2", GeoPoint(52.17, 5.0)),
                        Place("Bakkerij Bart", "Amstelveen", GeoPoint(52.3, 4.86)),
                    ),
            )
        }

    @Test
    fun menuPlaces() = shoot("menu-plaatsen") { Menu(MenuPage.PLACES) }

    @Test
    fun menuVoice() = shoot("menu-instructies") { Menu(MenuPage.VOICE) }

    @Test
    fun menuWarnings() = shoot("menu-waarschuwingen") { Menu(MenuPage.WARNINGS) }

    @Test
    fun menuWarning() = shoot("menu-waarschuwing") { Menu(MenuPage.WARNING) }

    @Test
    fun menuWarningRoadwork() =
        shoot("menu-waarschuwing-werk") { Menu(MenuPage.WARNING, warning = ReportType.ROADWORK) }

    @Test
    fun menuWarningSection() =
        shoot("menu-waarschuwing-traject") { Menu(MenuPage.WARNING, warning = ReportType.AVERAGE_SPEED_CHECK) }

    @Test
    fun menuMap() = shoot("menu-kaart") { Menu(MenuPage.MAP) }

    @Test
    fun searchMyPlaces() =
        shoot("zoeken") {
            SearchScreen(
                query = "",
                state =
                    SearchUiState(
                        origin = GeoPoint(52.09, 5.12),
                        myPlaces =
                            SAMPLE_MY_PLACES.filter {
                                it.place !=
                                    null
                            },
                        canAddPlace = true,
                    ),
                onQuery = {},
                onBack = {},
                onPick = {},
                onAddPlace = {},
            )
        }

    @Composable
    private fun Menu(
        page: MenuPage,
        warning: ReportType = ReportType.SPEED_CAMERA,
        vehicles: List<Vehicle> = SAMPLE_VEHICLES,
        stops: List<Place> = emptyList(),
    ) {
        MenuScreen(
            MenuUiState(
                themes = registry.themes,
                selectedThemeId = themeId,
                dayNightMode = DayNightMode.SUN,
                spokenInstructions = true,
                avoidMotorways = false,
                askReportConfirmation = true,
                navigating = true,
                avoidTolls = true,
                showCharging = true,
                showFuel = true,
                home = Place("Thuis", "Biltstraat 120, Utrecht", GeoPoint(52.093, 5.135)),
                appVersion = "0.1.11",
                vehicles = vehicles,
                activeVehicleId = vehicles.first().id,
                myPlaces = SAMPLE_MY_PLACES,
                stops = stops,
            ),
            MenuActions(),
            initialPage = page,
            initialWarning = warning,
        )
    }

    @Composable
    private fun Navigation(
        step: Int,
        reportOpen: Boolean = false,
        overview: RouteOverview? = null,
        germany: Boolean = false,
        toast: ToastMessage? = null,
        reportDone: ReportDone? = null,
        collapsed: Boolean = false,
    ) {
        NavigationScreen(
            NavigationScreenState(
                nav = DemoNavigation.steps[step],
                sound = SoundMode.NORMAL,
                showTraffic = true,
                reportOpen = reportOpen,
                overview = overview,
                enforcementRestricted = germany,
                reportDone = reportDone,
                instructionCollapsed = collapsed,
                autoClose = false,
                toast =
                    toast
                        ?: if (step == 0 &&
                            !reportOpen &&
                            reportDone == null
                        ) {
                            ToastMessage("Route naar Werk gestart")
                        } else {
                            null
                        },
            ),
            NavigationActions(onAddStop = {}),
        )
    }

    companion object {
        /** Pairs of drawings tried before recording gives up. */
        private const val RECORD_TRIES = 4

        private val SAMPLE_RECENT =
            listOf(
                RecentDestination(1, "Werk", "Stationsweg 12, Houten", 52.03, 5.17, 1_765_000_000_000, 21_400),
                RecentDestination(2, "Sportschool", "Kanaalweg 3, Utrecht", 52.08, 5.10, 1_764_900_000_000, 6_200),
            )

        private val SAMPLE_OVERVIEW =
            RouteOverview(
                destination = "Werk",
                eta = DemoNavigation.steps[4].eta,
                rows =
                    listOf(
                        OverviewRow("Sla linksaf", "Stationsweg", 300, "left"),
                        OverviewRow("Neem op de rotonde de tweede afslag", "N201", 1_200, "roundabout"),
                        OverviewRow("Neem afrit 16", "richting Houten", 4_600, "exit_right"),
                        OverviewRow("Werk", "Bestemming", 6_100, "arrive"),
                    ),
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} nacht={1} liggend={2}")
        fun params(): List<Array<Any>> {
            val themes = FULL
            val full =
                themes.flatMap { theme ->
                    listOf(false, true).flatMap { night ->
                        listOf(false, true).map { land -> arrayOf<Any>(theme, night, land) }
                    }
                }
            // Read from the catalogue file: the test parameters are made before the app exists.
            val catalogue = java.io.File("../core-theme/src/main/assets/brumi-themes/index.json").readText()
            val others =
                Regex(""""([a-z0-9-]+)"""")
                    .findAll(catalogue)
                    .map { it.groupValues[1] }
                    .filter {
                        it !=
                            "themes" &&
                            it !in FULL
                    }.toList()
            return full +
                others.flatMap { theme -> listOf(false, true).map { night -> arrayOf<Any>(theme, night, false) } }
        }

        /** Themes with their own screen parts: every screen, day and night, portrait and landscape. */
        private val FULL =
            listOf(
                "brumi",
                "brumi-nacht",
                "pixel-rpg",
                "retro-arcade",
                "steampunk",
                "cyberpunk",
            )

        /** Screens shot for every other theme (portrait). */
        private val GALLERY = setOf("start", "navigatie-stad", "melden")
    }
}

private val SAMPLE_MY_PLACES =
    listOf(
        MyPlace(
            "home",
            "Thuis",
            "home",
            Place("Biltstraat 120", "3572 BK Utrecht", GeoPoint(52.093, 5.135)),
            uses = 12,
        ),
        MyPlace(
            "sport",
            "Sportschool",
            "sport",
            Place("Basic-Fit", "Kanaalweg 10, Utrecht", GeoPoint(52.08, 5.1)),
            uses = 7,
        ),
        MyPlace("mum", "Mama", "heart", Place("Dorpsstraat 4", "3981 EA Bunnik", GeoPoint(52.066, 5.198)), uses = 3),
        MyPlace("work", "Werk", "work"),
    )

private val SAMPLE_LORRY =
    Vehicle(
        "lorry",
        "DAF XF",
        "BX-12-YZ",
        VehicleType.TRUCK,
        Drive.DIESEL,
        heightM = 4.0,
        widthM = 2.55,
        lengthM = 16.5,
        weightT = 32.0,
        axleLoadT = 11.5,
        hazmat = true,
    )

private val SAMPLE_VEHICLES =
    listOf(
        Vehicle(
            "ev",
            "Tesla Model 3",
            "AB-123-C",
            VehicleType.CAR,
            Drive.ELECTRIC,
            setOf(Connector.CCS2, Connector.TYPE2),
        ),
        Vehicle("bus", "Camper", "VZ-99-XY", VehicleType.CAMPER, Drive.DIESEL),
    )
