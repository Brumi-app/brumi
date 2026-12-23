package app.brumi.car

import app.brumi.core.map.MapSource
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.MapArea
import app.brumi.core.model.MapItem
import app.brumi.core.model.MapMark
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.PoiKind
import app.brumi.core.model.ReportType
import app.brumi.core.model.RerouteOffer
import app.brumi.core.model.Route
import app.brumi.core.model.SoundMode
import app.brumi.core.model.ToastMessage
import app.brumi.core.model.VehicleEnergy
import app.brumi.core.navigation.NavigationUpdate
import app.brumi.core.theme.ThemeSpec
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * What the car screen needs from the app: the chosen theme, places, route planning and the one shared trip.
 * Implemented by the phone app, so phone and car always show the same trip.
 */
interface CarBridge {
    /** The theme chosen on the phone. Day or night follows the car. */
    val theme: StateFlow<ThemeSpec>
    val mapSource: MapSource

    /** What the driver took off the map, on the phone. */
    val mapHidden: Flow<Set<MapItem>> get() = flowOf(emptySet())

    /** Kinds of places on the map, chosen on the phone. */
    val mapPois: Flow<Set<PoiKind>> get() = flowOf(emptySet())

    /** Own position, or a demo point when unknown. */
    val position: StateFlow<GeoPoint>

    /** Thuis, Werk and recent destinations, for the start screen. */
    val shortcuts: Flow<List<CarPlace>>

    suspend fun search(query: String): List<Place>

    /** Route choices to [to] from the own position; the first is chosen. */
    suspend fun plan(to: Place): List<CarRouteChoice>

    /** Levels of curvy roads (Licht bochtig … Extreem bochtig); empty when the server plans no curvy routes. */
    val curvyLevels: List<CarCurvyLevel>

    /** The level chosen last, on the phone or in the car. */
    suspend fun curvyLevel(): CarCurvyLevel?

    /**
     * The curvy route at [level] to the destination of the last [plan], remembering the level; null when it
     * goes no real other way than the fastest route, or fails.
     */
    suspend fun curvy(level: CarCurvyLevel): CarRouteChoice?

    /** The driver picked [route] in the route preview. */
    fun choose(route: Route)

    /** Starts the trip along the chosen route; [simulate] drives it by itself (for testing). */
    fun start(simulate: Boolean)

    /** The running trip, or null. */
    val trip: Flow<CarTrip?>

    /** The car screen shows the trip; without any screen left the trip stops. */
    fun attach()

    fun detach()

    fun stop()

    /** Report types allowed here: no speed cameras or police in Germany. */
    fun reportTypes(): List<ReportType>

    fun report(type: ReportType)

    /** Main and second action of the current message ("Staat er nog" / "Weg", "Ongedaan maken"). */
    fun toastPrimary()

    fun toastSecondary()

    fun toastShown()

    fun acceptReroute()

    fun dismissReroute()

    /** Where the sound button stands: off, or spoken with a level of detail. */
    val sound: StateFlow<SoundMode>

    /** Steps to the next [SoundMode]. */
    fun toggleSound()

    /** True in debug builds: the route preview offers a simulated drive. */
    val canSimulate: Boolean

    /** Themes to choose from in the car's menu, the same list as on the phone. */
    val themes: List<ThemeSpec>

    fun selectTheme(id: String)

    /** Stops on the way of the running trip. */
    val stops: StateFlow<List<Place>>

    /** Kinds of stop offered along the route (Tanken, Laden, Parkeren). */
    val stopCategories: List<CarStopCategory>

    /** Places of [category] ahead on the running trip's route. */
    suspend fun alongRoute(category: CarStopCategory): List<Place>

    /** Adds a stop to the running trip; it plans again, as on the phone. */
    fun addStop(place: Place)

    fun clearStops()

    /** What the car reports about its battery or tank and range; null when it stops reporting. */
    fun reportEnergy(energy: VehicleEnergy?)

    /** Range against [route] ("Actieradius 180 km: te weinig voor deze rit"), or null without range. */
    suspend fun energyAdvice(route: Route): CarEnergyAdvice?

    /** Plans charging or fuel stops on [route] and returns the route through them. */
    suspend fun planEnergyStops(route: Route): List<CarRouteChoice>

    /** Charging locations and fuel stations for the part of the map on screen, as the phone's settings ask. */
    val places: Flow<List<MapPlace>>

    /** The car's map came to rest showing [area]. */
    fun mapArea(area: MapArea)
}

/** [action] ("Laadstop inplannen") is set when a stop is needed and none is planned. */
data class CarEnergyAdvice(val text: String, val action: String?, val stops: List<String> = emptyList())

data class CarPlace(val label: String, val place: Place, val iconKey: String)

data class CarStopCategory(val id: String, val label: String, val iconKey: String)

/** [detail] says more than the duration and distance ("Zeer bochtig · 2,1× zo bochtig"). */
data class CarRouteChoice(val label: String, val route: Route, val detail: String? = null)

data class CarCurvyLevel(val id: String, val label: String, val description: String)

data class CarTrip(
    val route: Route,
    val update: NavigationUpdate?,
    val marks: List<MapMark>,
    val traffic: String?,
    val showTraffic: Boolean,
    val toast: ToastMessage?,
    val reroute: RerouteOffer?,
    val arrived: Boolean,
)

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CarEntryPoint {
    fun bridge(): CarBridge
}
