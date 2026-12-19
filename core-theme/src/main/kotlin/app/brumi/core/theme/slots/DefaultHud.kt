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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brumi.core.model.Format
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.ChangeFromTop
import app.brumi.core.theme.components.Edge
import app.brumi.core.theme.components.SlideIn
import app.brumi.core.theme.components.SurfaceRole
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.speedTint
import app.brumi.core.theme.components.themedSurface

/** A small panel pill with the road you are on. */
@Composable
internal fun DefaultRoadName(p: RoadNameParams, modifier: Modifier) {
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

/** Small panel: manoeuvre icon, "Afrit 16 · Houten", "over 2,4 km". */
@Composable
internal fun DefaultCompactInstruction(p: CompactInstructionParams, modifier: Modifier) {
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

/**
 * Standard arrangement: instruction and warning at the top, map buttons on the right, speed at the bottom
 * left and the trip panel docked to the bottom edge. In landscape everything except the map buttons and
 * the speed moves into a card on the left (ontwerpen/LiggendKlassiek).
 */
@Composable
internal fun DefaultNavigationHud(p: NavigationHudParams, modifier: Modifier) {
    if (p.landscape) LandscapeHud(p, modifier) else PortraitHud(p, modifier)
}

@Composable
internal fun PortraitHud(p: NavigationHudParams, modifier: Modifier) {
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
internal fun LandscapeHud(p: NavigationHudParams, modifier: Modifier) {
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

internal val LANDSCAPE_SIDE = 320.dp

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
internal fun DefaultInstructionBanner(p: InstructionParams, modifier: Modifier) {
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

/** Bottom sheet with remaining time, distance and arrival, and the Stop button. */
@Composable
internal fun DefaultTripPanel(p: TripPanelParams, modifier: Modifier) {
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
internal fun DefaultMapControls(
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
internal fun SideHint(text: String, modifier: Modifier) {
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
internal fun DefaultSpeedSign(p: SpeedSignParams, modifier: Modifier) {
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
internal fun DefaultCurrentSpeed(p: CurrentSpeedParams, modifier: Modifier) {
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
internal fun DefaultLaneGuidance(p: LaneGuidanceParams, modifier: Modifier) {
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

internal val LANE_WIDTH = 34.dp

internal val LANE_MIN_WIDTH = 22.dp
