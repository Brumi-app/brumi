package app.brumi.core.theme.slots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brumi.core.model.Format
import app.brumi.core.model.MatrixAspect
import app.brumi.core.model.PinKind
import app.brumi.core.model.PlaceKind
import app.brumi.core.model.ReportType
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.ResolvedTheme
import app.brumi.core.theme.components.ChangeFromTop
import app.brumi.core.theme.components.Edge
import app.brumi.core.theme.components.ReportBadge
import app.brumi.core.theme.components.SlideIn
import app.brumi.core.theme.components.SurfaceRole
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.speedTint
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.tokens.ReportTileStyle

/** Standard implementations of every slot, following the classic designs (ontwerpen/Main, KlassiekDonker). */
object DefaultSlots {
    val navigationHud: Slot<NavigationHudParams> = { p, m -> DefaultNavigationHud(p, m) }
    val instructionBanner: Slot<InstructionParams> = { p, m -> DefaultInstructionBanner(p, m) }
    val hazardNotice: Slot<HazardNoticeParams> = { p, m -> DefaultHazardNotice(p, m) }
    val sectionCheck: Slot<SectionCheckParams> = { p, m -> DefaultSectionCheck(p, m) }
    val tripPanel: Slot<TripPanelParams> = { p, m -> DefaultTripPanel(p, m) }
    val mapControls: Slot<MapControlsParams> = { p, m -> DefaultMapControls(p, m) }
    val speedSign: Slot<SpeedSignParams> = { p, m -> DefaultSpeedSign(p, m) }
    val currentSpeed: Slot<CurrentSpeedParams> = { p, m -> DefaultCurrentSpeed(p, m) }
    val laneGuidance: Slot<LaneGuidanceParams> = { p, m -> DefaultLaneGuidance(p, m) }
    val matrixBoard: Slot<MatrixBoardParams> = { p, m -> DefaultMatrixBoard(p, m) }
    val rerouteAdvice: Slot<RerouteAdviceParams> = { p, m -> DefaultRerouteAdvice(p, m) }
    val toast: Slot<ToastParams> = { p, m -> DefaultToast(p, m) }
    val actionButton: Slot<ActionButtonParams> = { p, m -> DefaultActionButton(p, m) }
    val reportTile: Slot<ReportTileParams> = { p, m -> DefaultReportTile(p, m) }
    val vehicle: Slot<VehicleParams> = { p, m -> DefaultVehicle(p, m) }
    val mapMarker: Slot<MapMarkerParams> = { p, m -> DefaultMapMarker(p, m) }
    val reportTooltip: Slot<ReportTooltipParams> = { p, m -> DefaultReportTooltip(p, m) }
    val compactInstruction: Slot<CompactInstructionParams> = { p, m -> DefaultCompactInstruction(p, m) }
    val mapCallout: Slot<MapCalloutParams> = { p, m -> DefaultMapCallout(p, m) }
    val mapPlace: Slot<MapPlaceParams> = { p, m -> DefaultMapPlace(p, m) }
    val mapPin: Slot<MapPinParams> = { p, m -> DefaultMapPin(p, m) }
    val roadName: Slot<RoadNameParams> = { p, m -> DefaultRoadName(p, m) }
}

