package app.brumi.ui.route

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.brumi.core.data.routing.CurvyLevel
import app.brumi.core.data.routing.RoutePlanner
import app.brumi.core.map.MapAnchor
import app.brumi.core.map.MapCamera
import app.brumi.core.map.ThemedMap
import app.brumi.core.map.overviewCamera
import app.brumi.core.model.Format
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.core.model.Vehicle
import app.brumi.core.model.formatSize
import app.brumi.core.model.parseSize
import app.brumi.core.model.tripPins
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.trip.TripMode
import app.brumi.ui.components.Busy
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.StopsEditor
import app.brumi.ui.components.TextInputRow
import app.brumi.ui.components.isLandscape
import app.brumi.ui.components.stopsSummary
import kotlinx.coroutines.flow.map
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun RoutePreviewRoute(
    showSimulate: Boolean,
    onBack: () -> Unit,
    onAddStop: () -> Unit = {},
    onStart: (TripMode) -> Unit,
    satellite: Boolean = false,
    onToggleSatellite: () -> Unit = {},
    viewModel: RoutePreviewViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    RoutePreviewScreen(
        state = state,
        showSimulate = showSimulate,
        onBack = onBack,
        onRetry = viewModel::compute,
        onStep = viewModel::goTo,
        onVehicle = viewModel::selectVehicle,
        onSelect = viewModel::select,
        onCurvyTab = viewModel::showCurvy,
        onCurvyLevel = viewModel::selectLevel,
        onTripLoad = viewModel::setTripLoad,
        onAddStop = onAddStop,
        onRemoveStop = viewModel::removeStop,
        onMoveStop = viewModel::moveStop,
        onPlanEnergy = viewModel::planEnergyStops,
        satellite = satellite,
        onToggleSatellite = onToggleSatellite,
        onStart = { mode ->
            viewModel.started()
            onStart(mode)
        },
    )
}

internal val TIME = DateTimeFormatter.ofPattern("HH:mm")

/** "16 min · 4,0 km · aankomst 07:53", with cameras and roadworks when known. */
internal fun summary(
    route: Route,
    onRoute: OnRoute? = null,
    now: LocalTime = LocalTime.now(),
): String {
    val minutes = (route.durationSeconds / 60).roundToInt()
    val arrival = now.plusSeconds(route.durationSeconds.toLong()).format(TIME)
    val base = "${Format.minutes(minutes)} · ${Format.distance(route.lengthMeters.roundToInt())} · aankomst $arrival"
    return onRoute?.text?.takeIf { it.isNotEmpty() }?.let { "$base\n$it" } ?: base
}

