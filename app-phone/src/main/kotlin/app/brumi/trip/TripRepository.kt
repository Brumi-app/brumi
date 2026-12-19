package app.brumi.trip

import android.content.Context
import app.brumi.core.model.Country
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.core.navigation.TrackPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Where the positions of a trip come from. */
enum class TripMode { GPS, SIMULATE, REPLAY }

/** What a finished trip looked like, for the arrival screen. */
data class TripSummary(
    val destination: Place,
    val arrivalTime: String,
    val drivenMeters: Int,
    val drivingMinutes: Int,
    val reportsMade: Int,
)

/** A change to the stops: [place] was [added] or taken off; null for other changes (planned stops, destination). */
data class StopEdit(val place: Place?, val added: Boolean = false, val moved: Boolean = false)

/**
 * The trip being planned or driven. Kept in memory; only the destination of a running trip is also written on this
 * device, so a trip Android ended in the background can be resumed. No trip history leaves the device.
 */
@Singleton
class TripRepository
    @Inject
    constructor(
        @ApplicationContext context: Context?,
    ) {
        /** Without a context (tests): nothing is written. */
        constructor() : this(null)

        private val saved = context?.getSharedPreferences("brumi-trip", Context.MODE_PRIVATE)

        var destination: Place? = null
        var route: Route? = null

        /** The kind of route the driver started with; rerouting keeps to it. Null: the standard preference. */
        var preference: app.brumi.core.data.routing.RoutePreference? = null

        /** Stops on the way, in order. */
        private val stopList = MutableStateFlow<List<Place>>(emptyList())
        val stops: StateFlow<List<Place>> = stopList
        private val stopEdits = MutableSharedFlow<StopEdit>(extraBufferCapacity = 4)

        /** Fires when the driver adds or removes a stop, so a running trip or the route preview plans again. */
        val stopsEdited: SharedFlow<StopEdit> = stopEdits

        /** Which of the [stops] are charging or fuel stops planned by Brumi (they may be moved). */
        private val energyList = MutableStateFlow<List<EnergyStop>>(emptyList())
        val energyStops: StateFlow<List<EnergyStop>> = energyList

        /** Replaces the planned energy stops; [ordered] is the new list of all stops in driving order. */
        fun setEnergyStops(stops: List<EnergyStop>, ordered: List<Place>) {
            energyList.value = stops
            stopList.value = ordered
            stopEdits.tryEmit(StopEdit(null))
        }

        /** The driver's own stops (not the planned energy stops). */
        val ownStops: List<Place> get() = stopList.value.filter { s -> energyList.value.none { it.place == s } }

        /**
         * Adds a stop where it lies along the route, so the trip does not first drive past it to a later stop and
         * come back; the other stops keep their order. Without a route yet it comes last.
         */
        fun addStop(place: Place) {
            val r = route
            stopList.value =
                if (r == null || r.points.size < 2) {
                    stopList.value + place
                } else {
                    EnergyStops.withStop(r, stopList.value, place)
                }
            stopEdits.tryEmit(StopEdit(place, added = true))
        }

        /** Moves a stop [by] places earlier (negative) or later in the trip, as the driver sorts them. */
        fun moveStop(place: Place, by: Int) {
            val list = stopList.value.toMutableList()
            val from = list.indexOf(place)
            val to = from + by
            if (from < 0 || to !in list.indices || by == 0) return
            list.add(to, list.removeAt(from))
            stopList.value = list
            stopEdits.tryEmit(StopEdit(place, moved = true))
        }

        /** Takes one stop off the trip (one of the driver's own, or a planned charging or fuel stop). */
        fun removeStop(place: Place) {
            if (place !in stopList.value) return
            stopList.value = stopList.value - place
            energyList.value = energyList.value.filter { it.place != place }
            stopEdits.tryEmit(StopEdit(place, added = false))
        }

        /** A parking place or charger near the end becomes the destination; a running trip plans again. */
        fun changeDestination(place: Place) {
            destination = place
            stopEdits.tryEmit(StopEdit(null))
        }

        fun clearStops(notify: Boolean = true) {
            stopList.value = emptyList()
            energyList.value = emptyList()
            if (notify) stopEdits.tryEmit(StopEdit(null))
        }

        /** The first stop was reached: it is no longer part of the trip (no new route needed). */
        fun stopReached() {
            val reached = stopList.value.firstOrNull()
            stopList.value = stopList.value.drop(1)
            energyList.value = energyList.value.filter { it.place != reached }
        }

        /** A recorded GPS track to play back instead of real GPS (developer setting). */
        var replayTrack: List<TrackPoint>? = null

        /** Last known position during a trip (also simulated), for searching along the route. */
        @Volatile
        var lastPosition: app.brumi.core.model.GeoPoint? = null

        /** Reports sent during the current trip. */
        var reportsMade: Int = 0

        /**
         * The last trip that was stopped before arriving, so it can be resumed from the start screen. After the app
         * was ended in the background during a trip, that trip.
         */
        private val stopped = MutableStateFlow<Place?>(readActive())
        val unfinished: StateFlow<Place?> = stopped

        fun markUnfinished(place: Place?) {
            stopped.value = place
        }

        /** A trip to [place] runs now ([place] null: none runs): remembered on this device for a restart. */
        fun markActive(place: Place?) {
            (saved ?: return)
                .edit()
                .apply {
                    if (place == null) {
                        clear()
                    } else {
                        putString(KEY_NAME, place.name)
                        putString(KEY_DETAIL, place.detail)
                        putString(KEY_LAT, place.point.lat.toString())
                        putString(KEY_LON, place.point.lon.toString())
                        putString(KEY_COUNTRY, place.country.name)
                    }
                }.apply()
        }

        private fun readActive(): Place? {
            val saved = saved ?: return null
            val name = saved.getString(KEY_NAME, null) ?: return null
            val lat = saved.getString(KEY_LAT, null)?.toDoubleOrNull() ?: return null
            val lon = saved.getString(KEY_LON, null)?.toDoubleOrNull() ?: return null
            val country =
                runCatching {
                    Country.valueOf(
                        saved.getString(KEY_COUNTRY, null)!!,
                    )
                }.getOrDefault(Country.OTHER)
            return Place(name, saved.getString(KEY_DETAIL, null).orEmpty(), GeoPoint(lat, lon), country)
        }

        private companion object {
            const val KEY_NAME = "name"
            const val KEY_DETAIL = "detail"
            const val KEY_LAT = "lat"
            const val KEY_LON = "lon"
            const val KEY_COUNTRY = "country"
        }

        /** The summary of the trip that just ended, shown once on the arrival screen. */
        var lastSummary: TripSummary? = null
    }