/** A small panel pill with the road you are on. */
@Composable
private fun DefaultRoadName(p: RoadNameParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Text(
        t.typography.transform(p.road),
        style = t.typography.label.copy(fontSize = 15.sp),
        color = t.colors.onPanel,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            modifier
                .widthIn(max = 360.dp)
                .themedSurface(shape = t.shapes.chipShape, withEffect = false)
                .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

/**
 * The theme's pin with its tip on the place: green with a dot for the start, the accent colour with its number
 * for a stop, red with a flag for the destination. A pin in the panel colour behind it keeps it apart from the map.
 */
@Composable
private fun DefaultMapPin(p: MapPinParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val color =
        when (p.kind) {
            PinKind.START -> t.colors.positive
            PinKind.STOP -> t.colors.accent
            PinKind.DESTINATION -> t.colors.danger
        }
    val description =
        when (p.kind) {
            PinKind.START -> "Vertrek"
            PinKind.STOP -> "Stop ${p.number ?: ""}: ${p.name}"
            PinKind.DESTINATION -> "Bestemming: ${p.name}"
        }
    // The pin glyph (24 units) has its tip at 22 units: the pin reports only the height down to the tip, so the
    // tip is on the place. The head is a circle of radius 7 around (12, 10); the coloured pin sits in the middle of
    // the larger one behind it, which gives an even edge.
    val back = 44.dp
    val front = 40.dp
    val unit = front / 24
    Box(
        modifier
            .semantics { contentDescription = description }
            .layout { m, c ->
                val pl = m.measure(c)
                layout(pl.width, (back * 22 / 24).roundToPx()) { pl.place(0, 0) }
            },
    ) {
        ThemedIcon("pin", t.colors.panel, size = back)
        Box(Modifier.align(Alignment.TopCenter).offset(y = (back - front) * 10 / 24)) {
            ThemedIcon("pin", color, size = front)
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = unit * 4.5f)
                    .size(unit * 11)
                    .background(t.colors.panel, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                when (p.kind) {
                    PinKind.START -> Box(Modifier.size(unit * 5).background(color, CircleShape))
                    PinKind.STOP ->
                        Text(
                            "${p.number ?: ""}",
                            style = t.typography.label.copy(fontSize = 12.sp, lineHeight = 12.sp),
                            color = color,
                            maxLines = 1,
                        )
                    PinKind.DESTINATION -> ThemedIcon("flag", color, size = unit * 8)
                }
            }
        }
    }
}

/** Small panel: manoeuvre icon, "Afrit 16 · Houten", "over 2,4 km". */
@Composable
private fun DefaultCompactInstruction(p: CompactInstructionParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val i = p.instruction
    Row(
        modifier
            .widthIn(max = 300.dp)
            .heightIn(min = 50.dp)
            .themedSurface(withEffect = false)
            .clickable(role = Role.Button, onClickLabel = "Instructie vergroten", onClick = p.onExpand)
            .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ThemedIcon(i.maneuver.iconKey, t.colors.onPanel, size = 24.dp)
        Column {
            Text(
                t.typography.transform(Format.roadLine(i)),
                style = t.typography.title.copy(fontSize = 14.sp),
                color = t.colors.onPanel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "over ${Format.distance(i.distanceMeters)}",
                style = t.typography.caption,
                color = t.colors.onPanelMuted,
            )
        }
    }
}

/** Makes a component clickable only when an action is given. */
fun Modifier.clickableIf(onClick: (() -> Unit)?): Modifier =
    if (onClick != null) clickable(role = Role.Button, onClick = onClick) else this

// ---------------------------------------------------------------------------------------------------------
// Navigation HUD
// ---------------------------------------------------------------------------------------------------------

/**
 * Standard arrangement: instruction and warning at the top, map buttons on the right, speed at the bottom
 * left and the trip panel docked to the bottom edge. In landscape everything except the map buttons and
 * the speed moves into a card on the left (ontwerpen/LiggendKlassiek).
 */
@Composable
private fun DefaultNavigationHud(p: NavigationHudParams, modifier: Modifier) {
    if (p.landscape) LandscapeHud(p, modifier) else PortraitHud(p, modifier)
}

@Composable
private fun PortraitHud(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Box(modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SlideIn(!p.instructionCollapsed, Edge.TOP) {
                ChangeFromTop(p.instruction, { it.maneuverKey }) { instruction ->
                    t.slots.instructionBanner(
                        InstructionParams(instruction, onClick = p.actions.onToggleInstruction),
                        Modifier.fillMaxWidth(),
                    )
                }
            }
            HudWarnings(p)
        }
        t.slots.mapControls(p.controlsParams(), Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
            HudBottomItems(
                p,
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                compact = p.instructionCollapsed,
                reroute = false,
            )
            p.currentRoad?.let { road ->
                Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp), Alignment.Center) {
                    t.slots.roadName(RoadNameParams(road), Modifier)
                }
            }
            // A faster route offered takes the place of the arrival card: speed and road stay where they are.
            val offer = p.reroute
            if (offer != null) {
                t.slots.rerouteAdvice(
                    RerouteAdviceParams(offer, p.actions.onAcceptReroute, p.actions.onDismissReroute),
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp).navigationBarsPadding(),
                )
            } else {
                t.slots.tripPanel(p.tripParams(docked = true), Modifier.fillMaxWidth())
            }
        }
    }
}

/**
 * Landscape (and Android Auto): no side panel. Top left the instruction (when unfolded) with the next step and
 * warnings, bottom left the speed and the folded instruction right above a small card with the arrival time, the
 * lanes and messages beside it, the matrix board centred above the road and the map buttons right. Nothing moves
 * when a warning leaves too little room: first the next step goes, then the arrival time.
 */
@Composable
private fun LandscapeHud(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Box(modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
        // The board hangs above the road: centred over the map area between the left column and the buttons.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = LANDSCAPE_SIDE + 12.dp, end = 76.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            SlideIn(p.matrixBoard, Edge.TOP) { t.slots.matrixBoard(MatrixBoardParams(it), Modifier) }
        }
        t.slots.mapControls(p.controlsParams(), Modifier.align(Alignment.TopEnd))
        // The instruction with its next step, and the same without it, for when a warning leaves no room.
        val top: @Composable (Boolean) -> Unit = { withThen ->
            Column(Modifier.width(LANDSCAPE_SIDE), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // As in portrait: far from the next turn the instruction folds into the speed row; a tap unfolds it.
                SlideIn(!p.instructionCollapsed, Edge.TOP) {
                    ChangeFromTop(p.instruction, { it.maneuverKey }) { instruction ->
                        t.slots.instructionBanner(
                            InstructionParams(
                                instruction,
                                onClick = p.actions.onToggleInstruction,
                                prominentThen = true,
                                showNext = withThen,
                            ),
                            Modifier.fillMaxWidth(),
                        )
                    }
                }
                HudWarnings(p, matrix = false)
            }
        }
        Layout(
            contents =
                listOf(
                    { top(true) },
                    { top(false) },
                    { Box { SpeedRow(p, compact = p.instructionCollapsed && p.lanes.isEmpty(), lanes = false) } },
                    { t.slots.tripPanel(p.tripParams(docked = false), Modifier.width(LANDSCAPE_SIDE).themedSurface()) },
                    { Box { HudBottomItems(p, Modifier, speed = false, reroute = false) } },
                    {
                        p.reroute?.let {
                            t.slots.rerouteAdvice(
                                RerouteAdviceParams(it, p.actions.onAcceptReroute, p.actions.onDismissReroute),
                                Modifier.width(LANDSCAPE_SIDE),
                            )
                        }
                    },
                ),
            modifier = Modifier.fillMaxSize(),
        ) { parts, c ->
            val (full, short, speed, tripCard, rest) = parts
            val offer = parts[5]
            val loose = c.copy(minWidth = 0, minHeight = 0)
            val gap = 12.dp.roundToPx()
            val side = LANDSCAPE_SIDE.roundToPx()
            val buttons = 76.dp.roundToPx()

            fun List<Measurable>.measured() = map { it.measure(loose) }

            fun List<Placeable>.height() = maxOfOrNull { it.height } ?: 0
            val fullP = full.measured()
            val shortP = short.measured()
            val speedP = speed.measured()
            // A faster route offered takes the place of the arrival card: the speed above it stays put.
            val tripP = offer.measured().ifEmpty { tripCard.measured() }
            val h = c.maxHeight
            val bottom = speedP.height() + gap + tripP.height()
            // Everything keeps its place. Without room for all of it, first the next step goes from the
            // instruction, then the arrival time.
            val (topP, showTrip) =
                when {
                    fullP.height() + gap + bottom <= h -> fullP to true
                    shortP.height() + gap + bottom <= h -> shortP to true
                    else -> shortP to false
                }
            val restX = side + gap
            val restP = rest.map { it.measure(loose.copy(maxWidth = (c.maxWidth - restX - buttons).coerceAtLeast(0))) }
            layout(c.maxWidth, h) {
                topP.forEach { it.place(0, 0) }
                if (showTrip) tripP.forEach { it.place(0, h - it.height) }
                val speedBottom = if (showTrip) h - tripP.height() - gap else h
                speedP.forEach { it.place(0, speedBottom - it.height) }
                restP.forEach { it.place(restX, h - it.height) }
            }
        }
    }
}

