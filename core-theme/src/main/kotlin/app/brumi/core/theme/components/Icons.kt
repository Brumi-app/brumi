package app.brumi.core.theme.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.brumi.core.model.ReportType
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.icons.Glyph
import app.brumi.core.theme.icons.GlyphPart
import app.brumi.core.theme.tokens.BadgeShape

/** Draws the theme's glyph for [key] in [tint]. Unknown keys draw nothing (and fail the theme tests). */
@Composable
fun ThemedIcon(
    key: String,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    contentDescription: String? = null,
) {
    val glyph = BrumiTheme.current.icons[key]
    val semantics =
        if (contentDescription !=
            null
        ) {
            Modifier.semantics { this.contentDescription = contentDescription }
        } else {
            Modifier
        }
    Canvas(modifier.size(size).then(semantics)) {
        if (glyph != null) drawGlyph(glyph, tint)
    }
}

private fun GlyphPart.style(widthFactor: Float): Stroke =
    Stroke(
        width = strokeWidth * widthFactor,
        cap = cap,
        join = join,
        pathEffect = dash?.let { PathEffect.dashPathEffect(it) },
    )

/** Draws a glyph filling the current draw area. */
fun DrawScope.drawGlyph(glyph: Glyph, tint: Color) {
    when (glyph) {
        is Glyph.Vector -> {
            val factor = minOf(size.width, size.height) / glyph.viewport
            scale(factor, factor, pivot = Offset.Zero) {
                if (glyph.sketch) {
                    // The second, lighter pass of a pencil, slightly beside the first.
                    translate(glyph.viewport * 0.03f, glyph.viewport * 0.022f) {
                        glyph.parts.forEach { part ->
                            if (part.stroke) {
                                drawPath(
                                    part.path,
                                    tint.copy(alpha = tint.alpha * 0.45f),
                                    style = part.style(0.7f),
                                )
                            }
                        }
                    }
                }
                glyph.parts.forEach { part ->
                    drawPath(part.path, tint, style = if (part.stroke) part.style(1f) else Fill)
                }
            }
        }
        is Glyph.Pixels -> {
            if (glyph.width == 0 || glyph.height == 0) return
            val cell = minOf(size.width / glyph.width, size.height / glyph.height)
            val ox = (size.width - cell * glyph.width) / 2
            val oy = (size.height - cell * glyph.height) / 2
            glyph.rows.forEachIndexed { y, row ->
                row.forEachIndexed { x, c ->
                    if (c == '1') drawRect(tint, Offset(ox + x * cell, oy + y * cell), Size(cell + 0.5f, cell + 0.5f))
                }
            }
        }
    }
}

/**
 * The report icon as a badge (circle, square or diamond) in the theme's badge style.
 * Used on map tooltips, warnings and report tiles.
 */
@Composable
fun ReportBadge(type: ReportType, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val theme = BrumiTheme.current
    val variant = theme.variant
    val style = variant.badge
    val reportColor = variant.reportColor(type)
    val fill = style.fill.resolve(reportColor, variant.colors)
    val stroke = style.stroke.resolve(reportColor, variant.colors)
    val glyphColor = style.glyph.resolve(reportColor, variant.colors)
    val glyph = theme.icons[type.key]
    Box(modifier.size(size).semantics { contentDescription = type.label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val sw = style.strokeWidth.toPx()
            val r = this.size.minDimension / 2 - sw / 2
            when (style.shape) {
                BadgeShape.Circle -> {
                    drawCircle(fill, r)
                    if (sw > 0) drawCircle(stroke, r, style = Stroke(sw))
                }
                BadgeShape.Square -> {
                    val tl = Offset(center.x - r, center.y - r)
                    drawRect(fill, tl, Size(r * 2, r * 2))
                    if (sw > 0) drawRect(stroke, tl, Size(r * 2, r * 2), style = Stroke(sw))
                }
                BadgeShape.Diamond ->
                    rotate(45f) {
                        val d = r * 0.74f
                        val tl = Offset(center.x - d, center.y - d)
                        drawRect(fill, tl, Size(d * 2, d * 2))
                        if (sw > 0) drawRect(stroke, tl, Size(d * 2, d * 2), style = Stroke(sw))
                    }
            }
        }
        if (glyph != null) {
            Canvas(Modifier.size(size * style.glyphScale)) { drawGlyph(glyph, glyphColor) }
        }
    }
}
