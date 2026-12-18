package app.brumi.ui.search

import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.places.PlacesFeed
import app.brumi.core.data.places.chargingFor
import app.brumi.core.data.routing.Router
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.data.search.PlaceSearch
import app.brumi.core.data.search.alongRoute
import app.brumi.core.data.settings.MAX_MY_PLACES
import app.brumi.core.data.settings.MyPlace
import app.brumi.core.data.settings.SavedPlace
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.model.Format
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.trip.LocationSource
import app.brumi.trip.TripRepository
import app.brumi.ui.SearchDest
import app.brumi.ui.components.GroupTitle
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.ThemedBackground
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

/** What a choice in the search did. */
enum class SearchOutcome { DESTINATION, SAVED, STOP, NEW_DESTINATION }

/** What the search is for: a destination, places of a category nearby, or setting Thuis or Werk. */
data class SearchMode(
    val category: PlaceCategory? = null,
    val saveAs: SavedPlace? = null,
    /** Choosing a stop on the way during a trip; categories then search along the route. */
    val stop: Boolean = false,
    /** Choosing the address of one of my places: its id and name. */
    val placeId: String? = null,
    val placeName: String? = null,
    /** Parking or chargers around the destination of the trip; the one chosen replaces the destination. */
    val nearDestination: Boolean = false,
) {
    /** Just looking for somewhere to go: then my places are suggested before anything is typed. */
    val suggestsMyPlaces: Boolean get() = saveAs == null && placeId == null && category == null

    val placeholder: String
        get() =
            when {
                saveAs != null -> "Adres van ${saveAs.label.lowercase()}"
                placeId != null -> "Adres van ${placeName ?: "deze plaats"}"
                stop && category == null -> "Tussenstop: adres of naam"
                category != null -> "${category.label}: zoek op naam"
                else -> "Adres, plaats of naam"
            }

    val hint: String
        get() =
            when {
                saveAs != null -> "Kies het adres voor ${saveAs.label}."
                placeId != null -> "Kies het adres voor ${placeName ?: "deze plaats"}."
                nearDestination -> "Rond je bestemming. Kies er een en je rijdt er meteen heen."
                stop -> "Zoek een tussenstop, of kies tanken, laden of parkeren langs de route."
                else -> "Zoek een adres, plaats of naam."
            }
}

