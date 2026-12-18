package app.brumi.core.theme.slots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brumi.core.model.Format
import app.brumi.core.model.Maneuver
import app.brumi.core.model.ReportType
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.SurfaceRole
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface

/** Slot styles of the Retro Arcade theme (ontwerpen/RetroArcade, LiggendArcade). */
internal object ArcadeSlots {
    val hud: Slot<NavigationHudParams> = { p, m -> ArcadeHud(p, m) }
    val vehicle: Slot<VehicleParams> = { p, m -> ArcadeCar(p, m) }
    val marker: Slot<MapMarkerParams> = { p, m -> ArcadeCamera(p, m) }
}

/**
 * Arcade cabinet screen: a paper route note pinned at the top left, score-style arrival and minutes at the
 * top right, and a control deck at the bottom with a round minimap, the report button and a speedometer.
 */
@Composable
private fun ArcadeHud(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Box(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(12.dp),
    ) {
        Column(Modifier.align(Alignment.TopStart), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Far from the next turn the note folds into a small one; a tap on either switches.
            if (p.instructionCollapsed) {
                t.slots.compactInstruction(
                    CompactInstructionParams(p.instruction, p.actions.onToggleInstruction),
                    Modifier,
                )
            } else {
                PaperNote(p, Modifier.width(230.dp))
            }
            p.sectionCheck?.let { t.slots.sectionCheck(SectionCheckParams(it), Modifier.width(320.dp)) }
            p.matrixBoard?.let { t.slots.matrixBoard(MatrixBoardParams(it), Modifier) }
            p.debugContent?.invoke()
        }
        ScoreStack(p, Modifier.align(Alignment.TopEnd))
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            p.toast?.let {
                t.slots.toast(
                    ToastParams(it, onUndo = p.actions.onUndoToast, onSecondary = p.actions.onToastSecondary),
                    Modifier.widthIn(max = 360.dp),
                )
            }
            if (p.lanes.isNotEmpty()) t.slots.laneGuidance(LaneGuidanceParams(p.lanes), Modifier)
            p.currentRoad?.let { t.slots.roadName(RoadNameParams(it), Modifier) }
        }
        // A faster route on offer: in the middle of the screen, so road name and lanes keep their place.
        p.reroute?.let {
            t.slots.rerouteAdvice(
                RerouteAdviceParams(it, p.actions.onAcceptReroute, p.actions.onDismissReroute),
                Modifier.align(Alignment.Center).padding(horizontal = 16.dp).widthIn(max = 360.dp),
            )
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            MiniMap(Modifier.size(112.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) { ControlDeck(p) }
            Speedometer(p, Modifier.width(116.dp))
        }
    }
}