private val LANDSCAPE_SIDE = 320.dp

/** Hazard warning, matrix board and debug content, in this order. */
@Composable
internal fun ColumnScope.HudWarnings(
    p: NavigationHudParams,
    /** False where the layout shows the matrix board on its own (landscape, above the road). */
    matrix: Boolean = true,
) {
    val t = BrumiTheme.current
    SlideIn(p.sectionCheck, Edge.NONE) { t.slots.sectionCheck(SectionCheckParams(it), Modifier.fillMaxWidth()) }
    SlideIn(p.hazard, Edge.NONE) { t.slots.hazardNotice(HazardNoticeParams(it, p.speed), Modifier) }
    SlideIn(p.matrixBoard?.takeIf { matrix }, Edge.NONE, Modifier.align(Alignment.CenterHorizontally)) {
        t.slots.matrixBoard(MatrixBoardParams(it), Modifier)
    }
    p.debugContent?.invoke()
}

/** Toast, reroute advice, then the row with speed sign, current speed and lanes. */
@Composable
internal fun HudBottomItems(
    p: NavigationHudParams,
    modifier: Modifier,
    /** Show the folded instruction in the speed row (when there are no lanes to show). */
    compact: Boolean = false,
    /** False where the layout shows speed on its own (landscape): then only messages and lanes. */
    speed: Boolean = true,
    /** False where the layout shows the reroute advice in place of the arrival card. */
    reroute: Boolean = true,
) {
    val t = BrumiTheme.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SlideIn(p.toast, Edge.BOTTOM) {
            t.slots.toast(
                ToastParams(it, onUndo = p.actions.onUndoToast, onSecondary = p.actions.onToastSecondary),
                Modifier.widthIn(max = 420.dp),
            )
        }
        SlideIn(p.reroute?.takeIf { reroute }, Edge.BOTTOM) {
            t.slots.rerouteAdvice(
                RerouteAdviceParams(it, p.actions.onAcceptReroute, p.actions.onDismissReroute),
                Modifier.widthIn(max = 420.dp),
            )
        }
        if (speed) {
            SpeedRow(p, compact, lanes = true)
        } else {
            // Landscape: the lanes, and under them the road you are on, level with the arrival card.
            if (p.lanes.isNotEmpty()) t.slots.laneGuidance(LaneGuidanceParams(p.lanes), Modifier)
            p.currentRoad?.let { t.slots.roadName(RoadNameParams(it), Modifier) }
        }
    }
}

/** Speed sign, current speed, and the lanes ([lanes]) or else the folded instruction ([compact]). */
@Composable
internal fun SpeedRow(
    p: NavigationHudParams,
    compact: Boolean,
    lanes: Boolean,
) {
    val t = BrumiTheme.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        p.speed.limitKmh?.let { t.slots.speedSign(SpeedSignParams(it), Modifier) }
        t.slots.currentSpeed(CurrentSpeedParams(p.speed), Modifier)
        if (lanes && p.lanes.isNotEmpty()) {
            t.slots.laneGuidance(LaneGuidanceParams(p.lanes), Modifier)
        } else if (compact) {
            t.slots.compactInstruction(
                CompactInstructionParams(p.instruction, p.actions.onToggleInstruction),
                Modifier.weight(1f, fill = false),
            )
        }
    }
}

internal fun NavigationHudParams.controlsParams() =
    MapControlsParams(
        sound = sound,
        onReport = actions.onReport,
        onToggleSound = actions.onToggleSound,
        onLocate = actions.onLocate,
        onMenu = actions.onMenu,
        onAddStop = actions.onAddStop,
        onFindParking = actions.onFindParking,
        onFindCharging = actions.onFindCharging,
        soundHint = soundHint,
    )

internal fun NavigationHudParams.tripParams(docked: Boolean) =
    TripPanelParams(
        eta = eta,
        progress = progress,
        docked = docked,
        onStop = actions.onStop,
        onReport = actions.onReport,
        onMenu = actions.onMenu,
        onEta = actions.onEta,
    )

// ---------------------------------------------------------------------------------------------------------
// Instruction, warning, trip panel, map controls
// ---------------------------------------------------------------------------------------------------------

