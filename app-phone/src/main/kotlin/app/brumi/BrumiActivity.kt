package app.brumi

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.brumi.core.data.network.ServiceEndpoints
import app.brumi.core.map.LocalMapSource
import app.brumi.core.map.MapSource
import app.brumi.core.theme.ThemeRegistry
import app.brumi.trip.IncomingLinks
import app.brumi.trip.LocationSource
import app.brumi.ui.BrumiAppRoot
import app.brumi.ui.start.StartScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class BrumiActivity : ComponentActivity() {
    @Inject lateinit var themes: ThemeRegistry

    @Inject lateinit var endpoints: ServiceEndpoints

    @Inject lateinit var links: IncomingLinks

    @Inject lateinit var location: LocationSource

    @Inject lateinit var appIcon: AppIcon

    @Inject lateinit var opening: Opening

    override fun onStart() {
        super.onStart()
        // Back in front: a fresh position at once instead of the one from before the background.
        location.refresh()
    }

    override fun onStop() {
        super.onStop()
        // Out of sight: the moment to give the launcher the icon of a newly chosen theme.
        if (!isChangingConfigurations) {
            opening.finish()
            appIcon.follow()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The purple start window has done its work.
        setTheme(R.style.Theme_Brumi)
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            links.offer(intent)
            opening.begin()
        }
        if (opening.visible.value) {
            val onPurple = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            enableEdgeToEdge(onPurple, onPurple)
        } else {
            enableEdgeToEdge()
        }
        val mapSource = MapSource(endpoints.tilesUrl, endpoints.glyphsUrl)
        setContent {
            val showStart by opening.visible.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalMapSource provides mapSource) { BrumiAppRoot(themes, starting = showStart) }
            // On top, so the map and the settings load behind it.
            StartScreen(showStart, onSkip = opening::finish)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        links.offer(intent)
    }
}
