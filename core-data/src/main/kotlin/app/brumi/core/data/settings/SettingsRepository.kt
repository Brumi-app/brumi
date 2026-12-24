package app.brumi.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.brumi.core.data.routing.RoutePreference
import app.brumi.core.model.Connector
import app.brumi.core.model.DayNightMode
import app.brumi.core.model.Drive
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.MapItem
import app.brumi.core.model.Place
import app.brumi.core.model.PoiKind
import app.brumi.core.model.SoundMode
import app.brumi.core.model.Vehicle
import app.brumi.core.model.VehicleType
import app.brumi.core.model.VoiceDetail
import app.brumi.core.model.WarningPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** User settings, stored on the device only. */
data class AppSettings(
    /** Null means: use the default theme. */
    val themeId: String? = null,
    /** The app's icon in the launcher in the style of the theme. */
    val themedAppIcon: Boolean = true,
    val dayNightMode: DayNightMode = DayNightMode.SUN,
    val spokenInstructions: Boolean = true,
    val avoidMotorways: Boolean = false,
    val avoidTolls: Boolean = false,
    val avoidFerries: Boolean = false,
    val avoidEnforcement: Boolean = false,
    val askReportConfirmation: Boolean = true,
    val showTraffic: Boolean = true,
    /** Charging locations on the map (free points, power, price). */
    val showCharging: Boolean = false,
    /** Fuel stations on the map, with their brand. */
    val showFuel: Boolean = false,
    /** Aerial photos under the map, whatever the theme. */
    val satellite: Boolean = false,
    /** Buildings in 3D on the map. */
    val map3d: Boolean = false,
    /** What the driver took off the map. */
    val mapHidden: Set<MapItem> = emptySet(),
    /** Kinds of places from the map data on the map. */
    val mapPois: Set<PoiKind> = PoiKind.DEFAULT,
    /** Set after the first-run explanation (permissions and disclaimer) has been shown. */
    val onboardingDone: Boolean = false,
    val home: Place? = null,
    val work: Place? = null,
    /** km/h above the limit before the speed turns red. */
    val speedMarginKmh: Int = 2,
    /** Short tone when the driver goes over the limit plus margin. */
    val speedWarningSound: Boolean = true,
    /** Speed factor of "Simuleer rit" (developer setting). */
    val simulationSpeed: Float = 2f,
    /** Developer setting: a pretend electric car with this range (km) when no car tells its own; 0 is off. */
    val testRangeKm: Int = 0,
    /** The driver's vehicles, on the phone only. */
    val vehicles: List<Vehicle> = emptyList(),
    /** The vehicle driven now; null for none, and then the map shows every place. */
    val activeVehicleId: String? = null,
    /** The standard kind of route: the one chosen first and the one used when rerouting. */
    val routePreference: RoutePreference = RoutePreference.FASTEST,
    /** The last chosen level of curvy routes; also used when rerouting a curvy trip. */
    val curvyLevel: app.brumi.core.data.routing.CurvyLevel = app.brumi.core.data.routing.CurvyLevel.CURVY,
    /** How much the spoken instructions say. */
    val voiceDetail: VoiceDetail = VoiceDetail.NORMAL,
    /** Lane arrows before junctions (and the closer map that comes with them). */
    val laneGuidance: Boolean = true,
    /** The screen somewhat brighter while an instruction is shown large. */
    val brightInstructions: Boolean = true,
    /** Per kind of warning: on the map or not, and what the driver hears. */
    val warnings: WarningPrefs = WarningPrefs(),
    /** Thuis, Werk and the driver's own places, in the driver's order. */
    val myPlaces: List<MyPlace> = myPlaces(home, work, emptyList(), emptyList(), emptyMap()),
) {
    val activeVehicle: Vehicle? get() = vehicles.firstOrNull { it.id == activeVehicleId }

    /** Where the sound button on the map stands. */
    val soundMode: SoundMode get() = SoundMode.of(spokenInstructions, voiceDetail)
}

/** Which saved place. */
enum class SavedPlace(val label: String) { HOME("Thuis"), WORK("Werk") }