/** The tilted paper note with the route instruction, a hazard tag and the remaining distance. */
@Composable
private fun PaperNote(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val v = t.variant
    val paper = v.extra("paper", t.colors.panelAlt)
    val ink = v.extra("paperInk", t.colors.panel)
    val title = v.extra("paperTitle", t.colors.accent)
    val shadow = v.extra("paperShadow", t.colors.scrim)
    val i = p.instruction
    val word = SlotText.maneuverWord(t, i.maneuver)
    val line =
        when {
            i.exitNumber != null -> "→ neem afrit ${i.exitNumber}\n${i.road}"
            i.roundaboutExit != null -> "→ rotonde, ${i.roundaboutExit}e afslag\n${i.road}"
            i.maneuver == Maneuver.STRAIGHT -> "→ volg de ${i.road}" + (i.towards?.let { "\nrichting $it" } ?: "")
            else -> "→ $word de\n${i.road} op"
        }
    Column(
        modifier
            .rotate(-1.5f)
            .drawBehind { drawRect(shadow, Offset(4.dp.toPx(), 5.dp.toPx()), size) }
            .background(paper)
            .clickable(role = Role.Button, onClick = p.actions.onToggleInstruction)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "ROUTE · NAVIGATIE",
            style = t.typography.label.copy(fontSize = 12.sp, letterSpacing = 1.sp),
            color = title,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemedIcon(i.maneuver.iconKey, ink, size = 34.dp)
            Text(
                Format.distance(i.distanceMeters),
                style = t.typography.display.copy(fontSize = 26.sp, lineHeight = 28.sp),
                color = ink,
            )
        }
        Text(
            line,
            style = t.typography.display.copy(fontSize = 17.sp, lineHeight = 21.sp, fontWeight = null),
            color = ink,
        )
        i.thenManeuver?.let { then ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ThemedIcon(then.iconKey, title, size = 18.dp)
                Text(
                    listOfNotNull("daarna ${SlotText.maneuverWord(t, then)}", i.thenRoad).joinToString(" · "),
                    style = t.typography.label.copy(fontSize = 13.sp),
                    color = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        p.hazard?.let {
            Text(
                SlotText.hazard(t, it, p.speed.limitKmh, p.speed.currentKmh).uppercase(),
                style = t.typography.accent.copy(fontSize = 20.sp, lineHeight = 22.sp),
                color = v.extra("tagInk", t.colors.border),
                modifier =
                    Modifier
                        .background(
                            v.extra("tag", t.colors.panel),
                        ).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Text(
            "AFSTAND ${Format.distance(p.eta.remainingMeters).uppercase()}",
            style = t.typography.accent.copy(fontSize = 20.sp, lineHeight = 22.sp),
            color = title,
        )
    }
}

/** Arrival time, minutes left, and the pause (menu) and sound buttons. */
@Composable
private fun ScoreStack(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val c = t.colors
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier
                .themedSurface(
                    withEffect = false,
                ).clickableIf(p.actions.onEta)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                "AANKOMST",
                style = t.typography.label.copy(fontSize = 8.sp, lineHeight = 10.sp),
                color = c.onPanelMuted,
            )
            Text(
                p.eta.arrivalTime,
                style = t.typography.number.copy(fontSize = 34.sp, lineHeight = 34.sp),
                color = c.onPanel,
            )
        }
        Text(
            SlotText.minutes(t, p.eta.remainingMinutes).uppercase() +
                if (p.eta.delayMinutes > 0) " +${p.eta.delayMinutes}" else "",
            style = t.typography.number.copy(fontSize = 22.sp, lineHeight = 24.sp),
            color = c.positiveText,
            modifier =
                Modifier
                    .themedSurface(
                        SurfaceRole.Control,
                        withEffect = false,
                    ).padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeckButton(
                p.sound.iconKey,
                "${p.sound.label}. Tik voor ${p.sound.next().label.lowercase()}",
                p.actions.onToggleSound,
            )
            DeckButton(null, "Menu", p.actions.onMenu, label = "II")
        }
        p.soundHint?.let {
            Text(
                it.uppercase(),
                style = t.typography.label.copy(fontSize = 10.sp),
                color = c.onPanel,
                modifier = Modifier.themedSurface(withEffect = false).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeckButton("locate", "Kaart centreren", p.actions.onLocate)
            p.actions.onAddStop?.let { DeckButton("pin_add", "Tussenstop toevoegen", it) }
        }
        val near =
            listOfNotNull(
                p.actions.onFindParking?.let { Triple("parking", "Parkeren bij je bestemming", it) },
                p.actions.onFindCharging?.let { Triple("charge", "Laden bij je bestemming", it) },
            )
        if (near.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                near.forEach { (icon, label, action) -> DeckButton(icon, label, action) }
            }
        }
    }
}

@Composable
private fun DeckButton(icon: String?, description: String, onClick: () -> Unit, label: String? = null) {
    val t = BrumiTheme.current
    Box(
        Modifier
            .size(width = 48.dp, height = 44.dp)
            .themedSurface(SurfaceRole.Control, shape = t.shapes.controlShape, withEffect = false)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) ThemedIcon(icon, t.colors.onPanel, size = 22.dp)
        if (label != null) Text(label, style = t.typography.label.copy(fontSize = 16.sp), color = t.colors.onPanel)
    }
}