data class SearchUiState(
    val query: String = "",
    val results: List<Place> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val origin: GeoPoint? = null,
    /** Charging results: free points, power and price, where known. */
    val charging: Map<Place, MapPlace> = emptyMap(),
    /** My places with an address, most used first: suggested before anything is typed. */
    val myPlaces: List<MyPlace> = emptyList(),
    /** My places still has room for another place. */
    val canAddPlace: Boolean = false,
    /** Driving distance in meters to the places shown, once the router has answered. */
    val roadMeters: Map<GeoPoint, Int> = emptyMap(),
) {
    /** Over the road when known, otherwise as the crow flies. */
    fun distanceTo(point: GeoPoint): String? =
        roadMeters[point]?.let(Format::distance) ?: origin?.let { Format.distance(it.distanceTo(point).roundToInt()) }
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val search: PlaceSearch,
        private val location: LocationSource,
        private val trip: TripRepository,
        private val settings: SettingsRepository,
        private val places: PlacesFeed,
        private val router: Router,
    ) : ViewModel() {
        /** Driving distances already asked for, per start and place, so typing on does not ask again. */
        private val roadCache = mutableMapOf<Pair<GeoPoint, GeoPoint>, Int>()

        val mode: SearchMode =
            savedState.toRoute<SearchDest>().let { d ->
                SearchMode(
                    category = PlaceCategory.entries.firstOrNull { it.name == d.category },
                    saveAs = SavedPlace.entries.firstOrNull { it.name == d.saveAs },
                    stop = d.stop,
                    placeId = d.place,
                    nearDestination = d.nearDestination,
                )
            }
        val query = MutableStateFlow("")

        /** The category chosen with the chips in stop mode (or fixed by the quick pick). */
        val category = MutableStateFlow(mode.category)

        val state: StateFlow<SearchUiState> =
            combine(query.debounce(350), category) { q, c -> q to c }
                .transformLatest { (q, category) ->
                    val origin =
                        if (mode.nearDestination) {
                            trip.destination?.point ?: location.startPoint().point
                        } else if (mode.stop) {
                            trip.lastPosition ?: location.startPoint().point
                        } else {
                            location
                                .startPoint()
                                .point
                        }
                    if (q.trim().length < 2 && category != null) {
                        emit(SearchUiState(q, loading = true, origin = origin))
                        emit(
                            try {
                                val route = trip.route
                                val found =
                                    if (mode.stop && route != null) {
                                        search.alongRoute(category, route.points, origin)
                                    } else {
                                        search.nearby(category, origin)
                                    }
                                SearchUiState(q, found, origin = origin)
                            } catch (e: ServiceException) {
                                SearchUiState(q, error = e.message, origin = origin)
                            },
                        )
                        return@transformLatest
                    }
                    if (q.trim().length < 2) {
                        emit(SearchUiState(q, origin = origin))
                        return@transformLatest
                    }
                    emit(SearchUiState(q, loading = true, origin = origin))
                    emit(
                        try {
                            SearchUiState(q, search.search(q, origin), origin = origin)
                        } catch (e: ServiceException) {
                            SearchUiState(q, error = e.message, origin = origin)
                        },
                    )
                }.transformLatest { s ->
                    emit(s)
                    // Charging results first show at once, then with their live details.
                    if (category.value == PlaceCategory.CHARGING && !s.loading && s.results.isNotEmpty()) {
                        val details = places.chargingFor(s.results)
                        if (details.isNotEmpty()) emit(s.copy(charging = details))
                    }
                }.combine(settings.settings) { s, app ->
                    s.copy(
                        myPlaces =
                            app.myPlaces
                                .filter { it.place != null }
                                .withIndex()
                                .sortedWith(
                                    compareByDescending<IndexedValue<MyPlace>> { it.value.uses }.thenBy { it.index },
                                ).map { it.value },
                        canAddPlace = app.myPlaces.size < MAX_MY_PLACES,
                    )
                }.transformLatest { s ->
                    emit(s.copy(roadMeters = known(s)))
                    val origin = s.origin ?: return@transformLatest
                    val missing =
                        (s.results.map { it.point } + s.myPlaces.mapNotNull { it.place?.point })
                            .distinct()
                            .filter { (origin to it) !in roadCache }
                            .take(MAX_ROAD_DISTANCES)
                    if (s.loading || missing.isEmpty()) return@transformLatest
                    // A failed answer keeps the distances as the crow flies.
                    runCatching { router.roadDistances(origin, missing) }.getOrNull()?.let { meters ->
                        missing.zip(meters).forEach { (p, m) -> if (m != null) roadCache[origin to p] = m }
                        emit(s.copy(roadMeters = known(s)))
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

        private fun known(s: SearchUiState): Map<GeoPoint, Int> {
            val origin = s.origin ?: return emptyMap()
            return roadCache.filterKeys { it.first == origin }.mapKeys { it.key.second }
        }

        /** The name of the place whose address is chosen, for the placeholder. */
        val placeName: StateFlow<String?> =
            settings.settings
                .map { s -> s.myPlaces.firstOrNull { it.id == mode.placeId }?.name }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        /** Plans a route to [place], stores it as Thuis or Werk, or adds it as a stop. */
        fun choose(place: Place): SearchOutcome {
            if (mode.nearDestination) {
                trip.changeDestination(place)
                return SearchOutcome.NEW_DESTINATION
            }
            if (mode.stop) {
                trip.addStop(place)
                return SearchOutcome.STOP
            }
            mode.placeId?.let { id ->
                viewModelScope.launch { settings.setMyPlaceAddress(id, place) }
                return SearchOutcome.SAVED
            }
            val saveAs = mode.saveAs
            if (saveAs != null) {
                viewModelScope.launch { settings.setSavedPlace(saveAs, place) }
                return SearchOutcome.SAVED
            }
            trip.destination = place
            trip.route = null
            trip.clearStops(notify = false)
            return SearchOutcome.DESTINATION
        }
    }

/** My places whose name fits [query], as the list shows them while typing. */
internal fun matchingMyPlaces(
    state: SearchUiState,
    query: String,
): List<MyPlace> =
    if (query.isBlank()) state.myPlaces else state.myPlaces.filter { it.name.contains(query.trim(), ignoreCase = true) }

/**
 * The one place a search found, counting the fitting My places, or null when there are none or several.
 * After a spoken search that place is chosen without a tap.
 */
internal fun onlyCandidate(
    state: SearchUiState,
    mode: SearchMode,
): Place? {
    if (state.error != null || state.query.isBlank()) return null
    val mine = if (mode.suggestsMyPlaces) matchingMyPlaces(state, state.query).mapNotNull { it.place } else emptyList()
    return (mine + state.results).distinctBy { it.point }.singleOrNull()
}

/** [onChosen] gets true when a destination was chosen, false when Thuis or Werk was stored. */
@Composable
fun SearchRoute(
    onBack: () -> Unit,
    onChosen: (SearchOutcome) -> Unit,
    onAddPlace: () -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val category by viewModel.category.collectAsStateWithLifecycle()
    val placeName by viewModel.placeName.collectAsStateWithLifecycle()
    var spoken by remember { mutableStateOf<String?>(null) }

    /** The spoken text whose search is still awaited: one place found for it is chosen at once. */
    var awaitingVoice by remember { mutableStateOf<String?>(null) }
    val voice =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.let {
                    spoken = it
                    awaitingVoice = it
                }
        }
    val mode = viewModel.mode.copy(category = category, placeName = placeName)
    LaunchedEffect(awaitingVoice, state) {
        val asked = awaitingVoice ?: return@LaunchedEffect
        if (state.query != asked || state.loading) return@LaunchedEffect
        awaitingVoice = null
        onlyCandidate(state, mode)?.let { onChosen(viewModel.choose(it)) }
    }
    val context = LocalContext.current
    val voiceAvailable = remember { SpeechRecognizer.isRecognitionAvailable(context) }
    SearchScreen(
        query = query,
        state = state,
        mode = mode,
        onCategory = { viewModel.category.value = it },
        spoken = spoken,
        onQuery = { viewModel.query.value = it },
        onBack = onBack,
        onVoice =
            if (voiceAvailable) {
                {
                    voice.launch(
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "nl-NL")
                            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Waar wil je heen?"),
                    )
                }
            } else {
                null
            },
        onPick = { onChosen(viewModel.choose(it)) },
        onAddPlace = onAddPlace,
    )
}