@Singleton
class SettingsRepository
    @Inject
    constructor(private val store: DataStore<Preferences>) {
        private val shared = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val settings: Flow<AppSettings> =
            store.data
                // A file that cannot be read now (storage trouble) gives the defaults instead of ending the app.
                .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
                .map { p ->
                    AppSettings(
                        themeId = p[THEME_ID],
                        themedAppIcon = p[THEMED_APP_ICON] ?: true,
                        dayNightMode =
                            p[DAY_NIGHT]?.let { v ->
                                DayNightMode.entries.firstOrNull { it.name == v }
                            } ?: DayNightMode.SUN,
                        spokenInstructions = p[SPOKEN] ?: true,
                        avoidMotorways = p[AVOID_MOTORWAYS] ?: false,
                        avoidTolls = p[AVOID_TOLLS] ?: false,
                        avoidFerries = p[AVOID_FERRIES] ?: false,
                        avoidEnforcement = p[AVOID_ENFORCEMENT] ?: false,
                        askReportConfirmation = p[ASK_CONFIRM] ?: true,
                        showTraffic = p[SHOW_TRAFFIC] ?: true,
                        showCharging = p[SHOW_CHARGING] ?: false,
                        showFuel = p[SHOW_FUEL] ?: false,
                        satellite = p[SATELLITE] ?: false,
                        map3d = p[MAP_3D] ?: false,
                        mapHidden = p[MAP_HIDDEN]?.let(MapItem::decode).orEmpty(),
                        mapPois = p[MAP_POIS]?.let(PoiKind::decode) ?: PoiKind.DEFAULT,
                        onboardingDone = p[ONBOARDING_DONE] ?: false,
                        home = p[HOME]?.let(::decodePlace),
                        work = p[WORK]?.let(::decodePlace),
                        speedMarginKmh = p[SPEED_MARGIN] ?: 2,
                        speedWarningSound = p[SPEED_SOUND] ?: true,
                        simulationSpeed = p[SIM_SPEED] ?: 2f,
                        testRangeKm = p[TEST_RANGE] ?: 0,
                        vehicles = p[VEHICLES]?.let(::decodeVehicles).orEmpty(),
                        activeVehicleId = p[ACTIVE_VEHICLE],
                        routePreference =
                            p[ROUTE_PREFERENCE]?.let { v -> RoutePreference.standard.firstOrNull { it.name == v } }
                                ?: RoutePreference.FASTEST,
                        voiceDetail =
                            p[VOICE_DETAIL]?.let { v -> VoiceDetail.entries.firstOrNull { it.name == v } }
                                ?: VoiceDetail.NORMAL,
                        warnings = p[WARNINGS]?.let(WarningPrefs::decode) ?: WarningPrefs(),
                        laneGuidance = p[LANE_GUIDANCE] ?: true,
                        brightInstructions = p[BRIGHT_INSTRUCTIONS] ?: true,
                        curvyLevel =
                            p[CURVY_LEVEL]?.let { v ->
                                app.brumi.core.data.routing.CurvyLevel.entries
                                    .firstOrNull { it.name == v }
                            } ?: app.brumi.core.data.routing.CurvyLevel.CURVY,
                        myPlaces =
                            myPlaces(
                                p[HOME]?.let(::decodePlace),
                                p[WORK]?.let(::decodePlace),
                                p[MY_PLACES]?.let(::decodeMyPlaces).orEmpty(),
                                p[PLACE_ORDER]?.split(',').orEmpty(),
                                p[PLACE_USES]?.let(::decodeUses).orEmpty(),
                            ),
                    )
                }.distinctUntilChanged()
                // Read and decoded once for the whole app, however many screens and services listen.
                // Once nobody listens the cache is dropped too, so a later read never gets an old value first.
                .shareIn(
                    shared,
                    SharingStarted.WhileSubscribed(STOP_SHARING_MS, replayExpirationMillis = 0),
                    replay = 1,
                )

        /**
         * A random id for this installation, only sent to the Brumi server with reports and votes (for rate limits
         * and the trust score). It says nothing about the person and is reset by clearing the app data.
         */
        suspend fun deviceId(): String {
            store.data.first()[DEVICE_ID]?.let { return it }
            val id = UUID.randomUUID().toString()
            store.edit { if (it[DEVICE_ID] == null) it[DEVICE_ID] = id }
            return store.data.first()[DEVICE_ID] ?: id
        }

        suspend fun setTheme(id: String) {
            store.edit { it[THEME_ID] = id }
        }

        suspend fun setDayNightMode(mode: DayNightMode) {
            store.edit { it[DAY_NIGHT] = mode.name }
        }

        suspend fun setSpokenInstructions(on: Boolean) {
            store.edit { it[SPOKEN] = on }
        }

        /** Off, or spoken with the mode's level of detail. */
        suspend fun setSoundMode(mode: SoundMode) {
            store.edit {
                it[SPOKEN] = mode.detail != null
                mode.detail?.let { d -> it[VOICE_DETAIL] = d.name }
            }
        }

        suspend fun setBrightInstructions(on: Boolean) {
            store.edit { it[BRIGHT_INSTRUCTIONS] = on }
        }

        suspend fun setLaneGuidance(on: Boolean) {
            store.edit { it[LANE_GUIDANCE] = on }
        }

        suspend fun setAvoidMotorways(on: Boolean) {
            store.edit { it[AVOID_MOTORWAYS] = on }
        }

        suspend fun setAvoidTolls(on: Boolean) {
            store.edit { it[AVOID_TOLLS] = on }
        }

        suspend fun setAvoidFerries(on: Boolean) {
            store.edit { it[AVOID_FERRIES] = on }
        }

        suspend fun setAvoidEnforcement(on: Boolean) {
            store.edit { it[AVOID_ENFORCEMENT] = on }
        }

        suspend fun setAskReportConfirmation(on: Boolean) {
            store.edit { it[ASK_CONFIRM] = on }
        }

        suspend fun setShowTraffic(on: Boolean) {
            store.edit { it[SHOW_TRAFFIC] = on }
        }

        suspend fun setShowCharging(on: Boolean) {
            store.edit { it[SHOW_CHARGING] = on }
        }

        suspend fun setMap3d(on: Boolean) {
            store.edit { it[MAP_3D] = on }
        }

        /** Puts [items] on the map, or takes them off. */
        suspend fun setOnMap(items: Set<MapItem>, on: Boolean) {
            store.edit {
                val hidden = it[MAP_HIDDEN]?.let(MapItem::decode).orEmpty()
                it[MAP_HIDDEN] = MapItem.encode(if (on) hidden - items else hidden + items)
            }
        }

        /** Puts places of [kind] on the map, or takes them off. */
        suspend fun setPoi(kind: PoiKind, on: Boolean) {
            store.edit {
                val shown = it[MAP_POIS]?.let(PoiKind::decode) ?: PoiKind.DEFAULT
                it[MAP_POIS] = PoiKind.encode(if (on) shown + kind else shown - kind)
            }
        }

        suspend fun setThemedAppIcon(on: Boolean) {
            store.edit { it[THEMED_APP_ICON] = on }
        }

        suspend fun setSatellite(on: Boolean) {
            store.edit { it[SATELLITE] = on }
        }

        suspend fun setShowFuel(on: Boolean) {
            store.edit { it[SHOW_FUEL] = on }
        }

        suspend fun setOnboardingDone() {
            store.edit { it[ONBOARDING_DONE] = true }
        }

        suspend fun setSavedPlace(which: SavedPlace, place: Place?) {
            val key = if (which == SavedPlace.HOME) HOME else WORK
            store.edit { if (place == null) it.remove(key) else it[key] = encodePlace(place) }
        }

        /** Adds or changes one of my places (Thuis and Werk: only the address). Full: a new one is not added. */
        suspend fun saveMyPlace(place: MyPlace) {
            when (place.id) {
                MyPlace.HOME_ID -> return setSavedPlace(SavedPlace.HOME, place.place)
                MyPlace.WORK_ID -> return setSavedPlace(SavedPlace.WORK, place.place)
            }
            store.edit { p ->
                val own = p[MY_PLACES]?.let(::decodeMyPlaces).orEmpty()
                val known = own.any { it.id == place.id }
                if (!known && own.size + 2 >= MAX_MY_PLACES) return@edit
                val list = if (known) own.map { if (it.id == place.id) place else it } else own + place
                p[MY_PLACES] = encodeMyPlaces(list)
            }
        }

        /** Sets the address of one of my places. */
        suspend fun setMyPlaceAddress(id: String, place: Place) {
            when (id) {
                MyPlace.HOME_ID -> setSavedPlace(SavedPlace.HOME, place)
                MyPlace.WORK_ID -> setSavedPlace(SavedPlace.WORK, place)
                else ->
                    store.edit { p ->
                        val own = p[MY_PLACES]?.let(::decodeMyPlaces).orEmpty()
                        p[MY_PLACES] = encodeMyPlaces(own.map { if (it.id == id) it.copy(place = place) else it })
                    }
            }
        }

        /** Removes an own place; Thuis and Werk only lose their address. */
        suspend fun removeMyPlace(id: String) {
            when (id) {
                MyPlace.HOME_ID -> setSavedPlace(SavedPlace.HOME, null)
                MyPlace.WORK_ID -> setSavedPlace(SavedPlace.WORK, null)
                else ->
                    store.edit { p ->
                        val own = p[MY_PLACES]?.let(::decodeMyPlaces).orEmpty()
                        p[MY_PLACES] = encodeMyPlaces(own.filter { it.id != id })
                    }
            }
        }

        /** Moves one of my places one up ([by] -1) or down (+1) in the list. */
        suspend fun moveMyPlace(id: String, by: Int) {
            store.edit { p ->
                val ids =
                    myPlaces(
                        p[HOME]?.let(::decodePlace),
                        p[WORK]?.let(::decodePlace),
                        p[MY_PLACES]?.let(::decodeMyPlaces).orEmpty(),
                        p[PLACE_ORDER]?.split(',').orEmpty(),
                        emptyMap(),
                    ).map { it.id }.toMutableList()
                val from = ids.indexOf(id)
                val to = from + by
                if (from < 0 || to !in ids.indices) return@edit
                ids.add(to, ids.removeAt(from))
                p[PLACE_ORDER] = ids.joinToString(",")
            }
        }

        /** A trip went to [point]: when that is one of my places, it counts once more for the suggestions. */
        suspend fun countTripTo(point: GeoPoint) {
            store.edit { p ->
                val places =
                    myPlaces(
                        p[HOME]?.let(::decodePlace),
                        p[WORK]?.let(::decodePlace),
                        p[MY_PLACES]?.let(::decodeMyPlaces).orEmpty(),
                        emptyList(),
                        emptyMap(),
                    )
                val hit = placeAt(places, point) ?: return@edit
                val uses = p[PLACE_USES]?.let(::decodeUses).orEmpty()
                p[PLACE_USES] = encodeUses(uses + (hit.id to (uses[hit.id] ?: 0) + 1))
            }
        }

        suspend fun setVoiceDetail(detail: VoiceDetail) {
            store.edit { it[VOICE_DETAIL] = detail.name }
        }

        suspend fun setWarnings(warnings: WarningPrefs) {
            store.edit { it[WARNINGS] = warnings.encode() }
        }

        suspend fun setRoutePreference(preference: RoutePreference) {
            store.edit { it[ROUTE_PREFERENCE] = preference.name }
        }

        suspend fun setCurvyLevel(level: app.brumi.core.data.routing.CurvyLevel) {
            store.edit { it[CURVY_LEVEL] = level.name }
        }

        suspend fun setSpeedMargin(kmh: Int) {
            store.edit { it[SPEED_MARGIN] = kmh.coerceIn(0, 10) }
        }

        suspend fun setSpeedWarningSound(on: Boolean) {
            store.edit { it[SPEED_SOUND] = on }
        }

        suspend fun setSimulationSpeed(factor: Float) {
            store.edit { it[SIM_SPEED] = factor }
        }

        suspend fun setTestRangeKm(km: Int) {
            store.edit { it[TEST_RANGE] = km.coerceIn(0, 1_000) }
        }

        /** Adds [vehicle], or replaces the one with its id. A new vehicle becomes the one driven. */
        suspend fun saveVehicle(vehicle: Vehicle) {
            store.edit { p ->
                val list = p[VEHICLES]?.let(::decodeVehicles).orEmpty()
                val isNew = list.none { it.id == vehicle.id }
                p[VEHICLES] =
                    encodeVehicles(if (isNew) list + vehicle else list.map { if (it.id == vehicle.id) vehicle else it })
                if (isNew) p[ACTIVE_VEHICLE] = vehicle.id
            }
        }

        /** A lorry's weight and height for this trip; null goes back to the vehicle's own. */
        suspend fun setTripLoad(id: String, weightT: Double?, heightM: Double?) {
            store.edit { p ->
                val list = p[VEHICLES]?.let(::decodeVehicles).orEmpty()
                p[VEHICLES] =
                    encodeVehicles(
                        list.map { if (it.id == id) it.copy(tripWeightT = weightT, tripHeightM = heightM) else it },
                    )
            }
        }

        suspend fun removeVehicle(id: String) {
            store.edit { p ->
                p[VEHICLES] = encodeVehicles(p[VEHICLES]?.let(::decodeVehicles).orEmpty().filter { it.id != id })
                if (p[ACTIVE_VEHICLE] == id) p.remove(ACTIVE_VEHICLE)
            }
        }

        /** The vehicle driven now; null for none. */
        suspend fun setActiveVehicle(id: String?) {
            store.edit { if (id == null) it.remove(ACTIVE_VEHICLE) else it[ACTIVE_VEHICLE] = id }
        }

        private companion object {
            /** A moment without listeners (a screen turning) keeps the decoded settings at hand. */
            const val STOP_SHARING_MS = 5_000L

            val VEHICLES = stringPreferencesKey("vehicles")
            val ACTIVE_VEHICLE = stringPreferencesKey("active_vehicle")
            val DEVICE_ID = stringPreferencesKey("device_id")
            val HOME = stringPreferencesKey("home")
            val MY_PLACES = stringPreferencesKey("my_places")
            val ROUTE_PREFERENCE = stringPreferencesKey("route_preference")
            val CURVY_LEVEL = stringPreferencesKey("curvy_level")
            val VOICE_DETAIL = stringPreferencesKey("voice_detail")
            val WARNINGS = stringPreferencesKey("warnings")
            val PLACE_ORDER = stringPreferencesKey("my_places_order")
            val PLACE_USES = stringPreferencesKey("my_places_uses")
            val WORK = stringPreferencesKey("work")
            val SPEED_MARGIN = intPreferencesKey("speed_margin_kmh")
            val SPEED_SOUND = booleanPreferencesKey("speed_warning_sound")
            val SIM_SPEED = floatPreferencesKey("simulation_speed")
            val TEST_RANGE = intPreferencesKey("test_range_km")
            val THEME_ID = stringPreferencesKey("theme_id")
            val DAY_NIGHT = stringPreferencesKey("day_night_mode")
            val SPOKEN = booleanPreferencesKey("spoken_instructions")
            val BRIGHT_INSTRUCTIONS = booleanPreferencesKey("bright_instructions")
            val LANE_GUIDANCE = booleanPreferencesKey("lane_guidance")
            val AVOID_MOTORWAYS = booleanPreferencesKey("avoid_motorways")
            val AVOID_TOLLS = booleanPreferencesKey("avoid_tolls")
            val AVOID_FERRIES = booleanPreferencesKey("avoid_ferries")
            val AVOID_ENFORCEMENT = booleanPreferencesKey("avoid_enforcement")
            val ASK_CONFIRM = booleanPreferencesKey("ask_report_confirmation")
            val SHOW_TRAFFIC = booleanPreferencesKey("show_traffic")
            val SHOW_CHARGING = booleanPreferencesKey("show_charging")
            val SHOW_FUEL = booleanPreferencesKey("show_fuel")
            val THEMED_APP_ICON = booleanPreferencesKey("themed_app_icon")
            val SATELLITE = booleanPreferencesKey("satellite")
            val MAP_3D = booleanPreferencesKey("map_3d")
            val MAP_HIDDEN = stringPreferencesKey("map_hidden")
            val MAP_POIS = stringPreferencesKey("map_pois")
            val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        }
    }

