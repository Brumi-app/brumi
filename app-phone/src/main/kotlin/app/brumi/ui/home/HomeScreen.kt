package app.brumi.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.brumi.core.data.history.RecentDestination
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.data.settings.AppSettings
import app.brumi.core.data.settings.SavedPlace
import app.brumi.core.map.IMAGERY_CREDITS
import app.brumi.core.map.MapAnchor
import app.brumi.core.map.MapCamera
import app.brumi.core.map.PlaceholderScene
import app.brumi.core.map.ThemedMap
import app.brumi.core.map.browseTilt
import app.brumi.core.model.Format
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.MapArea
import app.brumi.core.model.MapMark
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.RoadClosure
import app.brumi.core.model.ToastMessage
import app.brumi.core.model.toMark
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Edge
import app.brumi.core.theme.components.SlideIn
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.core.theme.slots.ToastParams
import app.brumi.ui.ChosenLocation
import app.brumi.ui.components.ClosureDetailsPage
import app.brumi.ui.components.ClosureInfo
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.PlaceDetailsPage
import app.brumi.ui.components.SectionTitle
import app.brumi.ui.components.isLandscape
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ln

/** State of the start screen (free map). */
data class HomeUiState(
    val recent: List<RecentDestination>,
    val showTraffic: Boolean,
    val satellite: Boolean = false,
    val zoom: Float = 1f,
    val toast: ToastMessage? = null,
    /** Real map camera; null shows the placeholder map. */
    val camera: MapCamera? = null,
    /** Live traffic layer around the position. */
    val trafficGeoJson: String? = null,
    /** A point chosen with a long press. */
    val chosen: ChosenLocation? = null,
    /** A trip that was stopped before arriving. */
    val resume: Place? = null,
    /** Charging locations and fuel stations on screen, as the settings ask. */
    val places: List<MapPlace> = emptyList(),
    /** Closures and roadworks around, always shown. */
    val closures: List<MapMark> = emptyList(),
    /** A charging location or fuel station tapped on the map. */
    val selectedPlace: MapPlace? = null,
    /** A closure or roadworks tapped on the map. */
    val selectedClosure: ClosureInfo? = null,
    /** Own position, for the distance to [selectedPlace]. */
    val position: GeoPoint? = null,
    /** The driver moved the map away from the own position: the recent list makes room. */
    val mapMoved: Boolean = false,
    /** The map is turned away from north: a button turns it back. */
    val mapRotated: Boolean = false,
    /** Raised to turn the map back to north. */
    val northUp: Int = 0,
)

/** Actions on the start screen. */
data class HomeActions(
    val onSearch: () -> Unit = {},
    val onOpenMenu: () -> Unit = {},
    val onToggleTraffic: () -> Unit = {},
    val onToggleSatellite: () -> Unit = {},
    val onZoomIn: () -> Unit = {},
    val onZoomOut: () -> Unit = {},
    val onLocate: () -> Unit = {},
    val onQuickPick: (String) -> Unit = {},
    val onRecent: (RecentDestination) -> Unit = {},
    val onShowHistory: () -> Unit = {},
    val onMapMoved: () -> Unit = {},
    val onLongPress: (GeoPoint) -> Unit = {},
    val onClearChosen: () -> Unit = {},
    val onRouteToChosen: (Place) -> Unit = {},
    val onResume: (Place) -> Unit = {},
    val onDismissResume: () -> Unit = {},
    val onMapArea: (MapArea) -> Unit = {},
    val onPlaceClick: (MapPlace?) -> Unit = {},
    val onClosureClick: (RoadClosure?) -> Unit = {},
    val onMapRotated: (Boolean) -> Unit = {},
    val onNorthUp: () -> Unit = {},
)

