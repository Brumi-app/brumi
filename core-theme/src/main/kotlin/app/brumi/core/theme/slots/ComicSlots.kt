package app.brumi.core.theme.slots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.SurfaceRole
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Slot style "comic": panels with ink lines, captions and starbursts, after ontwerpen/Stripboek. */
internal object ComicSlots {
    val banner: Slot<InstructionParams> = { p, m -> TileBanner(p, m, TileBannerStyle.Comic) }
    val hazard: Slot<HazardNoticeParams> = { p, m -> Caption(p, m) }
    val trip: Slot<TripPanelParams> = { p, m -> TripPanel(p, m) }
    val vehicle: Slot<VehicleParams> = { p, m -> InkVehicle(p, m) }
    val marker: Slot<MapMarkerParams> = { p, m -> Starburst(p, m) }
}

/** The narrator's yellow caption, a little askew. */
@Composable
private fun Caption(p: HazardNoticeParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Text(
        t.typography.transform(SlotText.hazard(t, p.hazard, p.speed.limitKmh, p.speed.currentKmh)),
        style = t.typography.title.copy(fontSize = 16.sp),
        color = t.colors.onWarning,
        modifier =
            modifier
                .padding(vertical = 4.dp)
                .rotate(TILT)
                .themedSurface(SurfaceRole.Warning, borderColorOverride = t.colors.onWarning)
                .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** The usual trip summary under a strip with the story so far. In a side card there is no room for the strip. */
@Composable
private fun TripPanel(p: TripPanelParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val line = t.spec.words["caption"]
    if (!p.docked || line == null) {
        DefaultTripPanel(p, modifier)
        return
    }
    Column(modifier) {
        Text(
            line,
            style = t.typography.caption.copy(fontSize = 14.sp, fontStyle = FontStyle.Italic),
            color = t.colors.onWarning,
            maxLines = 1,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(t.colors.onWarning)
                    .padding(vertical = t.spec.borderWidth)
                    .background(t.colors.warning)
                    .padding(horizontal = 18.dp, vertical = 5.dp),
        )
        DefaultTripPanel(p, Modifier.fillMaxWidth())
    }
}

/** An inked disc with an arrow and speed lines behind it. */
@Composable
private fun InkVehicle(p: VehicleParams, modifier: Modifier) {
    val map = BrumiTheme.map
    val ink = map.areaOutline ?: map.label
    Canvas(modifier.size(p.size).rotate(p.bearing).semantics { contentDescription = "Jouw positie" }) {
        val r = size.minDimension * 0.34f
        val line = 3.dp.toPx()
        listOf(-0.75f to 0.95f, 0f to 1.2f, 0.75f to 0.95f).forEach { (x, y) ->
            val from = center + Offset(x * r, y * r)
            drawLine(ink, from, from + Offset(0f, r * 0.42f), line, StrokeCap.Round)
        }
        drawCircle(map.vehicle, r)
        drawCircle(ink, r, style = Stroke(line))
        val arrow =
            Path().apply {
                moveTo(center.x, center.y - r * 0.62f)
                lineTo(center.x + r * 0.5f, center.y + r * 0.48f)
                lineTo(center.x, center.y + r * 0.2f)
                lineTo(center.x - r * 0.5f, center.y + r * 0.48f)
                close()
            }
        drawPath(arrow, map.vehicleInner)
        drawPath(arrow, ink, style = Stroke(line / 2, join = StrokeJoin.Round))
    }
}

/** "POW": a starburst in the kind's colour with its icon. */
@Composable
private fun Starburst(p: MapMarkerParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val (fill, glyph) = markerColors(t, p.hazard.type)
    val ink = t.map.areaOutline ?: t.map.label
    Box(modifier.size(42.dp).semantics { contentDescription = p.hazard.label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(42.dp)) {
            val outer = size.minDimension / 2 - 1.5.dp.toPx()
            val star = Path()
            repeat(POINTS * 2) { i ->
                val r = if (i % 2 == 0) outer else outer * 0.74f
                val a = PI * i / POINTS - PI / 2
                val at = center + Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat())
                if (i == 0) star.moveTo(at.x, at.y) else star.lineTo(at.x, at.y)
            }
            star.close()
            drawPath(star, fill)
            drawPath(star, ink, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
        }
        ThemedIcon(p.hazard.type.key, glyph, size = 18.dp)
    }
}

private const val TILT = -2f
private const val POINTS = 11