/** The avoid-settings and the vehicle driven now as routing options. */
val AppSettings.routeOptions: app.brumi.core.data.routing.RouteOptions
    get() =
        app.brumi.core.data.routing
            .RouteOptions(
                avoidMotorways,
                avoidTolls,
                avoidFerries,
                routePreference,
                curvyLevel = curvyLevel,
                avoidEnforcement = avoidEnforcement,
                vehicle = activeVehicle?.takeIf { it.routesDifferently },
            )

internal fun encodeVehicles(list: List<Vehicle>): String =
    buildJsonArray {
        list.forEach { v ->
            add(
                buildJsonObject {
                    put("id", v.id)
                    put("description", v.description)
                    put("plate", v.plate)
                    v.type?.let { put("type", it.name) }
                    v.drive?.let { put("drive", it.name) }
                    putJsonArray("plugs") { v.plugs.forEach { add(it.key) } }
                    v.heightM?.let { put("height", it) }
                    v.widthM?.let { put("width", it) }
                    v.lengthM?.let { put("length", it) }
                    v.weightT?.let { put("weight", it) }
                    v.axleLoadT?.let { put("axleLoad", it) }
                    if (v.trailer) put("trailer", true)
                    if (v.hazmat) put("hazmat", true)
                    if (v.tempo100) put("tempo100", true)
                    v.tripWeightT?.let { put("tripWeight", it) }
                    v.tripHeightM?.let { put("tripHeight", it) }
                },
            )
        }
    }.toString()