@Composable
fun HomeRoute(
    settings: AppSettings,
    recent: List<RecentDestination>,
    position: GeoPoint?,
    onToggleTraffic: () -> Unit,
    onToggleSatellite: () -> Unit = {},
    onOpenMenu: () -> Unit,
    onSearch: () -> Unit,
    onPlace: (Place) -> Unit,
    onSavedPlace: (SavedPlace) -> Unit,
    onCategory: (PlaceCategory) -> Unit,
    onShowHistory: () -> Unit,
    chosen: ChosenLocation?,
    onChoose: (GeoPoint?) -> Unit,
    message: String? = null,
    resume: Place? = null,
    onDismissResume: () -> Unit = {},
    traffic: String? = null,
    places: List<MapPlace> = emptyList(),
    closures: List<RoadClosure> = emptyList(),
    onMapArea: (MapArea) -> Unit = {},
    selectedClosure: ClosureInfo? = null,
    onClosure: (RoadClosure?) -> Unit = {},
) {
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var follow by rememberSaveable { mutableStateOf(true) }
    var toast by remember { mutableStateOf<ToastMessage?>(null) }
    var selectedPlace by remember { mutableStateOf<MapPlace?>(null) }
    var rotated by remember { mutableStateOf(false) }
    var northUp by remember { mutableIntStateOf(0) }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(3_500)
            toast = null
        }
    }
    LaunchedEffect(message) { if (message != null) toast = ToastMessage(message) }
    HomeScreen(
        state =
            HomeUiState(
                recent = recent,
                showTraffic = settings.showTraffic,
                satellite = settings.satellite,
                zoom = zoom,
                toast = toast,
                camera =
                    position?.let {
                        MapCamera(
                            it,
                            zoom = 15.0 + ln(zoom.toDouble()) / ln(2.0),
                            tilt = browseTilt(BrumiTheme.current.map),
                            follow = follow,
                        )
                    },
                chosen = chosen,
                resume = resume,
                trafficGeoJson = traffic,
                places = places,
                closures = remember(closures) { closures.map { it.toMark() } },
                selectedPlace = selectedPlace,
                selectedClosure = selectedClosure,
                position = position,
                mapMoved = !follow,
                mapRotated = rotated,
                northUp = northUp,
            ),
        actions =
            HomeActions(
                onSearch = onSearch,
                onOpenMenu = onOpenMenu,
                onToggleTraffic = {
                    onToggleTraffic()
                    toast = ToastMessage(if (settings.showTraffic) "Verkeer verborgen" else "Verkeer zichtbaar")
                },
                onToggleSatellite = {
                    onToggleSatellite()
                    toast = ToastMessage(if (settings.satellite) "Kaartweergave" else "Satellietweergave")
                },
                onZoomIn = { zoom = (zoom * 1.3f).coerceAtMost(4f) },
                onZoomOut = { zoom = (zoom / 1.3f).coerceAtLeast(0.6f) },
                onLocate = {
                    zoom = 1f
                    follow = true
                },
                onMapMoved = { follow = false },
                onMapArea = onMapArea,
                onPlaceClick = {
                    onClosure(null)
                    selectedPlace = it
                },
                onClosureClick = {
                    selectedPlace = null
                    onClosure(it)
                },
                onMapRotated = { rotated = it },
                onNorthUp = { northUp++ },
                onQuickPick = { pick ->
                    // My places are the first suggestions in the search, most used first.
                    if (pick == MY_PLACES) onSearch()
                    SavedPlace.entries.firstOrNull { it.label == pick }?.let { which ->
                        val saved = if (which == SavedPlace.HOME) settings.home else settings.work
                        if (saved != null) onPlace(saved) else onSavedPlace(which)
                    }
                    PlaceCategory.entries.firstOrNull { it.label == pick }?.let(onCategory)
                },
                onRecent = { onPlace(Place(it.name, it.address, GeoPoint(it.latitude, it.longitude))) },
                onShowHistory = onShowHistory,
                onLongPress = {
                    follow = false
                    onChoose(it)
                },
                onClearChosen = { onChoose(null) },
                onRouteToChosen = {
                    onChoose(null)
                    onPlace(it)
                },
                onResume = {
                    onDismissResume()
                    onPlace(it)
                },
                onDismissResume = onDismissResume,
            ),
    )
}

private const val MY_PLACES = "Mijn plaatsen"

private val QUICK_PICKS =
    listOf(
        "Thuis" to "home",
        "Werk" to "work",
        MY_PLACES to "star",
        "Tanken" to "fuel",
        "Laden" to "charge",
        "Parkeren" to "parking",
    )