/** Accent banner with the manoeuvre, distance and road, and a darker band with what comes next. */
@Composable
private fun DefaultInstructionBanner(p: InstructionParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val i = p.instruction
    Column(modifier.themedSurface(SurfaceRole.Accent, border = false).clickableIf(p.onClick)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ThemedIcon(i.maneuver.iconKey, t.colors.onAccent, size = 44.dp)
            Column(Modifier.weight(1f)) {
                // A number read at a glance: in the theme's number font, at the size of the title.
                Text(
                    Format.distance(i.distanceMeters),
                    style =
                        t.typography.number.copy(
                            fontSize = t.typography.display.fontSize,
                            lineHeight = t.typography.display.lineHeight,
                        ),
                    color = t.colors.onAccent,
                )
                Text(
                    t.typography.transform(Format.roadLine(i)),
                    style = t.typography.title.copy(fontSize = 18.sp),
                    color = t.colors.onAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val then = i.thenManeuver
        if (!p.showNext) {
            // No room: only the instruction itself.
        } else if (p.prominentThen && then != null) {
            // The next step with its own arrow: "Daarna links", "na 200 m · N410".
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(t.colors.accentDeep)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ThemedIcon(then.iconKey, t.colors.onAccent, size = 32.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        t.typography.transform("Daarna ${SlotText.maneuverWord(t, then)}"),
                        style = t.typography.title.copy(fontSize = 18.sp),
                        color = t.colors.onAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val detail =
                        listOfNotNull(i.thenDistanceMeters?.let { "na ${Format.distance(it)}" }, i.thenRoad)
                            .joinToString(" · ")
                    if (detail.isNotEmpty()) {
                        Text(
                            t.typography.transform(detail),
                            style = t.typography.caption.copy(fontSize = 14.sp),
                            color = t.colors.onAccentMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            SlotText.thenLine(t, i)?.let {
                Text(
                    t.typography.transform(it),
                    style = t.typography.caption.copy(fontSize = 14.sp),
                    color = t.colors.onAccentMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(
                                t.colors.accentDeep,
                            ).padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** Pill under the banner: report icon and "Flitser over 400 m". */
@Composable
private fun DefaultHazardNotice(p: HazardNoticeParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Row(
        modifier
            .themedSurface(SurfaceRole.Warning, shape = t.shapes.chipShape, withEffect = false)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ThemedIcon(p.hazard.type.key, t.colors.onWarning, size = 18.dp)
        Text(
            t.typography.transform(SlotText.hazard(t, p.hazard, p.speed.limitKmh, p.speed.currentKmh)),
            style = t.typography.label.copy(fontSize = 14.sp),
            color = t.colors.onWarning,
        )
    }
}

/** A chip with icon, label and distance, and a line down to the point on the road. */
@Composable
private fun DefaultReportTooltip(p: ReportTooltipParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier
                .themedSurface(SurfaceRole.Warning, shape = t.shapes.chipShape, withEffect = false)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ThemedIcon(p.hazard.type.key, t.colors.onWarning, size = 16.dp)
            Text(
                t.typography.transform("${p.hazard.label} · ${Format.distance(p.hazard.distanceMeters)}"),
                style = t.typography.label.copy(fontSize = 13.sp),
                color = t.colors.onWarning,
                maxLines = 1,
            )
        }
        Box(Modifier.width(2.dp).height(TOOLTIP_STEM).background(t.map.hazard))
    }
}

private val TOOLTIP_STEM = 34.dp

/**
 * The designs' map tip: dot on the road, a line to the side and a card with the theme's own marker (or speed
 * sign) and the label. Marker, sign and card come from the theme, so every theme draws it in its own style.
 */
@Composable
private fun DefaultMapCallout(p: MapCalloutParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val label = p.hazard?.label
    val dot: @Composable () -> Unit = {
        Canvas(Modifier.size(CALLOUT_DOT)) {
            val r = size.minDimension / 2
            drawCircle(t.colors.panel, r)
            drawCircle(t.map.hazard, r - 2.dp.toPx())
        }
    }
    val line: @Composable () -> Unit = {
        Box(Modifier.width(CALLOUT_LINE).height(2.5.dp).background(t.map.hazard))
    }
    val card: @Composable () -> Unit = {
        Row(
            Modifier
                .themedSurface(shape = t.shapes.controlShape, withEffect = false)
                .padding(start = 6.dp, end = if (label != null) 12.dp else 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val hazard = p.hazard
            when {
                hazard != null -> t.slots.mapMarker(MapMarkerParams(hazard), Modifier)
                p.limitKmh != null -> t.slots.speedSign(SpeedSignParams(p.limitKmh, size = 30.dp), Modifier)
            }
            if (label != null) {
                Column {
                    Text(
                        t.typography.transform(label),
                        style = t.typography.label.copy(fontSize = 13.sp),
                        color = t.colors.onPanel,
                        maxLines = 1,
                    )
                    p.hazard?.until?.let {
                        Text(
                            it,
                            style = t.typography.label.copy(fontSize = 11.sp),
                            color = t.colors.onPanelMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
    Row(
        modifier.semantics { contentDescription = label ?: "Maximum ${p.limitKmh}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (p.side == CalloutSide.RIGHT) {
            dot()
            line()
            card()
        } else {
            card()
            line()
            dot()
        }
    }
}

private val CALLOUT_LINE = 18.dp

/**
 * Charging location or fuel station: a disc with the icon (fast chargers in the accent colour, full ones muted);
 * zoomed in, a card with the operator or brand and free points, power and price.
 */
@Composable
private fun DefaultMapPlace(p: MapPlaceParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val place = p.place
    val fill =
        when {
            place.full -> t.colors.onPanelMuted
            place.kind == PlaceKind.CHARGING && !place.fast -> t.colors.positive
            else -> t.colors.accent
        }
    val name = place.name ?: if (place.kind == PlaceKind.CHARGING) "Laadpunt" else "Tankstation"
    val disc: @Composable () -> Unit = {
        Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(26.dp)) {
                val r = size.minDimension / 2
                drawCircle(t.colors.panel, r)
                drawCircle(fill, r - 2.dp.toPx())
            }
            ThemedIcon(place.kind.icon, t.colors.panel, size = 14.dp)
        }
    }
    val description = listOfNotNull(name, place.summary).joinToString(", ")
    // Zoomed out only the disc, so a busy area stays readable; zoomed in the card with name and, for chargers,
    // free points, power and price.
    val line = place.shortSummary
    val free = place.available?.let { a -> place.total?.let { "$a/$it" } ?: "$a" }
    if (!p.expanded && p.count && place.kind == PlaceKind.CHARGING && free != null) {
        Row(
            modifier
                .semantics { contentDescription = description }
                .themedSurface(shape = t.shapes.controlShape, withEffect = false)
                .padding(start = 2.dp, end = 7.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            disc()
            Text(
                free,
                style = t.typography.label.copy(fontSize = 12.sp),
                color = if (place.full) t.colors.onPanelMuted else t.colors.onPanel,
                maxLines = 1,
            )
        }
        return
    }
    if (!p.expanded) {
        Box(modifier.semantics { contentDescription = description }) { disc() }
        return
    }
    Row(
        modifier
            .semantics { contentDescription = description }
            .themedSurface(shape = t.shapes.controlShape, withEffect = false)
            .padding(start = 3.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        disc()
        Column {
            if (p.expanded || line == null) {
                Text(
                    t.typography.transform(name),
                    style = t.typography.label.copy(fontSize = 12.sp),
                    color = t.colors.onPanel,
                    maxLines = 1,
                )
            }
            line?.let {
                Text(
                    it,
                    style = t.typography.label.copy(fontSize = 11.sp),
                    color = if (p.expanded) t.colors.onPanelMuted else t.colors.onPanel,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Average speed check, as in the prototype: icon, "Trajectcontrole · 4,2 km", the running average against the
 * maximum and the distance left, with a progress bar. Over the limit the average turns to the danger colour.
 */
@Composable
private fun DefaultSectionCheck(p: SectionCheckParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val c = p.check
    Column(
        modifier.themedSurface().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemedIcon("traject", t.colors.onPanel, size = 24.dp)
            Column {
                Text(
                    t.typography.transform(SlotText.sectionTitle(c)),
                    style = t.typography.label,
                    color = t.colors.onPanel,
                )
                // One text with coloured parts, so wide theme fonts simply wrap.
                Text(
                    buildAnnotatedString {
                        c.averageKmh?.let {
                            withStyle(
                                SpanStyle(
                                    color = if (c.tooFast) t.colors.danger else t.colors.onPanel,
                                    fontWeight = t.typography.label.fontWeight,
                                ),
                            ) { append(t.typography.transform("Gemiddeld $it km/u")) }
                        }
                        append(t.typography.transform(SlotText.sectionRest(c)))
                    },
                    style = t.typography.caption,
                    color = t.colors.onPanelMuted,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(6.dp).background(t.colors.border, t.shapes.chipShape)) {
            Box(
                Modifier
                    .fillMaxWidth(c.progress)
                    .height(6.dp)
                    .background(if (c.tooFast) t.colors.danger else t.colors.accent, t.shapes.chipShape),
            )
        }
    }
}

/** Bottom sheet with remaining time, distance and arrival, and the Stop button. */
@Composable
private fun DefaultTripPanel(p: TripPanelParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val surface =
        if (p.docked) {
            modifier.themedSurface(shape = t.shapes.sheetShape, border = false).navigationBarsPadding()
        } else {
            modifier
        }
    Column(
        surface.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = if (p.docked) 20.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (p.docked) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 40.dp, height = 5.dp)
                    .clip(t.shapes.chipShape)
                    .background(t.colors.controlBorder),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            EtaTexts(p, Modifier.weight(1f))
            t.slots.actionButton(
                ActionButtonParams(
                    t.spec.word("stop", "Stop"),
                    null,
                    p.onStop,
                    ButtonEmphasis.Danger,
                    prominent = true,
                ),
                Modifier,
            )
        }
    }
}

/** "12 min" in the positive colour with distance and arrival below; tapping opens the route overview. */
@Composable
internal fun EtaTexts(p: TripPanelParams, modifier: Modifier, uppercase: Boolean = false) {
    val t = BrumiTheme.current
    val minutes = SlotText.minutes(t, p.eta.remainingMinutes)
    val detail = "${Format.distance(p.eta.remainingMeters)} · aankomst ${p.eta.arrivalTime}"
    Column(modifier.clickableIf(p.onEta), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                t.typography.transform(if (uppercase) minutes.uppercase() else minutes),
                style = t.typography.number.copy(fontSize = 26.sp, lineHeight = 30.sp),
                color = t.colors.positiveText,
            )
            if (p.eta.delayMinutes > 0) {
                Text("+${p.eta.delayMinutes} min", style = t.typography.label, color = t.colors.danger)
            }
        }
        Text(
            t.typography.transform(if (uppercase) detail.uppercase() else detail),
            style = t.typography.caption.copy(fontSize = 14.sp),
            color = t.colors.onPanelMuted,
        )
    }
}

/** Column of square map buttons: report, stop on the way, parking and charging near the end, sound, re-centre, menu. */
@Composable
private fun DefaultMapControls(
    p: MapControlsParams,
    modifier: Modifier,
) = MapButtons(p, modifier, withPanelActions = true)

/**
 * The map buttons. Without [withPanelActions] only those the trip panel does not have: themes whose trip panel
 * carries report and menu (night, steampunk, neon) still get sound, re-centring and the stop, parking and
 * charging buttons.
 */
@Composable
internal fun MapButtons(p: MapControlsParams, modifier: Modifier, withPanelActions: Boolean) {
    val t = BrumiTheme.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (withPanelActions) {
            t.slots.actionButton(
                ActionButtonParams(
                    null,
                    "report",
                    p.onReport,
                    contentDescription = "Melding maken",
                    iconTint = t.colors.reportIcon,
                ),
                Modifier,
            )
        }
        p.onAddStop?.let {
            t.slots.actionButton(
                ActionButtonParams(null, "pin_add", it, contentDescription = "Tussenstop toevoegen"),
                Modifier,
            )
        }
        p.onFindParking?.let {
            t.slots.actionButton(
                ActionButtonParams(null, "parking", it, contentDescription = "Parkeren bij je bestemming"),
                Modifier,
            )
        }
        p.onFindCharging?.let {
            t.slots.actionButton(
                ActionButtonParams(null, "charge", it, contentDescription = "Laden bij je bestemming"),
                Modifier,
            )
        }
        Box {
            t.slots.actionButton(
                ActionButtonParams(
                    null,
                    p.sound.iconKey,
                    p.onToggleSound,
                    contentDescription = "${p.sound.label}. Tik voor ${p.sound.next().label.lowercase()}",
                ),
                Modifier,
            )
            p.soundHint?.let { SideHint(it, Modifier.align(Alignment.CenterStart)) }
        }
        t.slots.actionButton(
            ActionButtonParams(
                null,
                "locate",
                p.onLocate,
                contentDescription = "Kaart centreren",
                iconTint = t.colors.locateIcon,
            ),
            Modifier,
        )
        if (withPanelActions) {
            t.slots.actionButton(ActionButtonParams(null, "menu", p.onMenu, contentDescription = "Menu"), Modifier)
        }
    }
}

/**
 * A small label left of a map button. It takes no room in the column: the buttons stay where they are and the
 * label floats beside them.
 */
@Composable
private fun SideHint(text: String, modifier: Modifier) {
    val t = BrumiTheme.current
    val gap = with(LocalDensity.current) { 10.dp.roundToPx() }
    Text(
        t.typography.transform(text),
        style = t.typography.label,
        color = t.colors.onPanel,
        maxLines = 1,
        modifier =
            modifier
                .layout { measurable, _ ->
                    val label = measurable.measure(Constraints())
                    layout(0, 0) { label.place(-label.width - gap, -label.height / 2) }
                }.themedSurface(shape = t.shapes.chipShape, withEffect = false)
                .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

// ---------------------------------------------------------------------------------------------------------
// Speed, lanes, matrix board
// ---------------------------------------------------------------------------------------------------------

@Composable
private fun DefaultSpeedSign(p: SpeedSignParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val style = t.variant.speedSign
    val fontSize = with(LocalDensity.current) { (p.size * 0.36f).toSp() }
    Box(
        modifier.size(p.size).semantics { contentDescription = "Maximumsnelheid ${p.limitKmh}" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(p.size)) {
            val ring = size.minDimension * 0.1f
            val r = size.minDimension / 2
            style.glow?.let { glow ->
                drawCircle(glow.copy(alpha = 0.25f), r)
                drawCircle(glow.copy(alpha = 0.35f), r * 0.94f)
            }
            drawCircle(style.fill, r - ring / 2)
            drawCircle(style.ring, radius = r - ring / 2, style = Stroke(ring))
            style.innerRing?.let { drawCircle(it, radius = r - ring * 1.4f, style = Stroke(ring * 0.5f)) }
        }
        Text(
            "${p.limitKmh}",
            style = t.typography.sign.copy(fontSize = fontSize, lineHeight = fontSize),
            color = style.text,
        )
    }
}

@Composable
private fun DefaultCurrentSpeed(p: CurrentSpeedParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val tint = speedTint(p.speed, t.colors.control, t.colors.controlBorder, t.colors.speedNumber, t.colors.onPanelMuted)
    Column(
        modifier
            .themedSurface(
                SurfaceRole.Control,
                shape = t.shapes.controlShape,
                color = tint.background,
                borderColorOverride = tint.border,
            ).padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { contentDescription = "Huidige snelheid ${p.speed.currentKmh} kilometer per uur" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "${p.speed.currentKmh}",
            style = t.typography.number.copy(fontSize = 22.sp, lineHeight = 24.sp),
            color = tint.ink,
        )
        Text(
            t.typography.transform("km/u"),
            style = t.typography.caption.copy(fontSize = 11.sp, lineHeight = 13.sp),
            color = tint.muted,
        )
    }
}

@Composable
private fun DefaultLaneGuidance(p: LaneGuidanceParams, modifier: Modifier) {
    val t = BrumiTheme.current
    // Lanes shrink to fit a narrow column (a HUD with the lanes beside the speed), never below a readable size.
    BoxWithConstraints(modifier) {
        val n = p.lanes.size.coerceAtLeast(1)
        val room = if (constraints.hasBoundedWidth) (maxWidth - 16.dp - 4.dp * (n - 1)) / n else LANE_WIDTH
        val cell = room.coerceIn(LANE_MIN_WIDTH, LANE_WIDTH)
        Row(
            Modifier
                .themedSurface(SurfaceRole.Control, shape = t.shapes.controlShape)
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .semantics { contentDescription = "Rijstroken" },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            p.lanes.forEach { lane ->
                val boxModifier =
                    if (lane.recommended) {
                        Modifier.themedSurface(
                            SurfaceRole.Accent,
                            shape = t.shapes.badgeShape,
                            border = false,
                            withEffect = false,
                        )
                    } else {
                        Modifier.alpha(0.4f)
                    }
                Box(
                    Modifier.size(width = cell, height = 38.dp).then(boxModifier),
                    contentAlignment = Alignment.Center,
                ) {
                    val tint = if (lane.recommended) t.colors.onAccent else t.colors.onPanel
                    val icon = minOf(28.dp, cell - 4.dp)
                    lane.iconKeys { t.icons[it] != null }.forEach { key -> ThemedIcon(key, tint, size = icon) }
                }
            }
        }
    }
}

private val LANE_WIDTH = 34.dp
private val LANE_MIN_WIDTH = 22.dp

@Composable
private fun DefaultMatrixBoard(p: MatrixBoardParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val style = t.variant.matrix
    Column(
        modifier.themedSurface().padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier
                .themedSurface(shape = t.shapes.badgeShape, border = false, withEffect = false, color = style.frame)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            p.board.aspects.forEach { aspect ->
                MatrixCell(aspect, style.cell, style.red, style.white, t.typography.sign)
            }
        }
        p.board.advice?.let { Text(t.typography.transform(it), style = t.typography.label, color = t.colors.onPanel) }
    }
}

@Composable
private fun MatrixCell(aspect: MatrixAspect, cell: Color, red: Color, white: Color, numberStyle: TextStyle) {
    val fontSize = with(LocalDensity.current) { 17.dp.toSp() }
    Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(46.dp)) {
            drawRect(cell)
            val s = size.minDimension
            val w = s * 0.09f
            val c = center
            val k = s * 0.28f
            when (aspect) {
                MatrixAspect.LaneClosed -> {
                    drawLine(red, Offset(c.x - k, c.y - k), Offset(c.x + k, c.y + k), w, StrokeCap.Round)
                    drawLine(red, Offset(c.x + k, c.y - k), Offset(c.x - k, c.y + k), w, StrokeCap.Round)
                }
                MatrixAspect.MoveLeft, MatrixAspect.MoveRight -> {
                    val dir = if (aspect == MatrixAspect.MoveLeft) -1f else 1f
                    val tip = Offset(c.x + dir * k, c.y + k)
                    drawLine(white, Offset(c.x - dir * k, c.y - k), tip, w, StrokeCap.Round)
                    drawLine(white, tip, Offset(tip.x - dir * k * 0.9f, tip.y), w, StrokeCap.Round)
                    drawLine(white, tip, Offset(tip.x, tip.y - k * 0.9f), w, StrokeCap.Round)
                }
                MatrixAspect.EndOfRestrictions ->
                    drawLine(white, Offset(c.x - k, c.y + k), Offset(c.x + k, c.y - k), w, StrokeCap.Round)
                is MatrixAspect.SpeedLimit -> drawCircle(red, radius = s * 0.4f, style = Stroke(w * 0.8f))
                MatrixAspect.Blank -> Unit
            }
        }
        if (aspect is MatrixAspect.SpeedLimit) {
            Text("${aspect.kmh}", style = numberStyle.copy(fontSize = fontSize, lineHeight = fontSize), color = white)
        }
    }
}

// ---------------------------------------------------------------------------------------------------------
// Reroute, toast, buttons, report tiles
// ---------------------------------------------------------------------------------------------------------

@Composable
private fun DefaultRerouteAdvice(p: RerouteAdviceParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Column(modifier.themedSurface().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            t.typography.transform("${p.offer.savedMinutes} min sneller via ${p.offer.viaRoad}"),
            style = t.typography.title,
            color = t.colors.onPanel,
        )
        Text(t.typography.transform(p.offer.reason), style = t.typography.caption, color = t.colors.onPanelMuted)
        // Side by side when both fit; in a narrow card (wide pixel fonts, large system text) one above the other,
        // so "Blijven" never breaks into "Blijve / n".
        BoxWithConstraints {
            if (maxWidth >= REROUTE_SIDE_BY_SIDE * LocalDensity.current.fontScale) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    t.slots.actionButton(ActionButtonParams("Blijven", null, p.onDismiss), Modifier.weight(1f))
                    t.slots.actionButton(
                        ActionButtonParams("Kies route", null, p.onAccept, ButtonEmphasis.Primary),
                        Modifier.weight(1f),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    t.slots.actionButton(
                        ActionButtonParams("Kies route", null, p.onAccept, ButtonEmphasis.Primary),
                        Modifier.fillMaxWidth(),
                    )
                    t.slots.actionButton(ActionButtonParams("Blijven", null, p.onDismiss), Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun DefaultToast(p: ToastParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Row(
        modifier.themedSurface().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            t.typography.transform(p.message.text),
            style = t.typography.label,
            color = t.colors.onPanel,
            modifier = Modifier.weight(1f, fill = false),
        )
        val secondary = p.message.secondaryLabel
        if (secondary != null && p.onSecondary != null) {
            Text(
                t.typography.transform(secondary),
                style = t.typography.label.copy(textDecoration = TextDecoration.Underline),
                color = t.colors.onPanel,
                modifier =
                    Modifier
                        .clickable(
                            role = Role.Button,
                            onClick = p.onSecondary,
                        ).padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
            )
        }
        val undo = p.message.undoLabel
        if (undo != null && p.onUndo != null) {
            Text(
                t.typography.transform(undo),
                style = t.typography.label.copy(textDecoration = TextDecoration.Underline),
                color = t.colors.onPanel,
                modifier =
                    Modifier
                        .clickable(
                            role = Role.Button,
                            onClick = p.onUndo,
                        ).padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun DefaultActionButton(p: ActionButtonParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val role =
        when {
            p.selected -> SurfaceRole.Accent
            p.emphasis == ButtonEmphasis.Primary -> SurfaceRole.Highlight
            p.emphasis == ButtonEmphasis.Danger -> SurfaceRole.Danger
            else -> SurfaceRole.Control
        }
    val ink =
        when (role) {
            SurfaceRole.Accent -> t.colors.onAccent
            SurfaceRole.Highlight -> t.colors.onHighlight
            SurfaceRole.Danger -> t.colors.onDanger
            else -> t.colors.onPanel
        }
    val a11y = Modifier.semantics { p.contentDescription?.let { contentDescription = it } }
    if (p.label == null) {
        Box(
            modifier
                .size(52.dp)
                .themedSurface(role, shape = t.shapes.controlShape)
                .clickable(role = Role.Button, onClick = p.onClick)
                .then(a11y),
            contentAlignment = Alignment.Center,
        ) {
            p.iconKey?.let { ThemedIcon(it, p.iconTint ?: ink, size = 24.dp) }
        }
    } else if (p.stacked) {
        Column(
            modifier
                .heightIn(min = 88.dp)
                .themedSurface(role, shape = t.shapes.controlShape, withEffect = false)
                .clickable(role = Role.Button, onClick = p.onClick)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            p.iconKey?.let { ThemedIcon(it, p.iconTint ?: ink, size = 32.dp) }
            Text(
                t.typography.transform(p.label),
                style = t.typography.label.copy(fontSize = 15.sp),
                color = ink,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    } else {
        Row(
            modifier
                .heightIn(min = 48.dp)
                .themedSurface(
                    role,
                    shape = if (p.prominent) t.shapes.chipShape else t.shapes.controlShape,
                    withEffect = false,
                ).clickable(role = Role.Button, onClick = p.onClick)
                .padding(horizontal = 22.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            p.iconKey?.let { ThemedIcon(it, p.iconTint ?: ink, size = 22.dp) }
            Text(
                t.typography.transform(p.label),
                style = t.typography.label.copy(fontSize = 16.sp),
                color = ink,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DefaultReportTile(p: ReportTileParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val variant = t.variant
    val style: ReportTileStyle = variant.reportTile
    val reportColor = variant.reportColor(p.type)
    val bg = style.background.resolve(reportColor, variant.colors)
    val ink = style.content.resolve(reportColor, variant.colors)
    val borderColor = style.border.resolve(reportColor, variant.colors)
    Row(
        modifier
            .heightIn(min = 84.dp)
            .themedSurface(shape = t.shapes.controlShape, border = false, withEffect = false, color = bg)
            .border(t.spec.borderWidth.coerceAtLeast(2.dp), borderColor, t.shapes.controlShape)
            .clickable(role = Role.Button, onClick = p.onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ReportBadge(p.type, size = 46.dp)
        Text(
            t.typography.transform(p.type.label),
            style = t.typography.title.copy(fontFamily = t.typography.display.fontFamily),
            color = ink,
        )
    }
}

// ---------------------------------------------------------------------------------------------------------
// Map: vehicle and hazard marker
// ---------------------------------------------------------------------------------------------------------

/** White disc with an arrow in the route colour and a soft halo. */
@Composable
private fun DefaultVehicle(p: VehicleParams, modifier: Modifier) {
    val map = BrumiTheme.map
    Canvas(modifier.size(p.size).rotate(p.bearing).semantics { contentDescription = "Jouw positie" }) {
        val r = size.minDimension / 2
        drawCircle(map.vehicle.copy(alpha = 0.18f), r)
        drawCircle(map.vehicleInner, r * 0.58f)
        drawArrow(map.vehicle, r * 0.4f)
    }
}

/** Arrow pointing up, centred, as in the designs (`M0 -10 L8 8 L0 4 L-8 8 Z`). */
internal fun DrawScope.drawArrow(color: Color, u: Float) {
    val c = center
    val arrow =
        Path().apply {
            moveTo(c.x, c.y - u)
            lineTo(c.x + u * 0.8f, c.y + u * 0.8f)
            lineTo(c.x, c.y + u * 0.4f)
            lineTo(c.x - u * 0.8f, c.y + u * 0.8f)
            close()
        }
    drawPath(arrow, color)
}

/**
 * Fill and ink of a map marker for [type]: a closure in the danger colour, roadworks orange (the colour of busy
 * traffic), a jam in the jam colour, everything else in the hazard colour. Every marker style uses these, so the
 * kind is clear at a glance in every theme.
 */
internal fun markerColors(t: ResolvedTheme, type: ReportType): Pair<Color, Color> =
    when (type) {
        ReportType.ROAD_CLOSED -> t.colors.danger to t.colors.onDanger
        ReportType.ROADWORK -> t.map.busy to t.map.land
        ReportType.TRAFFIC_JAM -> t.map.jam to t.map.land
        else -> t.map.hazard to t.map.land
    }

/** Disc in the hazard colour with the report icon, on the road. */
@Composable
private fun DefaultMapMarker(p: MapMarkerParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val map = t.map
    val (fill, ink) = markerColors(t, p.hazard.type)
    Box(modifier.size(30.dp).semantics { contentDescription = p.hazard.label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(30.dp)) {
            val r = size.minDimension / 2
            drawCircle(fill, r - 2.dp.toPx())
            drawCircle(map.land, r - 2.dp.toPx(), style = Stroke(3.dp.toPx()))
        }
        ThemedIcon(p.hazard.type.key, ink, size = 16.dp)
    }
}

/** The reroute card puts its two buttons side by side from this width (at normal text size). */
private val REROUTE_SIDE_BY_SIDE = 280.dp
