package app.brumi.core.theme.slots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brumi.core.model.Format
import app.brumi.core.model.SoundMode
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.ChangeFromTop
import app.brumi.core.theme.components.Edge
import app.brumi.core.theme.components.SlideIn
import app.brumi.core.theme.components.SurfaceRole
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface

/** Slot styles of the Pixel RPG theme (ontwerpen/PixelRPG, LiggendRPG). */
internal object RpgSlots {
    val hud: Slot<NavigationHudParams> = { p, m -> RpgHud(p, m) }
    val banner: Slot<InstructionParams> = { p, m -> TileBanner(p, m, TileBannerStyle.Pixel) }
    val vehicle: Slot<VehicleParams> = { p, m -> PixelCar(p, m) }
    val marker: Slot<MapMarkerParams> = { p, m -> PixelSign(p, m) }
}

/**
 * Game screen: instruction box at the top, quest card ("RIT") with a progress bar, a command menu on the
 * right and a dialogue box at the bottom that narrates warnings and the next step.
 */
@Composable
private fun RpgHud(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    if (p.landscape) {
        Row(
            modifier.fillMaxSize().safeDrawingPadding().padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.width(340.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RpgBanner(p, prominentThen = true)
                QuestOrReroute(p, Modifier.fillMaxWidth())
                p.sectionCheck?.let { t.slots.sectionCheck(SectionCheckParams(it), Modifier.fillMaxWidth()) }
                p.debugContent?.invoke()
                Spacer(Modifier.weight(1f))
                DialogBox(p, Modifier.fillMaxWidth())
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                // Above the road, as in every theme.
                p.matrixBoard?.let { t.slots.matrixBoard(MatrixBoardParams(it), Modifier.align(Alignment.TopCenter)) }
                RpgBottomLeft(p, Modifier.align(Alignment.BottomStart))
                CommandMenu(p, Modifier.align(Alignment.BottomEnd))
            }
        }
        return
    }
    Box(modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RpgBanner(p, prominentThen = false)
            if (p.reroute != null) {
                p.matrixBoard?.let { t.slots.matrixBoard(MatrixBoardParams(it), Modifier) }
                p.debugContent?.invoke()
                QuestOrReroute(p, Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        p.matrixBoard?.let { t.slots.matrixBoard(MatrixBoardParams(it), Modifier) }
                        p.debugContent?.invoke()
                    }
                    QuestCard(p, Modifier.width(196.dp))
                }
            }
            p.sectionCheck?.let { t.slots.sectionCheck(SectionCheckParams(it), Modifier.fillMaxWidth()) }
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                RpgBottomLeft(p, Modifier.weight(1f))
                CommandMenu(p, Modifier)
            }
            DialogBox(p, Modifier.fillMaxWidth())
        }
    }
}

/** The trip card with the arrival time, or in its place a faster route on offer. */
@Composable
private fun QuestOrReroute(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val offer = p.reroute
    if (offer != null) {
        t.slots.rerouteAdvice(
            RerouteAdviceParams(offer, p.actions.onAcceptReroute, p.actions.onDismissReroute),
            modifier,
        )
    } else {
        QuestCard(p, modifier)
    }
}

