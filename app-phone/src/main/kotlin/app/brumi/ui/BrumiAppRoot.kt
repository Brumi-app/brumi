package app.brumi.ui

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.brumi.BuildConfig
import app.brumi.core.data.settings.AppSettings
import app.brumi.core.map.LocalMapHidden
import app.brumi.core.map.LocalMapPois
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.ThemeRegistry
import app.brumi.core.theme.components.Motion
import app.brumi.core.theme.with3d
import app.brumi.core.theme.withImagery
import app.brumi.trip.TripMode
import app.brumi.ui.arrival.ArrivalRoute
import app.brumi.ui.daynight.rememberIsNight
import app.brumi.ui.history.HistoryActions
import app.brumi.ui.history.HistoryScreen
import app.brumi.ui.home.HomeRoute
import app.brumi.ui.menu.MenuRoute
import app.brumi.ui.navigation.LiveNavigationRoute
import app.brumi.ui.navigation.NavigationRoute
import app.brumi.ui.onboarding.OnboardingRoute
import app.brumi.ui.route.RoutePreviewRoute
import app.brumi.ui.search.SearchOutcome
import app.brumi.ui.search.SearchRoute
import app.brumi.ui.update.UpdateScreen
import kotlinx.serialization.Serializable

@Serializable data object OnboardingDest

@Serializable data object HomeDest

@Serializable data class NavigationDest(val destination: String)

/** [addPlace] opens the editor for a new place in My places straight away. */
@Serializable data class MenuDest(val navigating: Boolean, val addPlace: Boolean = false)

/**
 * [category] and [saveAs] hold enum names: a category search, or choosing Thuis or Werk. [place]: the id of one of
 * my places whose address is chosen.
 */
@Serializable data class SearchDest(
    val category: String? = null,
    val saveAs: String? = null,
    val stop: Boolean = false,
    val place: String? = null,
    /** Parking or chargers around the destination, during a trip; the one chosen becomes the destination. */
    val nearDestination: Boolean = false,
)

@Serializable data object HistoryDest

@Serializable data object RoutePreviewDest

/** [mode] is a [app.brumi.trip.TripMode] name. */
@Serializable data class LiveNavigationDest(val mode: String)

@Serializable data object ArrivalDest

/**
 * Applies the chosen theme (with automatic day/night) and hosts the phone screens. [startBarsDark]:
 * whether the start screen that still lies on top is dark behind the system bars; null without one.
 */
@Composable
fun BrumiAppRoot(themes: ThemeRegistry, startBarsDark: Boolean? = null, appViewModel: AppViewModel = hiltViewModel()) {
    val settings = appViewModel.settings.collectAsStateWithLifecycle().value ?: return
    CompositionLocalProvider(LocalMapHidden provides settings.mapHidden, LocalMapPois provides settings.mapPois) {
        PhoneScreens(themes, settings, startBarsDark, appViewModel)
    }
}

