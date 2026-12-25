package app.brumi.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.brumi.BuildConfig
import app.brumi.core.data.history.HistoryRepository
import app.brumi.core.data.history.RecentDestination
import app.brumi.core.data.history.RecentDestinationDao
import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.places.MapPlacesLoader
import app.brumi.core.data.road.TrafficFeed
import app.brumi.core.data.routing.RoutePreference
import app.brumi.core.data.search.LinkResolver
import app.brumi.core.data.search.PlaceSearch
import app.brumi.core.data.settings.AppSettings
import app.brumi.core.data.settings.MyPlace
import app.brumi.core.data.settings.SavedPlace
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.data.update.AvailableUpdate
import app.brumi.core.data.update.UpdateCheck
import app.brumi.core.model.DayNightMode
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Hazard
import app.brumi.core.model.MapArea
import app.brumi.core.model.MapItem
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.PoiKind
import app.brumi.core.model.ReportType
import app.brumi.core.model.RoadClosure
import app.brumi.core.model.SectionCheck
import app.brumi.core.model.SoundMode
import app.brumi.core.model.SoundStyle
import app.brumi.core.model.VoiceDetail
import app.brumi.core.model.WarningPrefs
import app.brumi.core.model.WarningSound
import app.brumi.core.navigation.HazardAlerts
import app.brumi.core.navigation.TrackReplay
import app.brumi.core.navigation.VoiceGuide
import app.brumi.trip.IncomingLinks
import app.brumi.trip.LocationSource
import app.brumi.trip.NavigationSession
import app.brumi.trip.TripRepository
import app.brumi.trip.VoiceSpeaker
import app.brumi.ui.components.ClosureInfo
import app.brumi.update.ApkInstaller
import app.brumi.update.InstallState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.round

/** A point chosen on the map; [place] is null while its address is being looked up. */
data class ChosenLocation(val point: GeoPoint, val place: Place?)