/** The instruction box; far from the next turn it folds into the speed row, a tap unfolds it. */
@Composable
private fun RpgBanner(p: NavigationHudParams, prominentThen: Boolean) {
    val t = BrumiTheme.current
    SlideIn(!p.instructionCollapsed, Edge.TOP) {
        ChangeFromTop(p.instruction, { it.maneuverKey }) { instruction ->
            t.slots.instructionBanner(
                InstructionParams(instruction, onClick = p.actions.onToggleInstruction, prominentThen = prominentThen),
                Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun RpgBottomLeft(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (p.lanes.isNotEmpty()) t.slots.laneGuidance(LaneGuidanceParams(p.lanes), Modifier)
        if (p.instructionCollapsed) {
            t.slots.compactInstruction(CompactInstructionParams(p.instruction, p.actions.onToggleInstruction), Modifier)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            p.speed.limitKmh?.let { t.slots.speedSign(SpeedSignParams(it, size = 54.dp), Modifier) }
            t.slots.currentSpeed(CurrentSpeedParams(p.speed), Modifier)
        }
        p.currentRoad?.let { t.slots.roadName(RoadNameParams(it), Modifier) }
    }
}

/** "RIT · Nv. 12 min", a hit-point style progress bar and "8,4 / 13,5 · 08:42". */
@Composable
private fun QuestCard(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val c = t.colors
    val total =
        if (p.progress in
            0f..0.99f
        ) {
            p.eta.remainingMeters / (1f - p.progress)
        } else {
            p.eta.remainingMeters.toFloat()
        }
    Column(
        modifier
            .themedSurface(SurfaceRole.PanelAlt, shape = t.shapes.controlShape, withEffect = false)
            .clickableIf(p.actions.onEta)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row {
            Text(
                "RIT",
                style = t.typography.label.copy(fontSize = 16.sp),
                color = c.onPanel,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Nv. ${SlotText.minutes(t, p.eta.remainingMinutes)}",
                style = t.typography.label.copy(fontSize = 16.sp),
                color = c.onPanel,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("KM", style = t.typography.label.copy(fontSize = 13.sp), color = t.variant.extra("xp", c.accent))
            Box(
                Modifier
                    .weight(1f)
                    .height(10.dp)
                    .clip(t.shapes.badgeShape)
                    .background(t.variant.extra("barTrack", c.panel))
                    .border(2.dp, c.border, t.shapes.badgeShape),
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(p.progress.coerceIn(0f, 1f)).background(c.positive))
            }
        }
        Text(
            "${Format.distance(
                p.eta.remainingMeters,
            ).removeSuffix(
                " km",
            )} / ${(total / 1000f).let { "%.1f".format(it).replace('.', ',') }} · ${p.eta.arrivalTime}",
            style = t.typography.caption.copy(fontSize = 14.sp),
            color = c.onPanel,
            modifier = Modifier.align(Alignment.End),
        )
    }
}

/**
 * Command menu: "► MELDEN", the sound mode ("GELUID: KORT", a tap switches), a stop on the way, parking or
 * charging near the destination, re-centring, "MENU" and "STOP".
 */
@Composable
private fun CommandMenu(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val a = p.actions
    val items =
        listOfNotNull(
            t.spec.word("report", "Melden") to a.onReport,
            "Geluid: ${soundWord(p.sound)}" to a.onToggleSound,
            a.onAddStop?.let { "Tussenstop" to it },
            a.onFindParking?.let { "Parkeren" to it },
            a.onFindCharging?.let { "Laden" to it },
            "Centreer" to a.onLocate,
            "Menu" to a.onMenu,
            t.spec.word("stop", "Stop") to a.onStop,
        )
    // Folded to one line, so the map stays free; while the reroute card asks, the menu steps aside.
    if (p.reroute != null) return
    var open by remember { mutableStateOf(false) }
    if (!open) {
        Text(
            "► " + t.spec.word("commands", "Acties").uppercase(),
            style = t.typography.title.copy(fontSize = 15.sp),
            color = t.colors.onPanel,
            maxLines = 1,
            modifier =
                modifier
                    .themedSurface()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { open = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
        )
        return
    }
    Column(modifier.themedSurface().padding(6.dp)) {
        (items + ("Sluiten" to {})).forEachIndexed { index, (label, action) ->
            Text(
                (if (index == 0) "► " else "   ") + label.uppercase(),
                style = t.typography.title.copy(fontSize = 15.sp),
                color = t.colors.onPanel,
                maxLines = 1,
                modifier =
                    Modifier
                        .heightIn(min = 40.dp)
                        .clickable(role = Role.Button) {
                            open = false
                            action()
                        }.padding(horizontal = 10.dp, vertical = 9.dp),
            )
        }
    }
}

/** The sound mode in one short word, for a menu line. */
internal fun soundWord(mode: SoundMode): String =
    when (mode) {
        SoundMode.OFF -> "uit"
        SoundMode.ALERTS -> "meldingen"
        SoundMode.SHORT -> "kort"
        SoundMode.NORMAL -> "normaal"
        SoundMode.FULL -> "uitgebreid"
    }

/** Dialogue box: toast, then hazard ("Een wilde FLITSER verschijnt..."), then the next step. */
@Composable
private fun DialogBox(p: NavigationHudParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val toast = p.toast
    val text =
        when {
            toast != null -> toast.text
            p.hazard != null ->
                SlotText.hazard(
                    t,
                    p.hazard,
                    p.speed.limitKmh,
                    p.speed.currentKmh,
                    if (p.speed.limitKmh != null) "hazardDialog" else "hazard",
                )
            else -> SlotText.thenLine(t, p.instruction) ?: Format.roadLine(p.instruction)
        }
    val undo = toast?.undoLabel
    val secondary = toast?.secondaryLabel
    Box(
        modifier
            .themedSurface()
            .then(
                if (undo != null && secondary == null) {
                    Modifier.clickable(role = Role.Button, onClick = p.actions.onUndoToast)
                } else {
                    Modifier
                },
            ).padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
    ) {
        if (secondary != null && undo != null) {
            // A question: the answers as dialogue choices, like in the game.
            Column(Modifier.padding(end = 14.dp)) {
                Text(
                    text,
                    style = t.typography.body.copy(fontSize = 20.sp, lineHeight = 29.sp),
                    color = t.colors.onPanel,
                )
                Row {
                    val choices = listOf(undo to p.actions.onUndoToast, secondary to p.actions.onToastSecondary)
                    choices.forEach { (label, onClick) ->
                        Text(
                            "► ${label.uppercase()}",
                            style = t.typography.body.copy(fontSize = 20.sp, lineHeight = 29.sp),
                            color = t.colors.accent,
                            modifier =
                                Modifier
                                    .clickable(
                                        role = Role.Button,
                                        onClick = onClick,
                                    ).padding(end = 18.dp, top = 6.dp),
                        )
                    }
                }
            }
        } else {
            Text(
                text + if (undo != null) "  ► ${undo.uppercase()}" else "",
                style = t.typography.body.copy(fontSize = 20.sp, lineHeight = 29.sp),
                color = t.colors.onPanel,
                modifier = Modifier.padding(end = 14.dp),
            )
        }
        Text("▼", style = t.typography.caption, color = t.colors.accent, modifier = Modifier.align(Alignment.BottomEnd))
    }
}

/** Top view of a small red car, drawn in pixels. */
@Composable
private fun PixelCar(p: VehicleParams, modifier: Modifier) {
    val map = BrumiTheme.map
    val glass = BrumiTheme.current.variant.extra("glass", map.onShield)
    Canvas(modifier.size(p.size * 0.6f).semantics { contentDescription = "Jouw positie" }) {
        drawPixels(
            listOf(
                "..BBBBBB..",
                ".BBBBBBBB.",
                ".BGGGGGGB.",
                "DBGGGGGGBD",
                "DBBBBBBBBD",
                ".BBBBBBBB.",
                ".BBBBBBBB.",
                "DBBBBBBBBD",
                "DBGGGGGGBD",
                ".BBBBBBBB.",
                "..BBBBBB..",
            ),
            mapOf('B' to map.vehicle, 'D' to map.vehicleInner, 'G' to glass),
        )
    }
}

/** A white pixel sign next to the road with the kind's pixel icon in its colour. */
@Composable
private fun PixelSign(p: MapMarkerParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val (fill, _) = markerColors(t, p.hazard.type)
    Box(
        modifier.size(width = 30.dp, height = 30.dp).semantics { contentDescription = p.hazard.label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(30.dp)) {
            drawPixels(
                listOf(
                    "DDDDDDDDDD",
                    "DWWWWWWWWD",
                    "DWWWWWWWWD",
                    "DWWWWWWWWD",
                    "DWWWWWWWWD",
                    "DWWWWWWWWD",
                    "DWWWWWWWWD",
                    "DWWWWWWWWD",
                    "DWWWWWWWWD",
                    "DDDDDDDDDD",
                ),
                mapOf('D' to t.map.vehicleInner, 'W' to t.colors.panel),
            )
        }
        ThemedIcon(p.hazard.type.key, fill, size = 18.dp)
    }
}

/** Draws character rows as square pixels; '.' is transparent. */
internal fun DrawScope.drawPixels(rows: List<String>, palette: Map<Char, Color>) {
    val cols = rows.maxOf { it.length }
    val cell = minOf(size.width / cols, size.height / rows.size)
    val ox = (size.width - cell * cols) / 2
    val oy = (size.height - cell * rows.size) / 2
    rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, ch ->
            palette[ch]?.let { drawRect(it, Offset(ox + x * cell, oy + y * cell), Size(cell + 0.5f, cell + 0.5f)) }
        }
    }
}
