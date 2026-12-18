package app.brumi.car

import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.DurationSpan
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.PlaceListNavigationTemplate
import androidx.car.app.navigation.model.RoutePreviewNavigationTemplate
import androidx.car.app.versioning.CarAppApiLevels
import androidx.lifecycle.lifecycleScope
import app.brumi.core.model.Format
import app.brumi.core.model.Place
import app.brumi.core.model.ReportType
import app.brumi.core.model.Route
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Shared bits of the car screens: the theme's icons for the car, day or night as the car asks. */
abstract class BrumiCarScreen(
    carContext: CarContext,
    internal val bridge: CarBridge,
    protected val map: CarMapRenderer,
) : Screen(carContext) {
    internal val icons: CarIcons get() = CarIcons(bridge.theme.value, carContext.isDarkMode)

    protected fun action(
        title: String,
        iconKey: String? = null,
        onClick: () -> Unit,
    ): Action {
        val b = Action.Builder().setTitle(title).setOnClickListener(onClick)
        iconKey?.let { icons.glyph(it) }?.let(b::setIcon)
        return b.build()
    }

    /** The main button of a screen ("Start", "Ja") in the theme's accent, like the phone's primary button. */
    protected fun primaryAction(
        title: String,
        onClick: () -> Unit,
    ): Action =
        Action
            .Builder()
            .setTitle(title)
            .setBackgroundColor(icons.accent)
            .setOnClickListener(onClick)
            .build()

    /** An icon-only button: the map action strip allows no titles. */
    protected fun iconAction(
        iconKey: String,
        onClick: () -> Unit,
    ): Action =
        Action
            .Builder()
            .setIcon(icons.glyph(iconKey) ?: androidx.car.app.model.CarIcon.APP_ICON)
            .setOnClickListener(onClick)
            .build()

    /** The menu button (as on the phone). */
    protected fun menuAction(navigating: Boolean): Action =
        iconAction("menu") { screenManager.push(CarMenuScreen(carContext, bridge, map, navigating)) }

    /**
     * Only the host's pan button: without it the host passes no drags and pinches on the map, and a knob could
     * not move the map. Centre and zoom are the theme's own buttons on the map (CarMapRenderer).
     */
    protected fun mapActions(): ActionStrip = ActionStrip.Builder().addAction(Action.PAN).build()

    /** "12 km · Utrecht": the car wants a distance with every place. */
    protected fun withDistance(place: Place): CharSequence {
        val meters =
            bridge.position.value
                .distanceTo(place.point)
                .toInt()
        val text = SpannableString("  · ${place.detail.ifBlank { place.name }}")
        text.setSpan(DistanceSpan.create(CarGuidance.distance(meters)), 0, 1, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        return text
    }

    /** "12 km · Utrecht" as plain text, for the theme's own lists. */
    internal fun distanceText(place: Place): String {
        val meters =
            bridge.position.value
                .distanceTo(place.point)
                .toInt()
        return "${Format.distance(meters)} · ${place.detail.ifBlank { place.name }}"
    }

    internal fun openPlace(place: Place) {
        screenManager.push(CarRoutePreviewScreen(carContext, bridge, map, place))
    }
}

/** Start screen: Thuis, Werk and recent destinations next to the map, search and menu in the action strip. */
class CarHomeScreen(
    carContext: CarContext,
    bridge: CarBridge,
    map: CarMapRenderer,
) : CarPanelScreen(carContext, bridge, map) {
    private var places: List<CarPlace>? = null

    init {
        lifecycleScope.launch {
            bridge.shortcuts.collect {
                places = it
                refresh()
            }
        }
    }

    private fun hostActions(): List<Action> =
        listOf(
            action("Zoeken", "search") { search() },
            menuAction(navigating = false),
        )

    private fun search() = screenManager.push(CarFindScreen(carContext, bridge, map, stop = false))

    override fun hostAction(): Action = iconAction("search") { search() }

    override fun buttons(): List<CarButton> =
        listOf(
            CarButton("Zoeken", "search") { search() },
            CarButton(
                null,
                "menu",
                "Menu",
            ) { screenManager.push(CarMenuScreen(carContext, bridge, map, navigating = false)) },
        )

    override fun panel(): CarPanel {
        map.mode = CarMapMode.Browse
        return CarPanel.Items(
            owner = this,
            title = "Brumi",
            items =
                places?.take(MAX_ROWS)?.map { p ->
                    CarListItem(p.label, distanceText(p.place), p.iconKey) { openPlace(p.place) }
                },
            emptyMessage = EMPTY,
            onBack = null,
        )
    }

    override fun hostTemplate(): Template {
        map.mode = CarMapMode.Browse
        val b =
            PlaceListNavigationTemplate
                .Builder()
                .setTitle("Brumi")
                .setHeaderAction(Action.APP_ICON)
                .setActionStrip(ActionStrip.Builder().apply { hostActions().forEach(::addAction) }.build())
                .setMapActionStrip(mapActions())
        val list = places
        if (list == null) {
            b.setLoading(true)
        } else {
            val items = ItemList.Builder().setNoItemsMessage(EMPTY)
            list.take(MAX_ROWS).forEach { p ->
                val row =
                    Row
                        .Builder()
                        .setTitle(p.label)
                        .addText(withDistance(p.place))
                        .setOnClickListener { openPlace(p.place) }
                icons.glyph(p.iconKey)?.let { row.setImage(it, Row.IMAGE_TYPE_ICON) }
                items.addItem(row.build())
            }
            b.setItemList(items.build())
        }
        return b.build()
    }

    private companion object {
        const val MAX_ROWS = 6
        const val EMPTY = "Nog geen bestemmingen. Zoek een adres."
    }
}

/** Search by voice (the car's keyboard only works while parked); [stop] adds the place as a stop to the trip. */
class CarSearchScreen(
    carContext: CarContext,
    bridge: CarBridge,
    map: CarMapRenderer,
    private val stop: Boolean = false,
) : BrumiCarScreen(carContext, bridge, map) {
    private var results: List<Place> = emptyList()
    private var query = ""
    private var loading = false
    private var job: Job? = null

    override fun onGetTemplate(): Template {
        val items =
            ItemList.Builder().setNoItemsMessage(
                if (query.isBlank()) "Zeg of typ een adres" else "Niets gevonden",
            )
        results.take(MAX_RESULTS).forEach { p ->
            items.addItem(
                Row
                    .Builder()
                    .setTitle(p.name)
                    .addText(withDistance(p))
                    .setOnClickListener { if (stop) addStop(p) else openPlace(p) }
                    .build(),
            )
        }
        return SearchTemplate
            .Builder(
                object : SearchTemplate.SearchCallback {
                    override fun onSearchTextChanged(searchText: String) = Unit

                    override fun onSearchSubmitted(searchText: String) {
                        // A host that passes taps: the results in the theme's list; otherwise in this screen.
                        if (map.hostLevel() >= CarAppApiLevels.LEVEL_5) {
                            screenManager.push(
                                CarPlacesScreen(carContext, bridge, map, searchText, "pin", stop, "Niets gevonden") {
                                    bridge.search(searchText)
                                },
                            )
                        } else {
                            find(searchText)
                        }
                    }
                },
            ).setHeaderAction(Action.BACK)
            .setSearchHint(if (stop) "Tussenstop zoeken" else "Waar wil je heen?")
            .setShowKeyboardByDefault(false)
            .setLoading(loading)
            .apply { if (!loading) setItemList(items.build()) }
            .build()
    }

    private fun find(text: String) {
        query = text
        job?.cancel()
        loading = true
        invalidate()
        job =
            lifecycleScope.launch {
                results = runCatching { bridge.search(text) }.getOrDefault(emptyList())
                loading = false
                invalidate()
            }
    }

    private companion object {
        const val MAX_RESULTS = 6
    }
}

/** Route choice: the alternatives on the map, start with one tap. */
class CarRoutePreviewScreen(
    carContext: CarContext,
    bridge: CarBridge,
    map: CarMapRenderer,
    private val place: Place,
) : CarPanelScreen(carContext, bridge, map) {
    private var choices: List<CarRouteChoice>? = null
    private var selected = 0
    private var error: String? = null
    private var energy: CarEnergyAdvice? = null
    private var planning = false

    /** The curvy route, beside the other choices once it turns out to go another way; and its level. */
    private var curvy: CarRouteChoice? = null
    private var curvyLevel: CarCurvyLevel? = null

    /** The choices with the curvy route last, as listed and drawn. */
    private val shown: List<CarRouteChoice>? get() = choices?.let { it + listOfNotNull(curvy) }

    private val curvySelected: Boolean get() = curvy != null && selected == choices?.size

    init {
        lifecycleScope.launch {
            try {
                val c = bridge.plan(place)
                choices = c
                c.firstOrNull()?.let { bridge.choose(it.route) }
                map.mode = CarMapMode.Preview(c.map { it.route }, 0)
                energy = c.firstOrNull()?.let { bridge.energyAdvice(it.route) }
            } catch (e: Exception) {
                error = e.message ?: "Route lukt niet"
            }
            refresh()
            if (error == null) planCurvy(bridge.curvyLevel() ?: return@launch, quiet = true)
        }
    }

    /**
     * Plans the curvy route at [level]. Without a real other way the row goes, or stays as it was with a message
     * when the driver picked the level ([quiet] is false).
     */
    private suspend fun planCurvy(level: CarCurvyLevel, quiet: Boolean) {
        val found = runCatching { bridge.curvy(level) }.getOrNull()
        if (found == null) {
            if (!quiet) {
                CarToast
                    .makeText(carContext, "${level.label}: geen andere weg dan de snelste", CarToast.LENGTH_LONG)
                    .show()
            }
            if (curvy == null || !quiet) return
        }
        curvy = found
        curvyLevel = level
        val list = shown ?: return
        if (selected >= list.size) selected = 0
        list.getOrNull(selected)?.let { bridge.choose(it.route) }
        map.mode = CarMapMode.Preview(list.map { it.route }, selected)
        refresh()
    }

    /** The driver picks how curvy: the level screen, then the route at that level. */
    private fun chooseLevel() {
        screenManager.push(
            CarCurvyLevelScreen(carContext, bridge, map, curvyLevel) { level ->
                lifecycleScope.launch { planCurvy(level, quiet = false) }
            },
        )
    }

    /** The driver accepted the advice: plan charging or fuel stops, then show the route through them. */
    private fun planEnergy() {
        val route = shown?.getOrNull(selected)?.route ?: return
        if (planning) return
        planning = true
        refresh()
        lifecycleScope.launch {
            try {
                val c = bridge.planEnergyStops(route)
                if (c.isNotEmpty()) {
                    // The route through the stops replaces all choices, the curvy one too.
                    curvy = null
                    choices = c
                    selected = 0
                    map.mode = CarMapMode.Preview(c.map { it.route }, 0)
                    energy = bridge.energyAdvice(c.first().route)
                }
            } catch (e: Exception) {
                energy = energy?.copy(text = e.message ?: "Stops plannen lukt niet", action = null)
            }
            planning = false
            refresh()
        }
    }

    /** With the curvy route chosen: the row to pick another level. */
    private fun levelItems(): List<CarListItem> =
        if (curvySelected) {
            listOf(CarListItem("Niveau", curvyLevel?.label, iconKey = "route") { chooseLevel() })
        } else {
            emptyList()
        }

    /** Rows for the range: the advice, the planned stops and the action to plan them. */
    private fun energyItems(): List<CarListItem> {
        val e = energy ?: return emptyList()
        val action = e.action
        return listOf(CarListItem(e.text, iconKey = "charge") { }) +
            e.stops.map { CarListItem(it, iconKey = "pin") { } } +
            listOfNotNull(
                action?.let {
                    CarListItem(
                        if (planning) "Bezig met plannen…" else it,
                        iconKey = "charge",
                        primary = true,
                    ) { planEnergy() }
                },
            )
    }

    private fun select(i: Int) {
        val list = shown ?: return
        selected = i
        bridge.choose(list[i].route)
        map.mode = CarMapMode.Preview(list.map { it.route }, i)
        refresh()
    }

    override fun buttons(): List<CarButton> =
        if (bridge.canSimulate && choices != null) {
            listOf(CarButton("Simuleer", "route") { startTrip(simulate = true) })
        } else {
            emptyList()
        }

    override fun panel(): CarPanel {
        val list = shown
        val err = error
        val items =
            when {
                err != null -> listOf(CarListItem(err, iconKey = "back") { screenManager.pop() })
                list == null -> null
                else ->
                    list.mapIndexed { i, c ->
                        val minutes = (c.route.durationSeconds / 60).toInt()
                        CarListItem(
                            c.label,
                            listOfNotNull(
                                Format.minutes(minutes),
                                Format.distance(c.route.lengthMeters.toInt()),
                                c.detail,
                            ).joinToString(" · "),
                            iconKey = "route",
                            selected = i == selected,
                        ) { select(i) }
                    } + levelItems() + energyItems() +
                        CarListItem(
                            "Start",
                            iconKey = "straight",
                            primary = energy?.action == null,
                        ) { startTrip(simulate = false) }
            }
        return CarPanel.Items(this, place.name, items, "Geen route", onBack = { screenManager.pop() })
    }

    override fun hostTemplate(): Template {
        error?.let { msg ->
            return MessageTemplate
                .Builder(msg)
                .setTitle(place.name)
                .setHeaderAction(Action.BACK)
                .addAction(action("Terug") { screenManager.pop() })
                .build()
        }
        val b =
            RoutePreviewNavigationTemplate
                .Builder()
                .setTitle(place.name)
                .setHeaderAction(Action.BACK)
        val list = shown
        if (list == null) return b.setLoading(true).build()
        val items =
            ItemList
                .Builder()
                .setOnSelectedListener { i -> select(i) }
                .setSelectedIndex(selected)
        val advice = energy
        list.forEachIndexed { i, c ->
            items.addItem(
                Row
                    .Builder()
                    .setTitle(c.label)
                    .addText(durationAndDistance(c.route))
                    .apply { c.detail?.let { addText(it) } }
                    .apply { if (i == selected && advice != null) addText(advice.text) }
                    .build(),
            )
        }
        b.setItemList(items.build())
        b.setNavigateAction(primaryAction("Start") { startTrip(simulate = false) })
        // The host allows two actions here: the level of the curvy route goes before a simulated drive.
        val actions =
            listOfNotNull(
                advice?.action?.let { action(if (planning) "Plannen…" else it) { planEnergy() } },
                if (curvySelected) action("Niveau") { chooseLevel() } else null,
                if (bridge.canSimulate) action("Simuleer") { startTrip(simulate = true) } else null,
            ).take(2)
        if (actions.isNotEmpty()) {
            b.setActionStrip(ActionStrip.Builder().apply { actions.forEach { addAction(it) } }.build())
        }
        return b.build()
    }

    /**
     * "25 min · 18 km" with the spans the host requires: a route preview row without a duration or
     * distance span makes the template invalid and the app crash in the car.
     */
    private fun durationAndDistance(route: Route): CharSequence {
        val minutes = (route.durationSeconds / 60).toInt()
        val time = Format.minutes(minutes)
        val distance = Format.distance(route.lengthMeters.toInt())
        val text = SpannableString("$time · $distance")
        text.setSpan(
            DurationSpan.create(route.durationSeconds.toLong()),
            0,
            time.length,
            Spanned.SPAN_INCLUSIVE_EXCLUSIVE,
        )
        val km = route.lengthMeters / 1000.0
        val span =
            if (km >= 1) {
                DistanceSpan.create(Distance.create(km, Distance.UNIT_KILOMETERS))
            } else {
                DistanceSpan.create(Distance.create(route.lengthMeters, Distance.UNIT_METERS))
            }
        text.setSpan(span, time.length + 3, text.length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        return text
    }

    private fun startTrip(simulate: Boolean) {
        bridge.start(simulate)
        screenManager.popToRoot()
        screenManager.push(CarNavigationScreen(carContext, bridge, map))
    }
}

/** Report: the report types in the theme's own tiles; one tap reports here and goes back. */
class CarReportScreen(
    carContext: CarContext,
    bridge: CarBridge,
    map: CarMapRenderer,
) : CarPanelScreen(carContext, bridge, map) {
    private fun report(type: ReportType) {
        bridge.report(type)
        CarToast.makeText(carContext, "${type.label} gemeld. Bedankt!", CarToast.LENGTH_SHORT).show()
        // Straight back to the trip, also when reporting from the menu.
        screenManager.popTo(NAV_MARKER)
    }

    override fun panel(): CarPanel =
        CarPanel.Report(this, "Melden", bridge.reportTypes(), ::report, onBack = { screenManager.pop() })

    override fun hostTemplate(): Template {
        val items = ItemList.Builder()
        bridge.reportTypes().forEach { type ->
            items.addItem(
                GridItem
                    .Builder()
                    .setTitle(type.label)
                    .setImage(icons.report(type), GridItem.IMAGE_TYPE_LARGE)
                    .setOnClickListener { report(type) }
                    .build(),
            )
        }
        return GridTemplate
            .Builder()
            .setTitle("Melden")
            .setHeaderAction(Action.BACK)
            .setSingleList(items.build())
            .build()
    }
}

/** After arriving: a short message; rating is done on the phone. */
class CarArrivalScreen(
    carContext: CarContext,
    bridge: CarBridge,
    map: CarMapRenderer,
    private val destination: String,
) : BrumiCarScreen(carContext, bridge, map) {
    override fun onGetTemplate(): Template =
        MessageTemplate
            .Builder("Je bent aangekomen bij $destination")
            .setTitle("Aangekomen")
            .setIcon(icons.glyph("flag") ?: CarIcon.APP_ICON)
            .addAction(
                action("Klaar") {
                    bridge.stop()
                    screenManager.popToRoot()
                },
            ).build()
}

/** A question with two answers, for cars without alerts (Car API below 5); either answer closes it. */
class CarQuestionScreen(
    carContext: CarContext,
    bridge: CarBridge,
    map: CarMapRenderer,
    private val question: String,
    private val yes: Pair<String, () -> Unit>,
    private val no: Pair<String, () -> Unit>,
) : BrumiCarScreen(carContext, bridge, map) {
    override fun onGetTemplate(): Template =
        MessageTemplate
            .Builder(question)
            .setHeaderAction(Action.BACK)
            .addAction(
                action(yes.first) {
                    yes.second()
                    screenManager.pop()
                },
            ).addAction(
                action(no.first) {
                    no.second()
                    screenManager.pop()
                },
            ).build()
}

/** Waits for the shared trip to have a route before showing it (start from the car or the phone). */
internal suspend fun CarBridge.awaitTrip() = trip.first { it != null }
