package app.brumi.trip

import app.brumi.BuildConfig
import app.brumi.car.CarBridge
import app.brumi.car.CarCurvyLevel
import app.brumi.car.CarEnergyAdvice
import app.brumi.car.CarPlace
import app.brumi.car.CarRouteChoice
import app.brumi.car.CarStopCategory
import app.brumi.car.CarTrip
import app.brumi.core.data.history.HistoryRepository
import app.brumi.core.data.history.RecentDestination
import app.brumi.core.data.network.ServiceEndpoints
import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.places.MapPlacesLoader
import app.brumi.core.data.routing.CurvyLevel
import app.brumi.core.data.routing.RoutePlanner
import app.brumi.core.data.routing.RoutePreference
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.data.search.PlaceSearch
import app.brumi.core.data.search.alongRoute
import app.brumi.core.data.settings.AppSettings
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.data.settings.routeOptions
import app.brumi.core.map.MapSource
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Germany
import app.brumi.core.model.MapArea
import app.brumi.core.model.MapItem
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.PoiKind
import app.brumi.core.model.ReportType
import app.brumi.core.model.Route
import app.brumi.core.model.SoundMode
import app.brumi.core.model.VehicleEnergy
import app.brumi.core.theme.ThemeRegistry
import app.brumi.core.theme.ThemeSpec
import app.brumi.core.theme.with3d
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** The phone app's side of Android Auto: the same settings, places and the same [NavigationSession]. */
@Singleton
class PhoneCarBridge
    @Inject
    constructor(
        private val themeRegistry: ThemeRegistry,
        private val settings: SettingsRepository,
        endpoints: ServiceEndpoints,
        private val location: LocationSource,
        private val history: HistoryRepository,
        private val placeSearch: PlaceSearch,
        private val planner: RoutePlanner,
        private val tripRepository: TripRepository,
        private val session: NavigationSession,
        private val energyStore: VehicleEnergyStore,
        private val energyStops: EnergyStops,
        placesLoader: MapPlacesLoader,
    ) : CarBridge {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + keepGoing("de auto"))
        private val current = settings.settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())

        override val theme: StateFlow<ThemeSpec> =
            current
                .map { s ->
                    themeRegistry[s.themeId].let { if (s.map3d) it.with3d() else it }
                }.stateIn(scope, SharingStarted.Eagerly, themeRegistry[null])

        override val mapHidden: Flow<Set<MapItem>> = current.map { it.mapHidden }

        override val mapPois: Flow<Set<PoiKind>> = current.map { it.mapPois }

        override val mapSource = MapSource(endpoints.tilesUrl, endpoints.glyphsUrl)

        override val position: StateFlow<GeoPoint> =
            flow {
                while (true) {
                    emit(location.startPoint().point)
                    delay(POSITION_REFRESH_MS)
                }
            }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), location.startPoint().point)

        override val shortcuts: Flow<List<CarPlace>> =
            combine(current, history.recent(limit = 8)) { s, recent ->
                listOfNotNull(
                    s.home?.let { CarPlace("Thuis", it, "home") },
                    s.work?.let { CarPlace("Werk", it, "work") },
                ) +
                    recent.map {
                        CarPlace(it.name, Place(it.name, it.address, GeoPoint(it.latitude, it.longitude)), "clock")
                    }
            }

        override suspend fun search(query: String): List<Place> = placeSearch.search(query, location.startPoint().point)

        override suspend fun plan(to: Place): List<CarRouteChoice> {
            tripRepository.destination = to
            tripRepository.route = null
            tripRepository.clearStops(notify = false)
            val options = settings.settings.first().routeOptions
            val from = location.startPoint().point
            val choices = planner.choices(from, to, options)
            planned = Planned(from, to, choices.firstOrNull()?.route)
            preferences = choices.map { it.route to it.preferences.firstOrNull() }
            return choices.map { CarRouteChoice(it.label, it.route) }
        }

        /** Where the last [plan] went from and to, and its fastest route, for the curvy route beside it. */
        private data class Planned(val from: GeoPoint, val to: Place, val fastest: Route?)

        private var planned: Planned? = null

        /**
         * The kind of each planned route, so a reroute on the way keeps to it. Found by the route object itself: the
         * car hands back the very route it was given, and comparing two routes point by point is costly.
         */
        private var preferences: List<Pair<Route, RoutePreference?>> = emptyList()

        override val curvyLevels: List<CarCurvyLevel>
            get() = if (planner.curvyAvailable) CurvyLevel.entries.map { it.forCar() } else emptyList()

        override suspend fun curvyLevel(): CarCurvyLevel? =
            settings.settings
                .first()
                .curvyLevel
                .forCar()
                .takeIf { planner.curvyAvailable }

        override suspend fun curvy(level: CarCurvyLevel): CarRouteChoice? {
            val p = planned ?: return null
            val fastest = p.fastest ?: return null
            val curvy = CurvyLevel.valueOf(level.id)
            settings.setCurvyLevel(curvy)
            val route = planner.curvy(p.from, p.to, settings.settings.first().routeOptions, curvy) ?: return null
            if (!withContext(Dispatchers.Default) { RoutePlanner.worthOffering(fastest, route) }) return null
            preferences = preferences + (route to RoutePreference.CURVY)
            val detail = listOfNotNull(curvy.label, RoutePlanner.curvinessLabel(fastest, route)).joinToString(" · ")
            return CarRouteChoice("Bochtig", route, detail)
        }

        private fun CurvyLevel.forCar() = CarCurvyLevel(name, label, description)

        override fun choose(route: Route) {
            tripRepository.route = route
            tripRepository.preference = preferences.firstOrNull { it.first === route }?.second
        }

        override fun start(simulate: Boolean) {
            val route = tripRepository.route ?: return
            val d = route.destination
            // Remembered on this device only, never on the server.
            scope.launch {
                history.add(
                    RecentDestination(
                        name = d.name,
                        address = d.detail,
                        latitude = d.point.lat,
                        longitude = d.point.lon,
                        visitedAtEpochMillis = System.currentTimeMillis(),
                        distanceMeters = route.lengthMeters.roundToInt(),
                    ),
                )
            }
            session.start(if (simulate) TripMode.SIMULATE else TripMode.GPS)
        }

        override val trip: Flow<CarTrip?> =
            combine(session.state, current) { s, settings ->
                val route = s?.route ?: return@combine null
                CarTrip(
                    route = route,
                    update = s.update,
                    marks = s.mapMarks,
                    traffic = s.trafficGeoJson,
                    showTraffic = settings.showTraffic,
                    toast = s.toast,
                    reroute = s.reroute,
                    arrived = s.arrived,
                )
            }

        override fun attach() = session.attach(HOLDER)

        override fun detach() = session.detach(HOLDER)

        override fun stop() = session.stop()

        override fun reportTypes(): List<ReportType> {
            val here =
                session.run.value
                    ?.state
                    ?.value
                    ?.update
                    ?.snapped ?: position.value
            return ReportType.reportable.filterNot { it.isEnforcement && Germany.enforcementRestricted(here) }
        }

        override fun report(type: ReportType) {
            session.run.value?.let {
                it.reported(type)
                // No subtype panel in the car: the report goes as it is.
                it.finishReport()
            }
        }

        override fun toastPrimary() {
            session.run.value?.toastPrimary()
        }

        override fun toastSecondary() {
            session.run.value?.toastSecondary()
        }

        /** The car shows a message once; it goes away after the same time as on the phone. */
        override fun toastShown() {
            val run = session.run.value ?: return
            val shown = run.state.value.toast ?: return
            scope.launch {
                delay(
                    if (shown.secondaryLabel != null) {
                        10_000
                    } else if (shown.undoLabel != null) {
                        6_000
                    } else {
                        3_500
                    },
                )
                if (run.state.value.toast == shown) run.toast(null)
            }
        }

        override fun acceptReroute() {
            session.run.value?.acceptReroute()
        }

        override fun dismissReroute() {
            session.run.value?.dismissReroute()
        }

        override val sound: StateFlow<SoundMode> =
            current.map { it.soundMode }.stateIn(scope, SharingStarted.Eagerly, SoundMode.NORMAL)

        override fun toggleSound() {
            scope.launch { settings.setSoundMode(current.value.soundMode.next()) }
        }

        override val canSimulate: Boolean = BuildConfig.DEBUG

        override val themes: List<ThemeSpec> get() = themeRegistry.themes

        override fun selectTheme(id: String) {
            scope.launch { settings.setTheme(id) }
        }

        override val stops: StateFlow<List<Place>> = tripRepository.stops

        /** The car's own map area: the car and the phone can show different parts of the map. */
        private val carArea = MutableStateFlow<MapArea?>(null)

        override val places: Flow<List<MapPlace>> = placesLoader.places(carArea)

        override fun mapArea(area: MapArea) {
            carArea.value = area
        }

        override val stopCategories: List<CarStopCategory> =
            PlaceCategory.entries.map { CarStopCategory(it.name, it.label, it.iconKey) }

        override suspend fun alongRoute(category: CarStopCategory): List<Place> {
            val kind = PlaceCategory.valueOf(category.id)
            val here = tripRepository.lastPosition ?: location.startPoint().point
            val route =
                session.run.value
                    ?.state
                    ?.value
                    ?.route ?: return placeSearch.nearby(kind, here)
            return placeSearch.alongRoute(kind, route.points, here)
        }

        override fun addStop(place: Place) = tripRepository.addStop(place)

        override fun clearStops() = tripRepository.clearStops()

        private companion object {
            const val HOLDER = "car"
            const val POSITION_REFRESH_MS = 5_000L
        }

        override fun reportEnergy(energy: VehicleEnergy?) = energyStore.report(energy)

        override suspend fun energyAdvice(route: Route): CarEnergyAdvice? {
            val e = energyStore.now() ?: return null
            val advice = EnergyAdvice(e, route.lengthMeters, tripRepository.energyStops.value)
            return CarEnergyAdvice(
                advice.text,
                advice.action.takeIf { advice.needsStop },
                advice.stops.map { it.label },
            )
        }

        override suspend fun planEnergyStops(route: Route): List<CarRouteChoice> {
            val e = energyStore.now() ?: throw ServiceException("Actieradius onbekend")
            val options = settings.settings.first().routeOptions
            val own = tripRepository.ownStops
            val stops = energyStops.plan(route, e, options, own)
            if (stops.isEmpty()) throw ServiceException("Geen geschikte ${e.stopWord} binnen 10 minuten van de route")
            tripRepository.setEnergyStops(stops, EnergyStops.ordered(route, own, stops))
            val planned =
                planner
                    .choices(route.points.first(), route.destination, options.copy(via = tripRepository.stops.value))
                    .take(1)
                    .map { CarRouteChoice(it.label, it.route) }
            planned.firstOrNull()?.let { tripRepository.route = it.route }
            return planned
        }
    }