/** App-wide state: settings (theme, day/night, toggles) and history. Shared by all phone screens. */
@HiltViewModel
class AppViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        private val historyRepository: HistoryRepository,
        private val location: LocationSource,
        private val trip: TripRepository,
        private val search: PlaceSearch,
        private val resolver: LinkResolver,
        val links: IncomingLinks,
        private val traffic: TrafficFeed,
        private val session: NavigationSession,
        private val updates: UpdateCheck,
        private val installer: ApkInstaller,
        private val placesLoader: MapPlacesLoader,
        private val speaker: VoiceSpeaker,
    ) : ViewModel() {
        val installState: StateFlow<InstallState> = installer.state
        val installConfirm: StateFlow<Intent?> = installer.confirm

        fun confirmShown() = installer.confirmShown()

        /** Installed "by Play" (for Android Auto): the app must not install updates itself. */
        val installedByPlay: Boolean = installer.installedByPlay()

        /** "Nu niet": only offered when the app cannot install the update itself. */
        fun dismissUpdate() {
            update.value = null
        }

        /** Downloads and installs the APK of [update]. */
        fun install(update: AvailableUpdate) {
            val url = update.apkUrl ?: return
            viewModelScope.launch { installer.install(url) }
        }

        /**
         * A newer release on GitHub, checked once at start; while set, the app asks to update first. Never while a
         * trip is running (on the phone or in the car): then it waits until the trip has ended.
         */
        private val update = MutableStateFlow<AvailableUpdate?>(null)
        val availableUpdate: StateFlow<AvailableUpdate?> =
            combine(update, session.run) { newer, run -> newer.takeIf { run == null } }
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)

        init {
            viewModelScope.launch { update.value = updates.newerThan(BuildConfig.VERSION_NAME) }
        }

        /** "Navigatie stoppen" in the menu: ends the trip on the phone and the car screen. */
        fun stopTrip() = session.stop()

        val reportAsked: StateFlow<Boolean> = session.reportAsked

        val tripRunning: StateFlow<Boolean> =
            session.run.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, session.run.value != null)

        /** Own position for the home map; a demo point when unknown or outside the region. */
        val position: StateFlow<GeoPoint?> =
            location
                .fixes()
                .map { if (LocationSource.inRegion(it.point)) it.point else location.startPoint().point }
                .onStart { emit(location.startPoint().point) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        val unfinished: StateFlow<Place?> = trip.unfinished

        /** Number of points in the loaded GPS track (developer setting), 0 when none. */
        private val track = MutableStateFlow(trip.replayTrack?.size ?: 0)
        val trackPoints: StateFlow<Int> = track

        fun loadTrack(gpx: String) {
            val points = TrackReplay.parseGpx(gpx)
            trip.replayTrack = points.takeIf { it.size >= 2 }
            track.value = trip.replayTrack?.size ?: 0
        }

        fun dismissResume() = trip.markUnfinished(null)

        val stops: StateFlow<List<Place>> = trip.stops

        fun removeStop(place: Place) = trip.removeStop(place)

        fun moveStop(place: Place, by: Int) = trip.moveStop(place, by)

        fun planTo(place: Place) {
            trip.destination = place
            trip.route = null
            trip.clearStops(notify = false)
        }

        /** Null until the settings have been read, so the first frame never shows the wrong theme. */
        val settings: StateFlow<AppSettings?> =
            settingsRepository.settings
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)

        /**
         * Traffic layer around the own position for the home map, while the traffic button is on. Refetched every
         * minute and when the position moves to another 0.1° cell.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        val trafficGeoJson: StateFlow<String?> =
            combine(
                position
                    .filterNotNull()
                    .map {
                        GeoPoint(
                            round(it.lat * 10) / 10,
                            round(it.lon * 10) / 10,
                        )
                    }.distinctUntilChanged(),
                settingsRepository.settings.map { it.showTraffic }.distinctUntilChanged(),
            ) { cell, show -> cell.takeIf { show && traffic.available } }
                .flatMapLatest { cell ->
                    if (cell == null) {
                        flowOf<String?>(null)
                    } else {
                        flow<String?> {
                            while (true) {
                                try {
                                    emit(traffic.area(cell.lon - 0.4, cell.lat - 0.25, cell.lon + 0.4, cell.lat + 0.25))
                                } catch (_: ServiceException) {
                                    // Keep the last layer.
                                }
                                delay(60_000)
                            }
                        }
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        /**
         * Closures and roadworks around the own position, always on the home map (not only with the traffic layer).
         * Refetched every five minutes and when the position moves to another 0.1° cell.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        val closures: StateFlow<List<RoadClosure>> =
            position
                .filterNotNull()
                .map { GeoPoint(round(it.lat * 10) / 10, round(it.lon * 10) / 10) }
                .distinctUntilChanged()
                .flatMapLatest { cell ->
                    flow {
                        if (!traffic.available) return@flow
                        while (true) {
                            try {
                                emit(traffic.closures(cell.lon - 0.4, cell.lat - 0.25, cell.lon + 0.4, cell.lat + 0.25))
                            } catch (_: ServiceException) {
                                // Keep the last ones.
                            }
                            delay(CLOSURES_REFRESH_MS)
                        }
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val recent: StateFlow<List<RecentDestination>> =
            historyRepository
                .recent()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val allHistory: StateFlow<List<RecentDestination>> =
            historyRepository
                .recent(limit = RecentDestinationDao.KEEP_RECENT)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        fun clearHistory() = launch { historyRepository.clear() }

        fun deleteHistory(id: Long) = launch { historyRepository.delete(id) }

        /** A closure or roadworks tapped on the free map, with its road once known. */
        private val closureInfo = MutableStateFlow<ClosureInfo?>(null)
        val selectedClosure: StateFlow<ClosureInfo?> = closureInfo

        fun selectClosure(closure: RoadClosure?) {
            closureInfo.value = closure?.let { ClosureInfo(it) }
            closure ?: return
            viewModelScope.launch {
                val place =
                    try {
                        search.reverse(closure.point)
                    } catch (_: ServiceException) {
                        null
                    }
                if (closureInfo.value?.closure == closure) {
                    val road = place?.let { listOf(it.name, it.detail).filter(String::isNotBlank).joinToString(", ") }
                    closureInfo.value = ClosureInfo(closure, road?.ifBlank { null }, lookingUp = false)
                }
            }
        }

        /** The point chosen with a long press, with its address once known. */
        private val chosen = MutableStateFlow<ChosenLocation?>(null)
        val chosenLocation: StateFlow<ChosenLocation?> = chosen

        fun choose(point: GeoPoint?) {
            chosen.value = point?.let { ChosenLocation(it, null) }
            point ?: return
            viewModelScope.launch {
                val address =
                    try {
                        search.reverse(point)
                    } catch (_: ServiceException) {
                        null
                    }
                if (chosen.value?.point == point) {
                    chosen.value = ChosenLocation(point, address ?: Place(LinkResolver.coordinates(point), "", point))
                }
            }
        }

        /** Resolves a link from another app into a destination; [onReady] is called when the route can be planned. */
        fun openLink(text: String, onReady: () -> Unit, onFailed: (String) -> Unit) {
            links.consume()
            viewModelScope.launch {
                val place =
                    try {
                        resolver.resolve(text, location.startPoint().point)
                    } catch (e: ServiceException) {
                        onFailed(e.message ?: "Adres niet gevonden")
                        return@launch
                    }
                if (place == null) {
                    onFailed("Dit adres kon Brumi niet vinden")
                } else {
                    planTo(place)
                    onReady()
                }
            }
        }

        fun setSavedPlace(which: SavedPlace, place: Place?) = launch { settingsRepository.setSavedPlace(which, place) }

        fun setAvoidTolls(on: Boolean) = launch { settingsRepository.setAvoidTolls(on) }

        fun setAvoidFerries(on: Boolean) = launch { settingsRepository.setAvoidFerries(on) }

        fun setAvoidEnforcement(on: Boolean) = launch { settingsRepository.setAvoidEnforcement(on) }

        fun setSpeedMargin(kmh: Int) = launch { settingsRepository.setSpeedMargin(kmh) }

        fun setSpeedWarningSound(on: Boolean) = launch { settingsRepository.setSpeedWarningSound(on) }

        fun setSimulationSpeed(factor: Float) = launch { settingsRepository.setSimulationSpeed(factor) }

        fun setTheme(id: String) = launch { settingsRepository.setTheme(id) }

        fun setDayNightMode(mode: DayNightMode) = launch { settingsRepository.setDayNightMode(mode) }

        fun setSpokenInstructions(on: Boolean) = launch { settingsRepository.setSpokenInstructions(on) }

        fun setSoundMode(mode: SoundMode) = launch { settingsRepository.setSoundMode(mode) }

        fun setBrightInstructions(on: Boolean) = launch { settingsRepository.setBrightInstructions(on) }

        fun setLaneGuidance(on: Boolean) = launch { settingsRepository.setLaneGuidance(on) }

        fun setAvoidMotorways(on: Boolean) = launch { settingsRepository.setAvoidMotorways(on) }

        fun setAskReportConfirmation(on: Boolean) = launch { settingsRepository.setAskReportConfirmation(on) }

        fun setShowTraffic(on: Boolean) = launch { settingsRepository.setShowTraffic(on) }

        fun setShowCharging(on: Boolean) = launch { settingsRepository.setShowCharging(on) }

        fun setShowFuel(on: Boolean) = launch { settingsRepository.setShowFuel(on) }

        fun setThemedAppIcon(on: Boolean) = launch { settingsRepository.setThemedAppIcon(on) }

        fun setSatellite(on: Boolean) = launch { settingsRepository.setSatellite(on) }

        fun setMap3d(on: Boolean) = launch { settingsRepository.setMap3d(on) }

        fun setOnMap(items: Set<MapItem>, on: Boolean) = launch { settingsRepository.setOnMap(items, on) }

        fun setPoi(kind: PoiKind, on: Boolean) = launch { settingsRepository.setPoi(kind, on) }

        /** The chosen theme's instrument for the warning sounds. */
        fun useSoundStyle(style: SoundStyle) {
            speaker.soundStyle = style
        }

        fun setVoiceDetail(detail: VoiceDetail) = launch { settingsRepository.setVoiceDetail(detail) }

        fun setWarnings(warnings: WarningPrefs) = launch { settingsRepository.setWarnings(warnings) }

        /** The tone for driving too fast, as it sounds during a trip. */
        fun previewSpeeding() {
            speaker.hush()
            speaker.beep()
        }

        /** The sample prompts of [detail], spoken as during a trip. */
        fun previewVoice(detail: VoiceDetail) {
            speaker.hush()
            speaker.speak(VoiceGuide.examples(detail).joinToString(" "))
        }

        /**
         * A [type] warning 500 m ahead with the driver's [sound]: the same tone and spoken line as on the way
         * (cameras with a limit of 100).
         */
        fun previewWarning(
            type: ReportType,
            sound: WarningSound,
        ) {
            // A new sample cuts off the one still playing.
            speaker.hush()
            val camera = type == ReportType.SPEED_CAMERA || type == ReportType.AVERAGE_SPEED_CHECK
            val hazard = Hazard(type, type.label, PREVIEW_DISTANCE_M, limitKmh = if (camera) PREVIEW_LIMIT else null)
            HazardAlerts
                .alert(hazard, speedKmh = 0, roadLimitKmh = null, marginKmh = 0, speakAll = true, choice = sound)
                ?.let { speaker.alert(it) }
        }

        /** The end of an average speed check, as it sounds after a section driven at 97 km/h. */
        fun previewSectionEnd(sound: WarningSound) {
            speaker.hush()
            HazardAlerts
                .sectionEnd(SectionCheck(PREVIEW_SECTION_M, PREVIEW_LIMIT, PREVIEW_AVERAGE, 0), sound)
                ?.let { speaker.alert(it) }
        }

        fun setRoutePreference(preference: RoutePreference) =
            launch {
                settingsRepository.setRoutePreference(
                    preference,
                )
            }

        fun saveMyPlace(place: MyPlace) = launch { settingsRepository.saveMyPlace(place) }

        fun removeMyPlace(id: String) = launch { settingsRepository.removeMyPlace(id) }

        fun moveMyPlace(id: String, by: Int) = launch { settingsRepository.moveMyPlace(id, by) }

        fun setTestRangeKm(km: Int) = launch { settingsRepository.setTestRangeKm(km) }

        fun saveVehicle(vehicle: app.brumi.core.model.Vehicle) = launch { settingsRepository.saveVehicle(vehicle) }

        fun removeVehicle(id: String) = launch { settingsRepository.removeVehicle(id) }

        fun setActiveVehicle(id: String?) = launch { settingsRepository.setActiveVehicle(id) }

        /** The part of the home map on screen, for the charging and fuel places. */
        private val mapArea = MutableStateFlow<MapArea?>(null)

        fun mapArea(area: MapArea) {
            mapArea.value = area
        }

        val places: StateFlow<List<MapPlace>> =
            placesLoader
                .places(mapArea)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        fun completeOnboarding() = launch { settingsRepository.setOnboardingDone() }

        private fun launch(block: suspend () -> Unit) {
            viewModelScope.launch { block() }
        }
    }

private const val CLOSURES_REFRESH_MS = 5 * 60_000L

/** The sample warning in the settings: this far ahead, cameras with this limit. */
private const val PREVIEW_DISTANCE_M = 500
private const val PREVIEW_LIMIT = 100
private const val PREVIEW_AVERAGE = 97
private const val PREVIEW_SECTION_M = 4_200