internal fun decodeVehicles(s: String): List<Vehicle> =
    runCatching {
        Json.parseToJsonElement(s).jsonArray.mapNotNull { e ->
            val o = e.jsonObject

            fun str(key: String) = o[key]?.jsonPrimitive?.contentOrNull

            fun num(key: String) = o[key]?.jsonPrimitive?.doubleOrNull
            Vehicle(
                id = str("id") ?: return@mapNotNull null,
                description = str("description").orEmpty(),
                plate = str("plate").orEmpty(),
                type = str("type")?.let { n -> VehicleType.entries.firstOrNull { it.name == n } },
                drive = str("drive")?.let { n -> Drive.entries.firstOrNull { it.name == n } },
                plugs =
                    o["plugs"]
                        ?.jsonArray
                        .orEmpty()
                        .mapNotNull { it.jsonPrimitive.contentOrNull?.let(Connector::fromKey) }
                        .toSet(),
                heightM = num("height"),
                widthM = num("width"),
                lengthM = num("length"),
                weightT = num("weight"),
                axleLoadT = num("axleLoad"),
                trailer = o["trailer"]?.jsonPrimitive?.booleanOrNull ?: false,
                hazmat = o["hazmat"]?.jsonPrimitive?.booleanOrNull ?: false,
                tempo100 = o["tempo100"]?.jsonPrimitive?.booleanOrNull ?: false,
                tripWeightT = num("tripWeight"),
                tripHeightM = num("tripHeight"),
            )
        }
    }.getOrDefault(emptyList())

private const val SEP = ''

internal fun encodePlace(p: Place): String =
    listOf(
        p.name,
        p.detail,
        p.point.lat,
        p.point.lon,
    ).joinToString(SEP.toString())

internal fun decodePlace(s: String): Place? {
    val parts = s.split(SEP)
    if (parts.size != 4) return null
    val lat = parts[2].toDoubleOrNull() ?: return null
    val lon = parts[3].toDoubleOrNull() ?: return null
    return Place(parts[0], parts[1], GeoPoint(lat, lon))
}