@Composable
fun SearchScreen(
    query: String,
    state: SearchUiState,
    onQuery: (String) -> Unit,
    onBack: () -> Unit,
    onPick: (Place) -> Unit,
    mode: SearchMode = SearchMode(),
    spoken: String? = null,
    onVoice: (() -> Unit)? = null,
    onCategory: (PlaceCategory?) -> Unit = {},
    onAddPlace: (() -> Unit)? = null,
) {
    val t = BrumiTheme.current
    val focus = remember { FocusRequester() }
    val field = rememberTextFieldState(query)
    LaunchedEffect(Unit) { if (mode.category == null) focus.requestFocus() }
    LaunchedEffect(spoken) { spoken?.let { field.setTextAndPlaceCursorAtEnd(it) } }
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect(onQuery) }
    ThemedBackground(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                t.slots.actionButton(ActionButtonParams(null, "back", onBack, contentDescription = "Terug"), Modifier)
                Row(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .themedSurface(shape = t.shapes.controlShape)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ThemedIcon("search", t.colors.onPanel, size = 22.dp)
                    BasicTextField(
                        state = field,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = t.typography.title.copy(color = t.colors.onPanel),
                        cursorBrush = SolidColor(t.colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = { state.results.firstOrNull()?.let(onPick) },
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        decorator = { inner ->
                            if (field.text.isEmpty()) {
                                Text(
                                    t.typography.transform(mode.placeholder),
                                    style = t.typography.title,
                                    color = t.colors.onPanelMuted,
                                )
                            }
                            inner()
                        },
                    )
                    if (onVoice != null) {
                        ThemedIcon(
                            "mic",
                            t.colors.onPanel,
                            size = 22.dp,
                            modifier =
                                Modifier
                                    .clickable(role = Role.Button, onClickLabel = "Inspreken", onClick = onVoice)
                                    .semantics { contentDescription = "Zoeken met spraak" },
                        )
                    }
                }
            }
            if (mode.stop) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlaceCategory.entries.forEach { c ->
                        t.slots.actionButton(
                            ActionButtonParams(
                                c.label,
                                c.iconKey,
                                { onCategory(if (mode.category == c) null else c) },
                                selected = mode.category == c,
                            ),
                            Modifier,
                        )
                    }
                }
            }
            val message =
                when {
                    state.error != null -> state.error
                    state.loading -> "Zoeken…"
                    (query.trim().length >= 2 || mode.category != null) && state.results.isEmpty() -> NOTHING_FOUND
                    query.isBlank() && mode.suggestsMyPlaces && state.myPlaces.isNotEmpty() -> null
                    query.isBlank() && mode.category == null -> mode.hint
                    else -> null
                }
            message?.let {
                Text(
                    it,
                    style = t.typography.body,
                    color = t.colors.onPanel,
                    modifier = Modifier.fillMaxWidth().themedSurface(withEffect = false).padding(14.dp),
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (mode.suggestsMyPlaces) {
                    // Before typing: all of them. While typing: the ones whose name fits ("thuis", "werk").
                    val matches = matchingMyPlaces(state, query)
                    // While typing, My places and the search results are two lists: each gets a heading.
                    if (query.isNotBlank() && matches.isNotEmpty()) {
                        item(key = "mine-title") { GroupTitle("Mijn plaatsen", Modifier.padding(top = 4.dp)) }
                    }
                    items(matches, key = { "mine-" + it.id }) { mine ->
                        val place = mine.place ?: return@items
                        ListRow(
                            title = mine.name,
                            subtitle = listOf(place.name, place.detail).filter { it.isNotBlank() }.joinToString(", "),
                            trailing = state.distanceTo(place.point),
                            iconKey = mine.icon,
                            onClick = { onPick(place) },
                        )
                    }
                    if (query.isBlank() && state.canAddPlace && onAddPlace != null) {
                        item(key = "add-place") {
                            t.slots.actionButton(
                                ActionButtonParams("Plaats toevoegen", "pin_add", onAddPlace),
                                Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (query.isNotBlank() && matches.isNotEmpty() && state.results.isNotEmpty()) {
                        item(key = "results-title") { GroupTitle("Zoekresultaten", Modifier.padding(top = 12.dp)) }
                    }
                }
                items(state.results, key = { it.name + it.detail + it.point }) { place ->
                    val live = state.charging[place]
                    ListRow(
                        title = place.name,
                        // Power and price first: what the driver chooses a charger by.
                        subtitle =
                            listOfNotNull(live?.summary, place.detail.ifBlank { null })
                                .joinToString(" · ")
                                .ifEmpty { null },
                        trailing = state.distanceTo(place.point),
                        iconKey = mode.category?.iconKey ?: "pin",
                        onClick = { onPick(place) },
                    )
                }
            }
        }
    }
}

private const val NOTHING_FOUND = "Niets gevonden in Nederland, België, Luxemburg of Duitsland."

/** One matrix request is enough for a page of results and My places. */
private const val MAX_ROAD_DISTANCES = 25
