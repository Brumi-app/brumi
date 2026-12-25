package app.brumi.trip

import app.brumi.core.data.road.RoadReports
import app.brumi.core.data.road.TrafficFeed
import app.brumi.core.data.routing.LaneSource
import app.brumi.core.data.routing.Router
import app.brumi.core.data.routing.SpeedLimits
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.ui.navigation.LiveNavigationState
import app.brumi.ui.navigation.NavigationRun
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one trip of the app, shared by the phone screen and the car screen: starting on the phone and then
 * plugging in the car (or the other way round) keeps the same trip running. Screens [attach] while they show
 * the trip; the trip ends with [stop], or when the last screen lets go.
 */
@Singleton
class NavigationSession
    @Inject
    constructor(
        private val trip: TripRepository,
        private val router: Router,
        private val speedLimits: SpeedLimits,
        private val laneSource: LaneSource,
        private val location: LocationSource,
        private val speaker: VoiceSpeaker,
        private val foreground: TripForeground,
        private val settings: SettingsRepository,
        private val reports: RoadReports,
        private val trafficFeed: TrafficFeed,
        private val energyStore: VehicleEnergyStore,
        private val energyStops: EnergyStops,
    ) {
        private val _run = MutableStateFlow<NavigationRun?>(null)
        val run: StateFlow<NavigationRun?> = _run

        private val reportWanted = MutableStateFlow(false)

        /** "Melden" pressed in the notification: the trip screen still has to come up with its report panel. */
        val reportAsked: StateFlow<Boolean> = reportWanted
        private var scope: CoroutineScope? = null
        private val holders = mutableSetOf<String>()

        @OptIn(ExperimentalCoroutinesApi::class)
        val state: Flow<LiveNavigationState?> = _run.flatMapLatest { it?.state ?: flowOf(null) }

        /** Starts a trip along [TripRepository.route] unless one is already running. */
        fun start(mode: TripMode) {
            if (_run.value != null) return
            val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + keepGoing("de rit"))
            scope = s
            _run.value =
                NavigationRun(
                    mode,
                    s,
                    trip,
                    router,
                    speedLimits,
                    laneSource,
                    location,
                    speaker,
                    foreground,
                    settings,
                    reports,
                    trafficFeed,
                    energyStore,
                    energyStops,
                )
            // A real trip to one of my places makes it come first in the suggestions; counted on the phone only.
            val to = trip.destination?.point
            if (mode == TripMode.GPS && to != null) s.launch { settings.countTripTo(to) }
        }

        fun attach(holder: String) {
            holders += holder
        }

        /** A screen no longer shows the trip; without any screen left the trip stops. */
        fun detach(holder: String) {
            holders -= holder
            if (holders.isEmpty()) stop()
        }

        fun askReport() {
            if (_run.value != null) reportWanted.value = true
        }

        fun reportShown() {
            reportWanted.value = false
        }

        fun stop() {
            val r = _run.value ?: return
            _run.value = null
            reportWanted.value = false
            r.close()
            scope?.cancel()
            scope = null
        }
    }
