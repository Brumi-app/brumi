package app.brumi.core.theme.slots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brumi.core.model.Format
import app.brumi.core.model.ReportType
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.SurfaceRole
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.speedTint
import app.brumi.core.theme.components.themedSurface

/**
 * Slot styles of the classic night theme ("night"), steampunk ("steampunk") and cyberpunk ("neon").
 * They follow ontwerpen/KlassiekNacht, Steampunk and Cyberpunk. Colours come from the variant tokens and
 * extras, so the same style can serve other themes with a similar build.
 */
internal object StyledSlots {
    // Klassiek nacht
    val nightBanner: Slot<InstructionParams> = { p, m -> TileBanner(p, m, TileBannerStyle.Night) }
    val nightHazard: Slot<HazardNoticeParams> = { p, m -> HazardCard(p, m) }
    val nightTrip: Slot<TripPanelParams> = { p, m -> TripBar(p, m) }

    /** Report and menu sit in the trip panel; the map keeps the other buttons. */
    val panelControls: Slot<MapControlsParams> = { p, m -> MapButtons(p, m, withPanelActions = false) }
    val inlineSpeed: Slot<CurrentSpeedParams> = { p, m -> InlineSpeed(p, m) }
    val filledVehicle: Slot<VehicleParams> = { p, m -> FilledVehicle(p, m) }
    val nightMarker: Slot<MapMarkerParams> = { p, m -> TriangleMarker(p, m) }

    // Steampunk
    val steamBanner: Slot<InstructionParams> = { p, m -> TileBanner(p, m, TileBannerStyle.Steampunk) }
    val tagHazard: Slot<HazardNoticeParams> = { p, m -> HazardTag(p, m) }
    val buttonsTrip: Slot<TripPanelParams> = { p, m -> TripWithButtons(p, m) }
    val gaugeSpeed: Slot<CurrentSpeedParams> = { p, m -> GaugeSpeed(p, m) }
    val medallionVehicle: Slot<VehicleParams> = { p, m -> MedallionVehicle(p, m) }
    val brassMarker: Slot<MapMarkerParams> = { p, m -> BrassMarker(p, m) }

    // Cyberpunk
    val neonBanner: Slot<InstructionParams> = { p, m -> TileBanner(p, m, TileBannerStyle.Neon) }
    val neonVehicle: Slot<VehicleParams> = { p, m -> NeonVehicle(p, m) }
    val neonMarker: Slot<MapMarkerParams> = { p, m -> DiamondMarker(p, m) }
}

internal enum class TileBannerStyle { Night, Steampunk, Neon, Pixel, Comic }

/**
 * Instruction banner with the manoeuvre in a tile on the left: an accent square (night), a brass medallion
 * (steampunk), a dark cut tile on yellow (neon) or a bare pixel arrow (pixel).
 */