@Composable
fun HomeScreen(state: HomeUiState, actions: HomeActions) {
    val t = BrumiTheme.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = isLandscape
        ThemedMap(
            Modifier.fillMaxSize(),
            camera = state.camera,
            anchor = if (landscape) MapAnchor(0.68f, 0.62f) else MapAnchor(0.5f, 0.6f),
            onUserMovedMap = actions.onMapMoved,
            placeholderScene = PlaceholderScene.City,
            showTraffic = state.showTraffic,
            zoom = state.zoom,
            onLongPress = actions.onLongPress,
            pin = state.chosen?.point,
            traffic = state.trafficGeoJson,
            // Places first, so closures are drawn on top of them.
            marks = state.places.map { MapMark.Place(it.point, it) } + state.closures,
            onVisibleArea = actions.onMapArea,
            onPlaceClick = actions.onPlaceClick,
            onClosureClick = actions.onClosureClick,
            onRotated = actions.onMapRotated,
            northUp = state.northUp,
        )

        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            // One column for search, quick picks and the bottom sheet, so they never overlap on a low screen.
            Column(
                Modifier
                    .fillMaxHeight()
                    .then(if (landscape) Modifier.width(360.dp) else Modifier.fillMaxWidth()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SearchBar(Modifier.weight(1f), actions.onSearch)
                    t.slots.actionButton(
                        ActionButtonParams(
                            null,
                            "menu",
                            actions.onOpenMenu,
                            contentDescription = "Menu en instellingen",
                        ),
                        Modifier,
                    )
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QUICK_PICKS.forEach { (label, icon) -> QuickPickChip(label, icon) { actions.onQuickPick(label) } }
                }
                // Recent destinations, below the quick picks; the sheet scrolls when the screen is too low for it.
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
                ) {
                    state.toast?.let { t.slots.toast(ToastParams(it), Modifier.fillMaxWidth()) }
                    val chosen = state.chosen
                    val resume = state.resume
                    // One sheet at a time, sliding up from the bottom; none while the driver looks around the map.
                    val sheet =
                        when {
                            chosen != null -> chosen
                            resume != null -> resume
                            state.selectedPlace != null -> null
                            !state.mapMoved -> state.recent
                            else -> null
                        }
                    SlideIn(sheet, Edge.BOTTOM, Modifier.weight(1f, fill = false)) { s ->
                        // The scroll area cuts off at its edge: room for what a theme puts on top of the sheet.
                        Box(Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                            when (s) {
                                is ChosenLocation -> ChosenSheet(s, actions)
                                is Place -> ResumeSheet(s, actions)
                                else -> RecentSheet(state.recent, actions)
                            }
                        }
                    }
                    Text(
                        "© OpenStreetMap-bijdragers · OpenFreeMap" + if (t.map.imagery) " · $IMAGERY_CREDITS" else "",
                        style = t.typography.caption,
                        color = t.map.label,
                    )
                }
            }
            // Map buttons on the right.
            Column(Modifier.align(Alignment.CenterEnd), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.mapRotated) {
                    t.slots.actionButton(
                        ActionButtonParams(null, "north", actions.onNorthUp, contentDescription = "Noorden boven"),
                        Modifier,
                    )
                }
                t.slots.actionButton(
                    ActionButtonParams(
                        null,
                        "traffic",
                        actions.onToggleTraffic,
                        contentDescription =
                            if (state.showTraffic) "Verkeer aan, tik om te verbergen" else "Verkeer tonen",
                        selected = state.showTraffic,
                    ),
                    Modifier,
                )
                t.slots.actionButton(
                    ActionButtonParams(
                        null,
                        "satellite",
                        actions.onToggleSatellite,
                        contentDescription =
                            if (state.satellite) "Satellietweergave: aan" else "Satellietweergave: uit",
                        selected = state.satellite,
                    ),
                    Modifier,
                )
                t.slots.actionButton(
                    ActionButtonParams(null, "zoom_in", actions.onZoomIn, contentDescription = "Inzoomen"),
                    Modifier,
                )
                t.slots.actionButton(
                    ActionButtonParams(null, "zoom_out", actions.onZoomOut, contentDescription = "Uitzoomen"),
                    Modifier,
                )
                t.slots.actionButton(
                    ActionButtonParams(null, "locate", actions.onLocate, contentDescription = "Naar mijn locatie"),
                    Modifier,
                )
            }
            SlideIn(state.selectedPlace, Edge.BOTTOM) { selected ->
                PlaceDetailsPage(
                    selected,
                    state.position,
                    "Navigeer hierheen",
                    onPrimary = {
                        actions.onPlaceClick(null)
                        actions.onRouteToChosen(it)
                    },
                    onClose = { actions.onPlaceClick(null) },
                )
            }
            SlideIn(state.selectedClosure, Edge.BOTTOM) { info ->
                ClosureDetailsPage(info, state.position, onClose = { actions.onClosureClick(null) })
            }
        }
    }
}