/** MELDEN button with the stop action underneath. */
@Composable
private fun ControlDeck(p: NavigationHudParams) {
    val t = BrumiTheme.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            t.spec.word("report", "Melden").uppercase(),
            style = t.typography.accent.copy(fontSize = 24.sp, lineHeight = 26.sp, letterSpacing = 1.sp),
            color = t.colors.onPanel,
            modifier =
                Modifier
                    .size(width = 120.dp, height = 56.dp)
                    .themedSurface(SurfaceRole.Control, shape = t.shapes.controlShape, withEffect = false)
                    .clickable(role = Role.Button, onClick = p.actions.onReport)
                    .padding(top = 14.dp),
            textAlign = TextAlign.Center,
        )
        Text(
            "▲ = ${t.spec.word("stop", "Stop").uppercase()}",
            style = t.typography.label.copy(fontSize = 10.sp),
            color = t.colors.onPanelMuted,
            modifier =
                Modifier
                    .clickable(
                        role = Role.Button,
                        onClick = p.actions.onStop,
                    ).padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/** Round minimap: the city blocks around you with the route highlighted. */
@Composable
private fun MiniMap(modifier: Modifier) {
    val t = BrumiTheme.current
    val m = t.map
    Canvas(modifier.clip(CircleShape).background(m.land).border(4.dp, t.colors.border, CircleShape)) {
        val u = size.width / 104f
        drawRect(t.variant.extra("minimapBg", m.land))
        listOf(
            Offset(8f, 8f) to Size(34f, 30f),
            Offset(62f, 8f) to Size(34f, 30f),
            Offset(8f, 56f) to Size(34f, 40f),
            Offset(62f, 56f) to Size(34f, 40f),
        ).forEach { (o, s) -> drawRect(m.block, Offset(o.x * u, o.y * u), Size(s.width * u, s.height * u)) }
        drawRect(m.route.copy(alpha = 0.6f), Offset(46f * u, 44f * u), Size(10f * u, 60f * u))
        drawRect(m.route.copy(alpha = 0.6f), Offset(0f, 42f * u), Size(56f * u, 10f * u))
        drawRect(m.vehicle, Offset(47f * u, 74f * u), Size(8f * u, 8f * u))
        drawRect(t.colors.border, Offset(96f * u, 44f * u), Size(8f * u, 8f * u))
    }
}

/** Speed limit sign on top of a half-round gauge with the current speed. */
@Composable
private fun Speedometer(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val limit = p.speed.limitKmh
    val fraction = (p.speed.currentKmh / ((limit ?: 100) * 1.3f)).coerceIn(0f, 1f)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        limit?.let { t.slots.speedSign(SpeedSignParams(it, size = 50.dp), Modifier.offset(y = 6.dp)) }
        Box(contentAlignment = Alignment.BottomCenter) {
            Canvas(Modifier.size(width = 116.dp, height = 62.dp)) {
                val stroke = 8.dp.toPx()
                val d = size.width - stroke * 2
                val tl = Offset(stroke, stroke)
                drawArc(t.map.block, 180f, 180f, false, tl, Size(d, d), style = Stroke(stroke))
                drawArc(
                    lerp(t.colors.border, t.colors.danger, p.speed.overShare),
                    180f,
                    180f * fraction,
                    false,
                    tl,
                    Size(d, d),
                    style = Stroke(stroke),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${p.speed.currentKmh}",
                    style = t.typography.number.copy(fontSize = 30.sp, lineHeight = 30.sp),
                    color = t.colors.onPanel,
                )
                Text(
                    "KM/U",
                    style = t.typography.label.copy(fontSize = 9.sp, lineHeight = 11.sp),
                    color = t.colors.onPanelMuted,
                )
            }
        }
    }
}

/** Pixel car seen from above: pink frame, cyan windows. */
@Composable
private fun ArcadeCar(p: VehicleParams, modifier: Modifier) {
    val m = BrumiTheme.map
    Canvas(
        modifier.size(width = p.size * 0.9f, height = p.size * 1.3f).semantics { contentDescription = "Jouw positie" },
    ) {
        drawPixels(
            listOf(
                "PPPPPPPPPPP",
                "PKKKKKKKKKP",
                "PKCCCCCCCKP",
                "PKCCCCCCCKP",
                "PKKKKKKKKKP",
                "PKWWWWWWWKP",
                "PKWWWWWWWKP",
                "PKKKKKKKKKP",
                "PKKKKKKKKKP",
                "PKCCCCCCCKP",
                "PKCCCCCCCKP",
                "PKKKKKKKKKP",
                "PKKKKKKKKKP",
                "PPPPPPPPPPP",
            ),
            mapOf('P' to m.vehicle, 'K' to m.land, 'C' to m.decorAlt, 'W' to m.vehicleInner),
        )
    }
}

/** A speed camera as a pixel camera box; any other report as a framed box with its pixel icon in its colour. */
@Composable
private fun ArcadeCamera(p: MapMarkerParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val m = t.map
    if (p.hazard.type != ReportType.SPEED_CAMERA) {
        val (fill, _) = markerColors(t, p.hazard.type)
        Box(
            modifier
                .size(34.dp)
                .background(m.block)
                .border(3.dp, fill)
                .semantics { contentDescription = p.hazard.label },
            contentAlignment = Alignment.Center,
        ) { ThemedIcon(p.hazard.type.key, fill, size = 20.dp) }
        return
    }
    Canvas(modifier.size(width = 54.dp, height = 34.dp).semantics { contentDescription = p.hazard.label }) {
        drawPixels(
            listOf(
                "HHHHHHHHHHHHHHH",
                "HKKKKKKKKKKKKKH",
                "HKKKWWWWWWWKKKH",
                "HKKKWWHHHWWKKHH",
                "HKKKWWHHHWWKKKH",
                "HKKKWWWWWWWKKKH",
                "HKKKKKKKKKKKKKH",
                "HHHHHHHHHHHHHHH",
            ),
            mapOf('H' to m.hazard, 'K' to m.block, 'W' to m.vehicleInner),
        )
    }
}
