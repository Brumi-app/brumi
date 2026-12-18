package app.brumi

import android.app.Application
import app.brumi.core.data.network.RemoteConfig
import app.brumi.core.data.network.ServiceException
import app.brumi.trip.keepGoing
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class BrumiApplication : Application() {
    @Inject lateinit var remoteConfig: RemoteConfig

    override fun onCreate() {
        super.onCreate()
        // New service addresses take effect at the next start, never halfway through a trip.
        CoroutineScope(SupervisorJob() + Dispatchers.IO + keepGoing("het ophalen van de instellingen")).launch {
            try {
                remoteConfig.refresh(BuildConfig.BRUMI_URL)
            } catch (_: ServiceException) {
                // Keep what we had.
            }
        }
    }
}