@Composable
private fun SearchBar(modifier: Modifier, onClick: () -> Unit) {
    val t = BrumiTheme.current
    Row(
        modifier
            .heightIn(min = 52.dp)
            .themedSurface(shape = t.shapes.controlShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ThemedIcon("search", t.colors.onPanel, size = 22.dp)
        Text(t.typography.transform("Waar wil je heen?"), style = t.typography.title, color = t.colors.onPanel)
    }
}

@Composable
private fun QuickPickChip(label: String, iconKey: String, onClick: () -> Unit) {
    val t = BrumiTheme.current
    Row(
        Modifier
            .height(40.dp)
            .themedSurface(shape = t.shapes.controlShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ThemedIcon(iconKey, t.colors.onPanel, size = 18.dp)
        Text(t.typography.transform(label), style = t.typography.label, color = t.colors.onPanel)
    }
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private val DATE = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("nl-NL"))

/** "vandaag 07:14", "gisteren 18:02" or "3 dec": the app speaks Dutch whatever the phone language. */
internal fun visitedLabel(
    epochMillis: Long,
    today: LocalDate = LocalDate.now(),
): String {
    val at = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
    return when (at.toLocalDate()) {
        today -> "vandaag ${TIME.format(at)}"
        today.minusDays(1) -> "gisteren ${TIME.format(at)}"
        else -> DATE.format(at).trimEnd('.')
    }
}

@Composable
private fun ChosenSheet(chosen: ChosenLocation, actions: HomeActions) {
    val t = BrumiTheme.current
    Column(Modifier.fillMaxWidth().themedSurface().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Gekozen locatie")
        val place = chosen.place
        ListRow(
            title = place?.name ?: "Adres zoeken…",
            subtitle = place?.detail?.ifBlank { null },
            iconKey = "pin",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            t.slots.actionButton(
                ActionButtonParams("Wissen", "close", actions.onClearChosen),
                Modifier.weight(1f),
            )
            t.slots.actionButton(
                ActionButtonParams(
                    "Route",
                    "route",
                    { place?.let(actions.onRouteToChosen) },
                    ButtonEmphasis.Primary,
                ),
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ResumeSheet(place: Place, actions: HomeActions) {
    val t = BrumiTheme.current
    Column(Modifier.fillMaxWidth().themedSurface().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Rit hervatten?")
        ListRow(title = place.name, subtitle = place.detail.ifBlank { null }, iconKey = "flag")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            t.slots.actionButton(ActionButtonParams("Nee", "close", actions.onDismissResume), Modifier.weight(1f))
            t.slots.actionButton(
                ActionButtonParams("Hervatten", "route", { actions.onResume(place) }, ButtonEmphasis.Primary),
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RecentSheet(recent: List<RecentDestination>, actions: HomeActions) {
    val t = BrumiTheme.current
    val last = recent.firstOrNull()
    if (last == null) {
        Text(
            "Nog geen ritten. Je laatste bestemmingen verschijnen hier.",
            style = t.typography.body,
            color = t.colors.onPanel,
            modifier = Modifier.fillMaxWidth().themedSurface().padding(14.dp),
        )
        return
    }
    // Compact: the last two destinations, one tap to drive, and a button to the rest. The map keeps its room.
    Column(
        Modifier.fillMaxWidth().themedSurface().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(t.typography.transform("Recent"), style = t.typography.label, color = t.colors.onPanel)
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ListRow(
                title = last.name,
                subtitle = "${last.address} · ${visitedLabel(last.visitedAtEpochMillis)}",
                trailing = Format.distance(last.distanceMeters),
                iconKey = "clock",
                onClick = { actions.onRecent(last) },
                modifier = Modifier.weight(1f),
            )
            t.slots.actionButton(
                ActionButtonParams(
                    "Meer",
                    null,
                    actions.onShowHistory,
                    contentDescription = "Alle recente bestemmingen",
                ),
                Modifier.fillMaxHeight(),
            )
        }
        recent.getOrNull(1)?.let { second ->
            ListRow(
                title = second.name,
                subtitle = "${second.address} · ${visitedLabel(second.visitedAtEpochMillis)}",
                trailing = Format.distance(second.distanceMeters),
                iconKey = "clock",
                onClick = { actions.onRecent(second) },
            )
        }
    }
}