@Composable
fun RoutePreviewScreen(
    state: RoutePreviewState,
    showSimulate: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onStart: (TripMode) -> Unit,
    onStep: (PlanStep) -> Unit = {},
    onVehicle: (String?) -> Unit = {},
    onSelect: (Int) -> Unit = {},
    onPlanEnergy: () -> Unit = {},
    onCurvyTab: (Boolean) -> Unit = {},
    onCurvyLevel: (CurvyLevel) -> Unit = {},
    onTripLoad: (TripLoad) -> Unit = {},
    onAddStop: () -> Unit = {},
    onRemoveStop: (Place) -> Unit = {},
    onMoveStop: (Place, Int) -> Unit = { _, _ -> },
    satellite: Boolean = false,
    onToggleSatellite: () -> Unit = {},
    /** The time the arrival is counted from; fixed in screenshot tests. */
    now: LocalTime = LocalTime.now(),
) {
    val t = BrumiTheme.current
    val choosing = state.step == PlanStep.ROUTE
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = isLandscape
        val panelMax = maxHeight * if (landscape) 0.85f else 0.62f
        val route = state.route
        // Every route that is on the map: the three choices, or the curvy routes at all four levels.
        val shown =
            if (choosing && state.curvyTab) {
                CurvyLevel.entries.mapNotNull { state.curvyRoutes[it] }
            } else {
                state.choices.map { it.route }
            }
        val camera =
            shown
                .flatMap { it.points }
                .takeIf { it.isNotEmpty() }
                ?.let { points -> overviewCamera(points).let { c -> c.copy(zoom = c.zoom - 0.4) } }
                ?: MapCamera(state.destination?.point ?: state.start, zoom = 13.0)
        val others = shown.filter { it !== route }
        ThemedMap(
            Modifier.fillMaxSize(),
            camera = camera,
            route = route?.points.orEmpty(),
            alternatives = others.map { it.points },
            // A tap on another route chooses it, as its row in the list does.
            onAlternativeClick =
                { i: Int ->
                    val picked = others.getOrNull(i)
                    if (picked != null) {
                        if (choosing && state.curvyTab) {
                            CurvyLevel.entries.firstOrNull { state.curvyRoutes[it] === picked }?.let(onCurvyLevel)
                        } else {
                            state.choices
                                .indexOfFirst { it.route === picked }
                                .takeIf { it >= 0 }
                                ?.let(onSelect)
                        }
                    }
                }.takeIf { choosing },
            anchor = if (landscape) MapAnchor(0.68f, 0.5f) else MapAnchor(0.5f, 0.36f),
            showVehicle = false,
            placeholderRoute = true,
            // Where the chosen route is held up: jams with their delay, closures, roadworks, accidents.
            marks =
                (if (choosing && !state.curvyTab) state.onRoute[state.selected]?.marks.orEmpty() else emptyList()) +
                    tripPins(state.start, state.stops, state.destination),
        )
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            t.slots.actionButton(
                ActionButtonParams(
                    null,
                    "back",
                    { if (choosing) onStep(PlanStep.TRIP) else onBack() },
                    contentDescription = "Terug",
                ),
                Modifier.align(Alignment.TopStart),
            )
            // As on the home screen: judge the route by what the roads really look like.
            t.slots.actionButton(
                ActionButtonParams(
                    null,
                    "satellite",
                    onToggleSatellite,
                    contentDescription = "Satellietweergave",
                    selected = satellite,
                ),
                Modifier.align(Alignment.TopEnd),
            )
            Column(
                Modifier
                    .align(if (landscape) Alignment.BottomStart else Alignment.BottomCenter)
                    .then(if (landscape) Modifier.width(380.dp) else Modifier.fillMaxWidth())
                    .heightIn(max = panelMax)
                    .themedSurface()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    t.typography.transform(state.destination?.name ?: "Route"),
                    style = t.typography.headline,
                    color = t.colors.onPanel,
                )
                if (choosing) {
                    RouteStep(state, now, onSelect, onCurvyTab, onCurvyLevel, onPlanEnergy)
                } else {
                    TripStep(state, now, onVehicle, onTripLoad, onAddStop, onRemoveStop, onMoveStop)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        state.error != null ->
                            t.slots.actionButton(
                                ActionButtonParams("Opnieuw", null, onRetry, ButtonEmphasis.Primary),
                                Modifier,
                            )
                        !choosing && state.choices.isNotEmpty() ->
                            t.slots.actionButton(
                                ActionButtonParams(
                                    "Route kiezen",
                                    null,
                                    { onStep(PlanStep.ROUTE) },
                                    ButtonEmphasis.Primary,
                                    prominent = true,
                                ),
                                Modifier,
                            )
                        choosing && route != null -> {
                            t.slots.actionButton(
                                ActionButtonParams("Start", null, {
                                    onStart(TripMode.GPS)
                                }, ButtonEmphasis.Primary, prominent = true),
                                Modifier,
                            )
                            if (showSimulate) {
                                t.slots.actionButton(
                                    ActionButtonParams("Simuleer rit", null, { onStart(TripMode.SIMULATE) }),
                                    Modifier,
                                )
                                if (state.canReplay) {
                                    t.slots.actionButton(
                                        ActionButtonParams("Spoor", null, { onStart(TripMode.REPLAY) }),
                                        Modifier,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        BackHandler(choosing) { onStep(PlanStep.TRIP) }
    }
}

/**
 * Step 1, where to: the destination, the stops on the way (sorted by dragging) and a lorry's load. The routes are
 * already planned and on the map; which one is chosen in step 2.
 */
@Composable
internal fun TripStep(
    state: RoutePreviewState,
    now: LocalTime,
    onVehicle: (String?) -> Unit,
    onTripLoad: (TripLoad) -> Unit,
    onAddStop: () -> Unit,
    onRemoveStop: (Place) -> Unit,
    onMoveStop: (Place, Int) -> Unit,
) {
    val t = BrumiTheme.current
    state.destination?.detail?.takeIf { it.isNotBlank() }?.let {
        Text(it, style = t.typography.caption, color = t.colors.onPanelMuted)
    }
    when {
        state.loading -> Busy("Routes berekenen…")
        state.error != null -> Text(state.error, style = t.typography.body, color = t.colors.onPanel)
        else ->
            Text(
                t.typography.transform(routesSummary(state.choices, now)),
                style = t.typography.title,
                color = t.colors.positiveText,
            )
    }
    if (state.stops.isEmpty()) {
        t.slots.actionButton(
            ActionButtonParams("Tussenstop toevoegen", "pin_add", onAddStop),
            Modifier.fillMaxWidth(),
        )
    } else {
        StopsEditor(state.stops, onMoveStop, onRemoveStop, onAddStop)
    }
    if (state.vehicles.isNotEmpty()) VehicleRow(state.vehicles, state.activeVehicleId, onVehicle)
    if (state.error == null) state.tripLoad?.let { TripLoadRow(it, onTripLoad) }
    if (state.demoStart) {
        Text(
            "Start vanaf Utrecht Centraal: je eigen locatie is niet bekend of ligt buiten Nederland, België, Luxemburg en Duitsland.",
            style = t.typography.caption,
            color = t.colors.onPanelMuted,
        )
    }
}

/** Step 2, which way: the usual choices or, in their own tab, the curvy routes; the range; then Start. */
@Composable
internal fun RouteStep(
    state: RoutePreviewState,
    now: LocalTime,
    onSelect: (Int) -> Unit,
    onCurvyTab: (Boolean) -> Unit,
    onCurvyLevel: (CurvyLevel) -> Unit,
    onPlanEnergy: () -> Unit,
) {
    val t = BrumiTheme.current
    stopsSummary(state.stops).takeIf { it.isNotEmpty() }?.let {
        Text("Via $it", style = t.typography.caption, color = t.colors.onPanelMuted)
    }
    state.vehicleNote?.let { Text(it, style = t.typography.caption, color = t.colors.onPanelMuted) }
    if (state.curvyOffered && !state.loading && state.error == null) {
        // Two tabs: the usual choices, and curvy roads with their four levels.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            t.slots.actionButton(
                ActionButtonParams("Routes", null, { onCurvyTab(false) }, selected = !state.curvyTab),
                Modifier.weight(1f),
            )
            t.slots.actionButton(
                ActionButtonParams("Bochtig", null, { onCurvyTab(true) }, selected = state.curvyTab),
                Modifier.weight(1f),
            )
        }
    }
    val route = state.route
    when {
        state.loading -> Busy("Routes berekenen…")
        state.error != null -> Text(state.error, style = t.typography.body, color = t.colors.onPanel)
        state.curvyTab -> {
            if (state.curvyLevel !in state.curvyRoutes) Busy("Bochtige routes berekenen…")
            CurvyLevel.entries.forEach { level ->
                val planned = state.curvyRoutes[level]
                ListRow(
                    title = level.label,
                    subtitle =
                        when {
                            level !in state.curvyRoutes -> "Berekenen…"
                            planned == null -> "Geen bochtige route gevonden"
                            else -> summary(planned, now = now)
                        },
                    trailing =
                        planned?.let { r ->
                            state.choices.firstOrNull()?.let { RoutePlanner.curvinessLabel(it.route, r) }
                        },
                    selected = level == state.curvyLevel,
                    onClick = { onCurvyLevel(level) },
                )
            }
        }
        state.choices.size > 1 -> {
            state.choices.forEachIndexed { i, c ->
                ListRow(
                    title = c.label,
                    subtitle = summary(c.route, now = now),
                    trailing = state.onRoute[i]?.text?.ifEmpty { null },
                    selected = i == state.selected,
                    onClick = { onSelect(i) },
                )
            }
        }
        route != null ->
            Text(
                t.typography.transform(summary(route, state.onRoute[state.selected], now)),
                style = t.typography.title,
                color = t.colors.positiveText,
            )
    }
    state.energy?.let { advice ->
        Text(
            advice.text,
            style = t.typography.body,
            color = if (advice.needsStop) t.colors.danger else t.colors.onPanel,
        )
        advice.stops.forEach { stop ->
            Text(
                (if (advice.energy.electric) "Laadstop: " else "Tankstop: ") + stop.label,
                style = t.typography.caption,
                color = t.colors.onPanelMuted,
            )
        }
        advice.problem?.let { Text(it, style = t.typography.caption, color = t.colors.onPanelMuted) }
        if (advice.needsStop) {
            t.slots.actionButton(
                ActionButtonParams(
                    if (advice.planning) "Bezig met plannen…" else advice.action,
                    if (advice.energy.electric) "charge" else "fuel",
                    { if (!advice.planning) onPlanEnergy() },
                ),
                Modifier,
            )
        }
    }
}

/**
 * "Voertuig: Golf · Wissel"; tap to see the driver's vehicles and pick another (or none) for this trip. The routes
 * are planned again for it.
 */
@Composable
internal fun VehicleRow(vehicles: List<Vehicle>, activeId: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val active = vehicles.firstOrNull { it.id == activeId }
    // Open, the row makes way for the choices: the active vehicle is then only the highlighted one among them.
    ListRow(
        title = if (open) "Kies je voertuig" else "Voertuig",
        subtitle = if (open) null else active?.title?.ifEmpty { null } ?: "Geen voertuig",
        trailing = if (open) "Sluit" else "Wissel",
        onClick = { open = !open },
    )
    if (!open) return
    vehicles.forEach { v ->
        ListRow(
            title = v.title.ifEmpty { "Voertuig" },
            subtitle = v.summary.ifEmpty { null },
            selected = v.id == activeId,
            onClick = {
                open = false
                onSelect(v.id)
            },
        )
    }
    ListRow(
        title = "Geen voertuig",
        subtitle = "Gewone auto, zonder voertuiggegevens",
        selected = active == null,
        onClick = {
            open = false
            onSelect(null)
        },
    )
}

/** "Deze rit: 32 t · 4,1 m hoog"; tap to change the weight and height, and the routes are planned again. */
@Composable
internal fun TripLoadRow(load: TripLoad, onChange: (TripLoad) -> Unit) {
    val t = BrumiTheme.current
    var editing by remember { mutableStateOf(false) }
    ListRow(
        title = "Deze rit",
        subtitle = load.text,
        trailing = if (editing) null else "Wijzig",
        selected = editing,
        onClick = { editing = !editing },
    )
    if (!editing) return
    val weight = rememberTextFieldState(load.weightT?.formatSize().orEmpty())
    val height = rememberTextFieldState(load.heightM?.formatSize().orEmpty())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextInputRow("Gewicht nu in ton", weight, Modifier.weight(1f), placeholder = "32", decimal = true)
        TextInputRow("Hoogte met lading in m", height, Modifier.weight(1f), placeholder = "4", decimal = true)
    }
    t.slots.actionButton(
        ActionButtonParams(
            "Route aanpassen",
            "check",
            {
                editing = false
                onChange(TripLoad(parseSize(weight.text, 1.0..60.0), parseSize(height.text, 1.0..5.0)))
            },
            ButtonEmphasis.Primary,
        ),
        Modifier.fillMaxWidth(),
    )
}
