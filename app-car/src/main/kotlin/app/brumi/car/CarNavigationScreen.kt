package app.brumi.car

import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Alert
import androidx.car.app.model.AlertCallback
import androidx.car.app.model.CarText
import androidx.car.app.model.Template
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.car.app.navigation.model.Destination
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.Trip
import androidx.car.app.versioning.CarAppApiLevels
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.brumi.core.model.ToastMessage
import app.brumi.core.theme.slots.NavigationHudActions
import kotlinx.coroutines.launch

/**
 * The trip on the car screen: maneuver, distance and lane arrows from the shared trip, the arrival estimate and
 * the action strip (Melden, Geluid, Menu) and pan, centre and zoom on the map. The same data goes to the instrument cluster through
 * [NavigationManager]. Questions and the reroute advice appear as navigation alerts with a time-out.
 */
class CarNavigationScreen(
    carContext: CarContext,
    bridge: CarBridge,
    map: CarMapRenderer,
) : BrumiCarScreen(carContext, bridge, map) {
    private var trip: CarTrip? = null
    private var shownToast: ToastMessage? = null
    private var shownReroute: Any? = null
    private var finished = false
    private val navigation = carContext.getCarService(NavigationManager::class.java)

    init {
        marker = NAV_MARKER
        bridge.attach()
        navigation.setNavigationManagerCallback(
            object : NavigationManagerCallback {
                override fun onStopNavigation() {
                    bridge.stop()
                }
            },
        )
        navigation.navigationStarted()
        lifecycleScope.launch {
            bridge.trip.collect { t ->
                if (t == null) {
                    // Stopped on the phone, or here.
                    endTrip()
                    return@collect
                }
                // Arrived: the arrival screen is up once. Traffic and settings still update the trip until the
                // driver taps Klaar; each of those would push another screen on top, until the host gives up.
                if (finished) return@collect
                trip = t
                if (t.arrived) {
                    finished = true
                    navigation.navigationEnded()
                    screenManager.push(CarArrivalScreen(carContext, bridge, map, t.route.destination.name))
                    return@collect
                }
                messages(t)
                sendToCluster(t)
                invalidate()
            }
        }
        lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    if (!finished) navigation.navigationEnded()
                    bridge.detach()
                }
            },
        )
    }

    /** The buttons of the theme's navigation display on the car screen. */
    private val hudActions =
        NavigationHudActions(
            onReport = { screenManager.push(CarReportScreen(carContext, bridge, map)) },
            onToggleSound = {
                bridge.toggleSound()
                invalidate()
            },
            onLocate = { map.recenter() },
            onMenu = {
                screenManager.push(CarMenuScreen(carContext, bridge, map, navigating = true))
            },
            onStop = { bridge.stop() },
            onAddStop = { screenManager.push(CarFindScreen(carContext, bridge, map, stop = true)) },
        )

    private fun endTrip() {
        if (finished) return
        finished = true
        navigation.navigationEnded()
        screenManager.popToRoot()
    }

    override fun onGetTemplate(): Template {
        map.mode = CarMapMode.Navigate
        map.hudActions = hudActions
        // The instruction, lanes, speed and arrival are drawn by the theme on the map (CarMapRenderer), like on the
        // phone; the host's own cards would not follow the theme. Clusters and the notification still get the
        // step and estimate through NavigationManager (sendToCluster).
        val b =
            NavigationTemplate
                .Builder()
                // Melden, sound and the menu are in the theme's display; the host wants one button of its own,
                // which opens the menu (also the way in for a rotary knob).
                .setActionStrip(
                    ActionStrip
                        .Builder()
                        .addAction(menuAction(navigating = true))
                        .build(),
                ).setMapActionStrip(mapActions())
        return b.build()
    }

    /** Short messages as a car toast; questions and the reroute advice as an alert with two buttons. */
    private fun messages(t: CarTrip) {
        val toast = t.toast
        if (toast != null && toast != shownToast) {
            shownToast = toast
            if (toast.undoLabel != null && alertsSupported()) {
                alert(
                    id = ALERT_TOAST,
                    title = toast.text,
                    primary = toast.undoLabel!! to bridge::toastPrimary,
                    secondary = toast.secondaryLabel?.let { it to bridge::toastSecondary },
                    seconds = if (toast.secondaryLabel != null) 10 else 6,
                )
            } else if (toast.undoLabel != null && toast.secondaryLabel != null) {
                // A question ("Flitser nog aanwezig?") on a car without alerts: a screen with both answers.
                screenManager.push(
                    CarQuestionScreen(
                        carContext,
                        bridge,
                        map,
                        toast.text,
                        toast.undoLabel!! to bridge::toastPrimary,
                        toast.secondaryLabel!! to bridge::toastSecondary,
                    ),
                )
            } else {
                CarToast.makeText(carContext, toast.text, CarToast.LENGTH_LONG).show()
            }
            bridge.toastShown()
        }
        val offer = t.reroute
        if (offer != null && offer != shownReroute) {
            shownReroute = offer
            val title = "${offer.reason} · ${offer.savedMinutes} min sneller via ${offer.viaRoad}"
            if (alertsSupported()) {
                alert(
                    id = ALERT_REROUTE,
                    title = title,
                    primary = "Kies route" to bridge::acceptReroute,
                    secondary = "Blijven" to bridge::dismissReroute,
                    seconds = 20,
                )
            } else {
                // Older cars have no alerts: the advice as its own screen, so it is still offered.
                screenManager.push(
                    CarQuestionScreen(
                        carContext,
                        bridge,
                        map,
                        title,
                        "Kies route" to bridge::acceptReroute,
                        "Blijven" to bridge::dismissReroute,
                    ),
                )
            }
        }
        if (offer == null) shownReroute = null
    }

    private fun alertsSupported() = carContext.carAppApiLevel >= CarAppApiLevels.LEVEL_5

    private fun alert(
        id: Int,
        title: String,
        primary: Pair<String, () -> Unit>,
        secondary: Pair<String, () -> Unit>?,
        seconds: Int,
    ) {
        val a =
            Alert
                .Builder(id, CarText.create(title), seconds * 1_000L)
                .addAction(action(primary.first) { primary.second() })
                .setCallback(
                    object : AlertCallback {
                        override fun onCancel(reason: Int) = Unit

                        override fun onDismiss() = Unit
                    },
                )
        secondary?.let { (label, act) -> a.addAction(action(label) { act() }) }
        carContext.getCarService(AppManager::class.java).showAlert(a.build())
    }

    /** The instrument cluster and the notification outside the app get the same step and estimate. */
    private fun sendToCluster(t: CarTrip) {
        val u = t.update ?: return
        val s = u.state
        val estimate = CarGuidance.estimate(s.eta)
        val cluster =
            Trip
                .Builder()
                .addStep(CarGuidance.step(s.instruction, icons), estimate)
                .addDestination(
                    Destination
                        .Builder()
                        .setName(t.route.destination.name)
                        .setAddress(t.route.destination.detail)
                        .build(),
                    estimate,
                ).apply { s.currentRoad?.takeIf { it.isNotBlank() }?.let(::setCurrentRoad) }
                .build()
        runCatching { navigation.updateTrip(cluster) }
    }

    private companion object {
        const val ALERT_TOAST = 1
        const val ALERT_REROUTE = 2
    }
}
