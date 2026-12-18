package app.brumi.core.theme.slots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brumi.core.model.MatrixAspect
import app.brumi.core.model.PinKind
import app.brumi.core.model.PlaceKind
import app.brumi.core.model.ReportType
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.ResolvedTheme
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface

/**
 * The theme's pin with its tip on the place: green with a dot for the start, the accent colour with its number
 * for a stop, red with a flag for the destination. A pin in the panel colour behind it keeps it apart from the map.
 */
@Composable
internal fun DefaultMapPin(p: MapPinParams, modifier: Modifier) {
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

/**
 * The designs' map tip: dot on the road, a line to the side and a card with the theme's own marker (or speed
 * sign) and the label. Marker, sign and card come from the theme, so every theme draws it in its own style.
 */
@Composable
internal fun DefaultMapCallout(p: MapCalloutParams, modifier: Modifier) {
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

internal val CALLOUT_LINE = 18.dp

/**
 * Charging location or fuel station: a disc with the icon (fast chargers in the accent colour, full ones muted);
 * zoomed in, a card with the operator or brand and free points, power and price.
 */
@Composable
internal fun DefaultMapPlace(p: MapPlaceParams, modifier: Modifier) {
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

@Composable
internal fun DefaultMatrixBoard(p: MatrixBoardParams, modifier: Modifier) {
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
internal fun MatrixCell(aspect: MatrixAspect, cell: Color, red: Color, white: Color, numberStyle: TextStyle) {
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

/** White disc with an arrow in the route colour and a soft halo. */
@Composable
internal fun DefaultVehicle(p: VehicleParams, modifier: Modifier) {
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
internal fun DefaultMapMarker(p: MapMarkerParams, modifier: Modifier) {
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