@Composable
private fun PhoneScreens(
    themes: ThemeRegistry,
    settings: AppSettings,
    startBarsDark: Boolean?,
    appViewModel: AppViewModel,
) {
    val spec =
        themes[settings.themeId]
            .let { if (settings.satellite) it.withImagery() else it }
            .let { if (settings.map3d) it.with3d() else it }
    val isNight = rememberIsNight(settings.dayNightMode)
    // The warnings sound in the theme's instrument, also while the screen is off.
    LaunchedEffect(spec.sound) { appViewModel.useSoundStyle(spec.sound) }

    SystemBarsFollowTheme(startBarsDark ?: spec.variant(isNight).colors.isDark)
    BrumiTheme(spec, isNight) {
        val update by appViewModel.availableUpdate.collectAsStateWithLifecycle()
        update?.let { newer ->
            val uri = LocalUriHandler.current
            val context = LocalContext.current
            val install by appViewModel.installState.collectAsStateWithLifecycle()
            val confirm by appViewModel.installConfirm.collectAsStateWithLifecycle()
            LaunchedEffect(confirm) {
                confirm?.let {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    appViewModel.confirmShown()
                }
            }
            UpdateScreen(
                newer,
                BuildConfig.VERSION_NAME,
                install,
                installedByPlay = appViewModel.installedByPlay,
                onInstall = { appViewModel.install(newer) },
                onLater = appViewModel::dismissUpdate,
                onOpenPage = { uri.openUri(newer.pageUrl) },
            )
            return@BrumiTheme
        }
        val nav = rememberNavController()
        // Fixed at first composition: changing the start destination later would reset the back stack.
        val start: Any = remember { if (settings.onboardingDone) HomeDest else OnboardingDest }
        var homeMessage by remember { mutableStateOf<String?>(null) }
        // An address or link from another app: plan a route to it once onboarding is done.
        val link by appViewModel.links.link.collectAsStateWithLifecycle()
        LaunchedEffect(link, settings.onboardingDone) {
            val text = link ?: return@LaunchedEffect
            if (!settings.onboardingDone) return@LaunchedEffect
            homeMessage = null
            appViewModel.openLink(
                text,
                onReady = { nav.navigate(RoutePreviewDest) { popUpTo(HomeDest) } },
                onFailed = { homeMessage = it },
            )
        }
        // "Melden" in the notification: the trip on screen, which then opens its report panel.
        val reportAsked by appViewModel.reportAsked.collectAsStateWithLifecycle()
        LaunchedEffect(reportAsked) {
            if (!reportAsked || nav.currentDestination?.hasRoute<LiveNavigationDest>() == true) return@LaunchedEffect
            if (!nav.popBackStack<LiveNavigationDest>(inclusive = false)) {
                // The trip was started from the car and is not on the phone yet; the running one is taken over.
                nav.navigate(LiveNavigationDest(TripMode.GPS.name)) { popUpTo(HomeDest) }
            }
        }
        // Stopped from the notification or the car while the menu or a search lies over the trip: those go with it.
        // The trip screen itself notices on its own, and may still have to show the arrival.
        val tripRunning by appViewModel.tripRunning.collectAsStateWithLifecycle()
        LaunchedEffect(tripRunning) {
            if (tripRunning || nav.currentDestination?.hasRoute<LiveNavigationDest>() == true) return@LaunchedEffect
            if (runCatching { nav.getBackStackEntry<LiveNavigationDest>() }.isSuccess) {
                nav.popBackStack(HomeDest, inclusive = false)
            }
        }
        // Screens slide over each other: a new one comes in from the right, back goes the other way.
        NavHost(
            navController = nav,
            startDestination = start,
            // The theme's own background behind sliding screens, never the white window.
            modifier = Modifier.fillMaxSize().background(BrumiTheme.colors.background),
            enterTransition = { Motion.pageEnter(forward = true) },
            exitTransition = { Motion.pageExit(forward = true) },
            popEnterTransition = { Motion.pageEnter(forward = false) },
            popExitTransition = { Motion.pageExit(forward = false) },
            // The back gesture or button slides like back does, instead of the library's default of shrinking the
            // screen away.
            predictivePopEnterTransition = { Motion.pageEnter(forward = false) },
            predictivePopExitTransition = { Motion.pageExit(forward = false) },
        ) {
            composable<OnboardingDest> {
                OnboardingRoute(onDone = {
                    appViewModel.completeOnboarding()
                    nav.navigate(HomeDest) { popUpTo(OnboardingDest) { inclusive = true } }
                })
            }
            composable<HomeDest> {
                val recent by appViewModel.recent.collectAsStateWithLifecycle()
                val position by appViewModel.position.collectAsStateWithLifecycle()
                val chosen by appViewModel.chosenLocation.collectAsStateWithLifecycle()
                val unfinished by appViewModel.unfinished.collectAsStateWithLifecycle()
                val traffic by appViewModel.trafficGeoJson.collectAsStateWithLifecycle()
                val places by appViewModel.places.collectAsStateWithLifecycle()
                val closures by appViewModel.closures.collectAsStateWithLifecycle()
                val closure by appViewModel.selectedClosure.collectAsStateWithLifecycle()
                HomeRoute(
                    settings = settings,
                    recent = recent,
                    position = position,
                    onToggleTraffic = { appViewModel.setShowTraffic(!settings.showTraffic) },
                    onToggleSatellite = { appViewModel.setSatellite(!settings.satellite) },
                    onOpenMenu = { nav.navigate(MenuDest(navigating = false)) },
                    onSearch = { nav.navigate(SearchDest()) },
                    onPlace = { place ->
                        appViewModel.planTo(place)
                        nav.navigate(RoutePreviewDest)
                    },
                    onSavedPlace = { nav.navigate(SearchDest(saveAs = it.name)) },
                    onCategory = { nav.navigate(SearchDest(category = it.name)) },
                    onShowHistory = { nav.navigate(HistoryDest) },
                    chosen = chosen,
                    onChoose = appViewModel::choose,
                    message = homeMessage,
                    resume = unfinished,
                    onDismissResume = appViewModel::dismissResume,
                    traffic = traffic,
                    places = places,
                    closures = closures,
                    onMapArea = appViewModel::mapArea,
                    selectedClosure = closure,
                    onClosure = appViewModel::selectClosure,
                )
            }
            composable<SearchDest> {
                SearchRoute(
                    onBack = { nav.popBackStack() },
                    onAddPlace = { nav.navigate(MenuDest(navigating = false, addPlace = true)) },
                    onChosen = { outcome ->
                        when (outcome) {
                            SearchOutcome.DESTINATION -> nav.navigate(RoutePreviewDest) { popUpTo(HomeDest) }
                            SearchOutcome.SAVED -> nav.popBackStack()
                            // A stop goes back to the trip, or to the route preview when it was added there.
                            SearchOutcome.STOP ->
                                if (!nav.popBackStack<LiveNavigationDest>(inclusive = false)) {
                                    nav.popBackStack<RoutePreviewDest>(inclusive = false)
                                }
                            SearchOutcome.NEW_DESTINATION ->
                                nav.popBackStack<LiveNavigationDest>(inclusive = false)
                        }
                    },
                )
            }
            composable<HistoryDest> {
                val history by appViewModel.allHistory.collectAsStateWithLifecycle()
                HistoryScreen(
                    history = history,
                    actions =
                        HistoryActions(
                            onBack = { nav.popBackStack() },
                            onOpen = {
                                appViewModel.planTo(Place(it.name, it.address, GeoPoint(it.latitude, it.longitude)))
                                nav.navigate(RoutePreviewDest) { popUpTo(HomeDest) }
                            },
                            onDelete = { appViewModel.deleteHistory(it.id) },
                            onClear = appViewModel::clearHistory,
                        ),
                )
            }
            composable<RoutePreviewDest> {
                RoutePreviewRoute(
                    showSimulate = true,
                    onBack = { nav.popBackStack() },
                    onAddStop = { nav.navigate(SearchDest(stop = true)) },
                    satellite = settings.satellite,
                    onToggleSatellite = { appViewModel.setSatellite(!settings.satellite) },
                    onStart = { mode -> nav.navigate(LiveNavigationDest(mode.name)) { popUpTo(HomeDest) } },
                )
            }
            composable<LiveNavigationDest> {
                val places by appViewModel.places.collectAsStateWithLifecycle()
                LiveNavigationRoute(
                    sound = settings.soundMode,
                    showTraffic = settings.showTraffic,
                    onToggleSound = { appViewModel.setSoundMode(settings.soundMode.next()) },
                    onOpenMenu = { nav.navigate(MenuDest(navigating = true)) },
                    onStop = { nav.popBackStack(HomeDest, inclusive = false) },
                    onArrived = { nav.navigate(ArrivalDest) { popUpTo(HomeDest) } },
                    onAddStop = { nav.navigate(SearchDest(stop = true)) },
                    onNearDestination = { nav.navigate(SearchDest(category = it.name, nearDestination = true)) },
                    charges = settings.activeVehicle?.drive?.charges == true,
                    places = places,
                    onMapArea = appViewModel::mapArea,
                    brightInstructions = settings.brightInstructions,
                )
            }
            composable<ArrivalDest> {
                ArrivalRoute(
                    onDone = { nav.popBackStack(HomeDest, inclusive = false) },
                    onWhereNext = { nav.navigate(SearchDest()) { popUpTo(HomeDest) } },
                    onParking = {
                        appViewModel.planTo(it)
                        nav.navigate(RoutePreviewDest) { popUpTo(HomeDest) }
                    },
                )
            }
            composable<NavigationDest> { entry ->
                NavigationRoute(
                    destination = entry.toRoute<NavigationDest>().destination,
                    sound = settings.soundMode,
                    showTraffic = settings.showTraffic,
                    showDemoControls = BuildConfig.DEBUG,
                    onToggleSound = { appViewModel.setSoundMode(settings.soundMode.next()) },
                    onOpenMenu = { nav.navigate(MenuDest(navigating = true)) },
                    onStop = { nav.popBackStack(HomeDest, inclusive = false) },
                )
            }
            composable<MenuDest> { entry ->
                MenuRoute(
                    themes = themes.themes,
                    settings = settings,
                    navigating = entry.toRoute<MenuDest>().navigating,
                    addPlace = entry.toRoute<MenuDest>().addPlace,
                    appViewModel = appViewModel,
                    onClose = { nav.popBackStack() },
                    onStopNavigation = {
                        appViewModel.stopTrip()
                        nav.popBackStack(HomeDest, inclusive = false)
                    },
                    onEditSaved = { nav.navigate(SearchDest(saveAs = it.name)) },
                    onAddStop = { nav.navigate(SearchDest(stop = true)) },
                    onNearDestination = { nav.navigate(SearchDest(category = it.name, nearDestination = true)) },
                    onMyPlaceAddress = { nav.navigate(SearchDest(place = it)) },
                    showDeveloper = BuildConfig.DEBUG,
                )
            }
        }
    }
}

/** Light or dark status and navigation bar icons, matching the active theme variant. */
@Composable
private fun SystemBarsFollowTheme(isDark: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    LaunchedEffect(isDark) {
        val transparent = android.graphics.Color.TRANSPARENT
        val style = if (isDark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}
