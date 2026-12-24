package app.brumi.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import app.brumi.core.data.history.BrumiDatabase
import app.brumi.core.data.history.RecentDestinationDao
import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.network.ServiceEndpoints
import app.brumi.core.data.places.BrumiPlaces
import app.brumi.core.data.places.MapPlacesLoader
import app.brumi.core.data.places.PlacesFeed
import app.brumi.core.data.road.BrumiReports
import app.brumi.core.data.road.BrumiTraffic
import app.brumi.core.data.road.RoadReports
import app.brumi.core.data.road.TrafficFeed
import app.brumi.core.data.routing.BrumiConditionalLimits
import app.brumi.core.data.routing.CombinedRouter
import app.brumi.core.data.routing.EnforcementAvoidingRouter
import app.brumi.core.data.routing.GraphHopperRouter
import app.brumi.core.data.routing.LaneSource
import app.brumi.core.data.routing.Router
import app.brumi.core.data.routing.SpeedLimits
import app.brumi.core.data.routing.ValhallaLanes
import app.brumi.core.data.routing.ValhallaRouter
import app.brumi.core.data.routing.ValhallaSpeedLimits
import app.brumi.core.data.routing.VenueParkingRouter
import app.brumi.core.data.search.LinkResolver
import app.brumi.core.data.search.PhotonPlaceSearch
import app.brumi.core.data.search.PlaceSearch
import app.brumi.core.data.settings.SettingsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun settingsStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            // A damaged settings file starts over with the defaults, instead of failing at every start.
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            produceFile = { context.preferencesDataStoreFile("settings") },
        )

    @Provides
    @Singleton
    fun database(
        @ApplicationContext context: Context,
    ): BrumiDatabase =
        Room.databaseBuilder(context, BrumiDatabase::class.java, "brumi.db").build()

    /** One client for every request: one pool of connections and threads for the whole app. */
    @Provides
    @Singleton
    fun httpClient(): OkHttpClient = JsonHttp.defaultClient()

    @Provides
    @Singleton
    fun jsonHttp(client: OkHttpClient): JsonHttp = JsonHttp(client)

    @Provides
    @Singleton
    fun placeSearch(
        endpoints: ServiceEndpoints,
        http: JsonHttp,
    ): PlaceSearch = PhotonPlaceSearch(endpoints.photonUrl, http)

    @Provides
    @Singleton
    fun router(
        endpoints: ServiceEndpoints,
        http: JsonHttp,
        reports: RoadReports,
        search: PlaceSearch,
    ): Router =
        VenueParkingRouter(
            EnforcementAvoidingRouter(
                CombinedRouter(
                    ValhallaRouter(endpoints.valhallaUrl, http),
                    endpoints.curvyUrl.takeIf { it.isNotBlank() }?.let { GraphHopperRouter(it, http) },
                ),
                reports,
            ),
            search,
        )

    @Provides
    @Singleton
    fun speedLimits(
        endpoints: ServiceEndpoints,
        http: JsonHttp,
    ): SpeedLimits =
        ValhallaSpeedLimits(
            endpoints.valhallaUrl,
            http,
            endpoints.brumiUrl.takeIf { it.isNotBlank() }?.let { BrumiConditionalLimits(it, http) },
        )

    @Provides
    @Singleton
    fun lanes(
        endpoints: ServiceEndpoints,
        http: JsonHttp,
    ): LaneSource = ValhallaLanes(endpoints.valhallaUrl, http)

    @Provides
    @Singleton
    fun linkResolver(
        search: PlaceSearch,
        client: OkHttpClient,
    ): LinkResolver =
        // Follows a short link one step at a time, on the shared connections.
        LinkResolver(search, client.newBuilder().followRedirects(false).build())

    @Provides
    fun recentDestinationDao(db: BrumiDatabase): RecentDestinationDao = db.recentDestinations()

    @Provides
    @Singleton
    fun roadReports(
        endpoints: ServiceEndpoints,
        http: JsonHttp,
        settings: SettingsRepository,
    ): RoadReports = BrumiReports(endpoints.brumiUrl, http, settings)

    @Provides
    @Singleton
    fun trafficFeed(
        endpoints: ServiceEndpoints,
        http: JsonHttp,
        settings: SettingsRepository,
    ): TrafficFeed = BrumiTraffic(endpoints.brumiUrl, http, settings)

    @Provides
    @Singleton
    fun placesFeed(
        endpoints: ServiceEndpoints,
        http: JsonHttp,
    ): PlacesFeed = BrumiPlaces(endpoints.brumiUrl, http)

    @Provides
    @Singleton
    fun mapPlaces(
        feed: PlacesFeed,
        settings: SettingsRepository,
    ): MapPlacesLoader = MapPlacesLoader(feed, settings)
}
