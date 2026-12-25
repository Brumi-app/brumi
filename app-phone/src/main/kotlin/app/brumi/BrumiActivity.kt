package app.brumi

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.brumi.core.data.network.ServiceEndpoints
import app.brumi.core.map.LocalMapSource
import app.brumi.core.map.MapSource
import app.brumi.core.theme.ThemeRegistry
import app.brumi.trip.IncomingLinks
import app.brumi.trip.LocationSource
import app.brumi.trip.NavigationService
import app.brumi.trip.NavigationSession
import app.brumi.ui.BrumiAppRoot
import app.brumi.ui.start.StartArt
import app.brumi.ui.start.StartScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class BrumiActivity : ComponentActivity() {
    @Inject lateinit var themes: ThemeRegistry

    @Inject lateinit var endpoints: ServiceEndpoints

    @Inject lateinit var links: IncomingLinks

    @Inject lateinit var location: LocationSource

    @Inject lateinit var appIcon: AppIcon

    @Inject lateinit var opening: Opening

    @Inject lateinit var session: NavigationSession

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
            askReport(intent)
            opening.begin()
        }
        enableEdgeToEdge()
        followStartWindow()
        val mapSource = MapSource(endpoints.tilesUrl, endpoints.glyphsUrl)
        setContent {
            val showStart by opening.visible.collectAsStateWithLifecycle()
            val startTheme by opening.theme.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalMapSource provides mapSource) {
                BrumiAppRoot(themes, startBarsDark = startTheme?.start?.isDark.takeIf { showStart })
            }
            // On top, so the map and the settings load behind it.
            StartScreen(showStart, startTheme, onSkip = opening::finish)
        }
        // Android's start window stays until ours knows its theme, so there is no flash in between.
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (opening.waiting) return false
                    content.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            },
        )
    }

    /**
     * Android 12 and later draw a start window before the app runs. It goes at once, because ours looks the same and
     * Android's own way out hides the logo for a moment. The next one is drawn in the chosen theme.
     */
    private fun followStartWindow() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        splashScreen.setOnExitAnimationListener { it.remove() }
        lifecycleScope.launch { opening.themeIds.collect { splashScreen.setSplashScreenTheme(StartArt.of(it).window) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        links.offer(intent)
        askReport(intent)
    }

    private fun askReport(intent: Intent) {
        if (intent.action == NavigationService.ACTION_REPORT) session.askReport()
    }
}
