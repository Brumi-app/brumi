package app.brumi.di

import android.content.Context
import app.brumi.BuildConfig
import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.network.RemoteConfig
import app.brumi.core.data.network.ServiceEndpoints
import app.brumi.core.data.update.GitHubUpdateCheck
import app.brumi.core.data.update.UpdateCheck
import app.brumi.core.theme.ThemeRegistry
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ThemeModule {
    /** The internal test theme is only available in debug builds. */
    @Provides
    @Singleton
    fun themeRegistry(
        @ApplicationContext context: Context,
    ): ThemeRegistry =
        ThemeRegistry.fromAssets(context, includeInternal = BuildConfig.DEBUG)

    @Provides
    @Singleton
    fun remoteConfig(
        @ApplicationContext context: Context,
        http: JsonHttp,
    ): RemoteConfig = RemoteConfig(context.getSharedPreferences(RemoteConfig.PREFS, Context.MODE_PRIVATE), http)

    /** Built-in addresses, with what the Brumi server said last time on top. */
    @Provides
    @Singleton
    fun endpoints(remote: RemoteConfig): ServiceEndpoints =
        remote.apply(
            ServiceEndpoints(
                tilesUrl = BuildConfig.TILES_URL,
                glyphsUrl = BuildConfig.GLYPHS_URL,
                photonUrl = BuildConfig.PHOTON_URL,
                valhallaUrl = BuildConfig.VALHALLA_URL,
                brumiUrl = BuildConfig.BRUMI_URL,
            ),
        )

    /** Release builds look for a newer GitHub release at start; debug builds never do. */
    @Provides
    @Singleton
    fun updateCheck(http: JsonHttp): UpdateCheck =
        if (BuildConfig.DEBUG) {
            object : UpdateCheck {
                override suspend fun newerThan(installed: String) = null
            }
        } else {
            GitHubUpdateCheck(GITHUB_REPO, http)
        }

    private const val GITHUB_REPO = "Brumi-app/brumi"
}