@Composable
internal fun TileBanner(p: InstructionParams, modifier: Modifier, style: TileBannerStyle) {
    val t = BrumiTheme.current
    val c = t.colors
    val i = p.instruction
    val onAccentBanner = style == TileBannerStyle.Neon
    val distanceColor = t.variant.extra("bannerDistance", if (onAccentBanner) c.onAccent else c.onPanel)
    val subColor = if (onAccentBanner) c.onAccent else t.variant.extra("bannerSub", c.onPanelMuted)
    val word = SlotText.maneuverWord(t, i.maneuver)
    val distance = Format.distance(i.distanceMeters)
    val title =
        when (style) {
            TileBannerStyle.Neon -> "$distance ◂ $word".uppercase().replace(" M ", "M ")
            // The distance first: that is what may never be cut off.
            TileBannerStyle.Comic -> "$distance: $word!".uppercase()
            else -> distance
        }
    val sub =
        if (style == TileBannerStyle.Neon || style == TileBannerStyle.Comic) {
            Format.roadLine(i)
        } else {
            SlotText.actionLine(t, i)
        }
    Column(
        modifier
            .themedSurface(if (onAccentBanner) SurfaceRole.Accent else SurfaceRole.Panel, border = !onAccentBanner)
            .clickableIf(p.onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (style) {
                TileBannerStyle.Pixel -> ThemedIcon(i.maneuver.iconKey, c.accent, size = 40.dp)
                else -> {
                    val tileShape: Shape =
                        when (style) {
                            TileBannerStyle.Steampunk -> t.shapes.chipShape
                            else -> t.shapes.controlShape
                        }
                    val tileBg =
                        when (style) {
                            TileBannerStyle.Night, TileBannerStyle.Comic -> c.accent
                            TileBannerStyle.Steampunk -> c.onPanel
                            else -> c.onAccent
                        }
                    val glyph =
                        when (style) {
                            TileBannerStyle.Night, TileBannerStyle.Comic -> c.onAccent
                            TileBannerStyle.Steampunk -> c.panel
                            else -> c.accent
                        }
                    Box(
                        Modifier
                            .size(if (style == TileBannerStyle.Night) 64.dp else 58.dp)
                            .themedSurface(
                                shape = tileShape,
                                border = style == TileBannerStyle.Steampunk || style == TileBannerStyle.Comic,
                                withEffect = false,
                                color = tileBg,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        ThemedIcon(i.maneuver.iconKey, glyph, size = 36.dp)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val shadow = t.variant.extras["bannerShadow"]
                Text(
                    t.typography.transform(title),
                    style =
                        t.typography.number.copy(
                            fontSize =
                                when (style) {
                                    TileBannerStyle.Neon -> 25.sp
                                    TileBannerStyle.Comic -> 28.sp
                                    else -> 32.sp
                                },
                            lineHeight = if (style == TileBannerStyle.Neon) 28.sp else 34.sp,
                            shadow = shadow?.let { Shadow(it, Offset(4f, 0f), 0f) },
                        ),
                    color = distanceColor,
                    maxLines = 1,
                )
                Text(
                    if (style == TileBannerStyle.Pixel) sub.uppercase() else t.typography.transform(sub),
                    style = t.typography.title.copy(fontSize = if (style == TileBannerStyle.Pixel) 14.sp else 18.sp),
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val then = i.thenManeuver
        val tileWidth =
            if (style ==
                TileBannerStyle.Night
            ) {
                64.dp
            } else if (style == TileBannerStyle.Pixel) {
                40.dp
            } else {
                58.dp
            }
        if (p.showNext && !(p.prominentThen && then != null)) {
            // Portrait: what comes next as one short line under the text, as in the other banners.
            SlotText.thenLine(t, i)?.let { line ->
                Text(
                    if (style == TileBannerStyle.Pixel) line.uppercase() else t.typography.transform(line),
                    style = t.typography.caption.copy(fontSize = if (style == TileBannerStyle.Pixel) 13.sp else 15.sp),
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = tileWidth + 14.dp),
                )
            }
        }
        if (p.showNext && p.prominentThen && then != null) {
            // The next step with its own arrow, in line with the tile above: "Daarna links", "na 200 m · N410".
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.width(tileWidth), contentAlignment = Alignment.Center) {
                    ThemedIcon(then.iconKey, if (onAccentBanner) c.onAccent else c.accent, size = 30.dp)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        t.typography.transform("Daarna ${SlotText.maneuverWord(t, then)}"),
                        style = t.typography.title.copy(fontSize = 17.sp),
                        color = distanceColor,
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
                            color = subColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Night: full-width warning card with a triangle and a second line with the limit and your speed. */
@Composable
private fun HazardCard(p: HazardNoticeParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Row(
        modifier
            .fillMaxWidth()
            .themedSurface(SurfaceRole.Warning, shape = t.shapes.controlShape, withEffect = false)
            .border(2.dp, t.colors.warningBorder, t.shapes.controlShape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ThemedIcon("gevaar", t.colors.warningBorder, size = 26.dp)
        Column {
            Text(
                t.typography.transform(SlotText.hazard(t, p.hazard, p.speed.limitKmh, p.speed.currentKmh)),
                style = t.typography.title.copy(fontSize = 16.sp),
                color = t.colors.onWarning,
            )
            if (p.speed.limitKmh != null) {
                Text(
                    SlotText
                        .hazard(t, p.hazard, p.speed.limitKmh, p.speed.currentKmh, "hazardDetail")
                        .takeIf { t.spec.words.containsKey("hazardDetail") }
                        ?: "Max. ${p.speed.limitKmh} km/u · je rijdt ${p.speed.currentKmh}",
                    style = t.typography.caption,
                    color = t.variant.extra("warningMuted", t.colors.onWarning),
                )
            }
        }
    }
}

/** Steampunk and neon: a plain label. Neon draws a thick bar on the left (extra "hazardBar"). */
@Composable
private fun HazardTag(p: HazardNoticeParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val bar = t.variant.extras["hazardBar"]
    Text(
        t.typography.transform(SlotText.hazard(t, p.hazard, p.speed.limitKmh, p.speed.currentKmh)),
        style = t.typography.accent.copy(fontSize = 16.sp),
        color = t.colors.onWarning,
        modifier =
            modifier
                .themedSurface(SurfaceRole.Warning, shape = t.shapes.chipShape, withEffect = false)
                .drawBehind { if (bar != null) drawRect(bar, size = Size(6.dp.toPx(), size.height)) }
                .padding(start = if (bar != null) 16.dp else 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
    )
}

/** Night: dark bar at the bottom with the times, a round report button, menu and Stop. */
@Composable
private fun TripBar(p: TripPanelParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val c = t.colors
    val surface =
        if (p.docked) {
            modifier
                .background(t.variant.extra("bar", c.panel))
                .drawBehind { drawRect(c.controlBorder, size = Size(size.width, 2.dp.toPx())) }
                .navigationBarsPadding()
        } else {
            modifier
        }
    val buttons: @Composable () -> Unit = {
        RoundIconButton("report", c.reportIcon, "Melding maken", p.onReport)
        RoundIconButton("menu", c.onPanel, "Menu", p.onMenu)
    }
    val stop: @Composable () -> Unit = {
        t.slots.actionButton(
            ActionButtonParams(t.spec.word("stop", "Stop"), null, p.onStop, ButtonEmphasis.Danger, prominent = true),
            Modifier,
        )
    }
    if (p.docked) {
        Row(
            surface.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EtaTexts(p, Modifier.weight(1f))
            buttons()
            stop()
        }
    } else {
        // A card (landscape, Android Auto): too narrow for times and buttons side by side, so the times on top.
        Column(
            surface.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EtaTexts(p, Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                buttons()
                Spacer(Modifier.weight(1f))
                stop()
            }
        }
    }
}

@Composable
internal fun RoundIconButton(icon: String, tint: Color, description: String, onClick: () -> Unit) {
    val t = BrumiTheme.current
    Box(
        Modifier
            .size(52.dp)
            .themedSurface(SurfaceRole.Control, shape = t.shapes.chipShape, withEffect = false)
            .clickableIf(onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        ThemedIcon(icon, tint, size = 24.dp)
    }
}

/** Steampunk and neon: times on top, then two big buttons: report and stop. A small menu button sits beside the times. */
@Composable
private fun TripWithButtons(p: TripPanelParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val c = t.colors
    val edge = (t.spec.borderWidth * 1.5f).coerceAtLeast(2.dp)
    val surface =
        if (p.docked) {
            modifier
                .themedSurface(shape = t.shapes.sheetShape, border = false)
                .drawBehind { drawRect(c.border, size = Size(size.width, edge.toPx())) }
                .navigationBarsPadding()
        } else {
            modifier
        }
    Column(
        surface.padding(
            start = 20.dp,
            end = 20.dp,
            top = 16.dp + if (p.docked) edge else 0.dp,
            bottom = if (p.docked) 20.dp else 14.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EtaTexts(p, Modifier.weight(1f))
            RoundIconButton("menu", c.onPanel, "Menu", p.onMenu)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            t.slots.actionButton(
                ActionButtonParams(t.spec.word("report", "Melden"), null, p.onReport),
                Modifier.weight(1f),
            )
            t.slots.actionButton(
                ActionButtonParams(t.spec.word("stop", "Stop"), null, p.onStop, ButtonEmphasis.Danger),
                Modifier.weight(1f),
            )
        }
    }
}

/** Night and pixel: "48 km/u" on one line in a bordered box. */
@Composable
private fun InlineSpeed(p: CurrentSpeedParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val tint = speedTint(p.speed, t.colors.control, t.colors.controlBorder, t.colors.speedNumber, t.colors.onPanelMuted)
    Row(
        modifier
            .themedSurface(
                SurfaceRole.Control,
                shape = t.shapes.controlShape,
                withEffect = false,
                color = tint.background,
                borderColorOverride = tint.border,
            ).padding(horizontal = 14.dp, vertical = 6.dp)
            .semantics { contentDescription = "Huidige snelheid ${p.speed.currentKmh} kilometer per uur" },
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "${p.speed.currentKmh}",
            style = t.typography.number.copy(fontSize = 28.sp, lineHeight = 32.sp),
            color = tint.ink,
        )
        Text(
            t.typography.transform("km/u"),
            style = t.typography.caption,
            color = tint.muted,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

/** Steampunk: round brass gauge. */
@Composable
private fun GaugeSpeed(p: CurrentSpeedParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val tint = speedTint(p.speed, t.colors.panel, t.colors.border, t.colors.speedNumber, t.colors.onPanel)
    Column(
        modifier
            .size(76.dp)
            .themedSurface(
                SurfaceRole.Panel,
                shape = t.shapes.chipShape,
                withEffect = false,
                color = tint.background,
                borderColorOverride = tint.border,
            ).semantics { contentDescription = "Huidige snelheid ${p.speed.currentKmh} kilometer per uur" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "${p.speed.currentKmh}",
            style = t.typography.number.copy(fontSize = 24.sp, lineHeight = 24.sp),
            color = tint.ink,
        )
        Text(
            "km/u",
            style = t.typography.caption.copy(fontSize = 11.sp),
            color = tint.muted,
        )
    }
}

/** Night: filled disc in the vehicle colour with a dark arrow. */
@Composable
private fun FilledVehicle(p: VehicleParams, modifier: Modifier) {
    val map = BrumiTheme.map
    Canvas(modifier.size(p.size).rotate(p.bearing).semantics { contentDescription = "Jouw positie" }) {
        val r = size.minDimension / 2
        drawCircle(map.vehicle.copy(alpha = 0.14f), r)
        drawCircle(map.vehicle, r * 0.6f)
        drawArrow(map.vehicleInner, r * 0.38f)
    }
}

/** Steampunk: brass medallion with a dark ring and arrow. */
@Composable
private fun MedallionVehicle(p: VehicleParams, modifier: Modifier) {
    val map = BrumiTheme.map
    Canvas(modifier.size(p.size * 0.75f).rotate(p.bearing).semantics { contentDescription = "Jouw positie" }) {
        val r = size.minDimension / 2
        drawCircle(map.vehicle, r - 2.dp.toPx())
        drawCircle(map.vehicleInner, r - 2.dp.toPx(), style = Stroke(3.dp.toPx()))
        drawArrow(map.vehicleInner, r * 0.6f)
    }
}

/** Neon: a glowing arrow without a disc. */
@Composable
private fun NeonVehicle(p: VehicleParams, modifier: Modifier) {
    val map = BrumiTheme.map
    Canvas(modifier.size(p.size).rotate(p.bearing).semantics { contentDescription = "Jouw positie" }) {
        val u = size.minDimension * 0.36f
        drawArrow(map.vehicle.copy(alpha = 0.18f), u * 1.35f)
        drawArrow(map.vehicle.copy(alpha = 0.35f), u * 1.15f)
        drawArrow(map.vehicle, u)
    }
}

/** Night: a warning triangle in the kind's colour with its icon; the callout around it carries the text. */
@Composable
private fun TriangleMarker(p: MapMarkerParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val map = t.map
    val (fill, ink) = markerColors(t, p.hazard.type)
    Box(modifier.size(34.dp).semantics { contentDescription = p.hazard.label }) {
        Canvas(Modifier.size(34.dp)) {
            val w = size.width
            val h = size.height
            val tri =
                Path().apply {
                    moveTo(w / 2, h * 0.06f)
                    lineTo(w * 0.97f, h * 0.9f)
                    lineTo(w * 0.03f, h * 0.9f)
                    close()
                }
            drawPath(tri, fill)
            drawPath(tri, map.land, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
        }
        ThemedIcon(p.hazard.type.key, ink, Modifier.align(Alignment.Center).padding(top = 9.dp), size = 15.dp)
    }
}

/** Steampunk: dark disc with a brass ring and the kind's icon as the lens. */
@Composable
private fun BrassMarker(p: MapMarkerParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val (fill, _) = markerColors(t, p.hazard.type)
    Box(modifier.size(36.dp).semantics { contentDescription = p.hazard.label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(36.dp)) {
            val r = size.minDimension / 2
            drawCircle(t.colors.panel, r - 2.dp.toPx())
            drawCircle(t.colors.border, r - 2.dp.toPx(), style = Stroke(4.dp.toPx()))
        }
        ThemedIcon(p.hazard.type.key, fill, size = 17.dp)
    }
}

/**
 * Neon: a glowing diamond with the kind's icon. A theme may name its cameras (word "cameraLabel", "SCAN-CAM"):
 * then a speed camera carries that name beside it; the callout around it says what it is.
 */
@Composable
private fun DiamondMarker(p: MapMarkerParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val map = t.map
    val (fill, _) = markerColors(t, p.hazard.type)
    val name = t.spec.words["cameraLabel"]?.takeIf { p.hazard.type == ReportType.SPEED_CAMERA }
    Row(modifier.semantics { contentDescription = p.hazard.label }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(40.dp)) {
                val c = center
                val d = size.minDimension * 0.47f
                val diamond =
                    Path().apply {
                        moveTo(c.x, c.y - d)
                        lineTo(c.x + d, c.y)
                        lineTo(c.x, c.y + d)
                        lineTo(c.x - d, c.y)
                        close()
                    }
                drawPath(diamond, fill.copy(alpha = 0.25f), style = Stroke(8.dp.toPx()))
                drawPath(diamond, map.land)
                drawPath(diamond, fill, style = Stroke(3.dp.toPx()))
            }
            ThemedIcon(p.hazard.type.key, fill, size = 16.dp)
        }
        if (name != null) {
            Text(
                name.uppercase(),
                style = t.typography.accent.copy(fontSize = 13.sp),
                color = map.hazard,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}
