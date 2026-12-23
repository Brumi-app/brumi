package app.brumi.core.theme.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.currentCompositeKeyHashCode
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.tokens.SurfaceEffect
import app.brumi.core.theme.tokens.Texture

/** Which surface colour a themed container uses. [Highlight] is the second colour, for the main action. */
enum class SurfaceRole { Panel, PanelAlt, Control, Accent, Highlight, Danger, Warning }

/**
 * Applies the theme's surface treatment: effect (shadow, glow, hard offset, inset), background, border and
 * texture, all clipped to [shape]. The only place in the app where panels get their look.
 */
@Composable
fun Modifier.themedSurface(
    role: SurfaceRole = SurfaceRole.Panel,
    shape: Shape = BrumiTheme.shapes.panelShape,
    border: Boolean = true,
    withEffect: Boolean = true,
    color: Color? = null,
    borderColorOverride: Color? = null,
): Modifier {
    val theme = BrumiTheme.current
    val colors = theme.colors
    val bg =
        color ?: when (role) {
            SurfaceRole.Panel -> colors.panel
            SurfaceRole.PanelAlt -> colors.panelAlt
            SurfaceRole.Control -> colors.control
            SurfaceRole.Accent -> colors.accent
            SurfaceRole.Highlight -> colors.highlight
            SurfaceRole.Danger -> colors.danger
            SurfaceRole.Warning -> colors.warning
        }
    val borderColor =
        when (role) {
            SurfaceRole.Accent -> colors.accentBorder
            SurfaceRole.Highlight -> colors.highlightBorder
            SurfaceRole.Danger -> colors.danger
            SurfaceRole.Control -> colors.controlBorder
            SurfaceRole.Warning -> colors.warningBorder
            else -> colors.border
        }
    val borderWidth = theme.spec.borderWidth
    val texture = theme.spec.texture
    val seed = currentCompositeKeyHashCode.hashCode()
    return this
        .then(if (withEffect) Modifier.topping(theme.spec.topping, theme.variant, seed) else Modifier)
        .then(if (withEffect) Modifier.surfaceEffect(theme.spec.effect, shape) else Modifier)
        .clip(shape)
        .background(bg, shape)
        .then(if (texture != null) Modifier.texture(texture) else Modifier)
        .then(
            if (border && borderWidth > 0.dp) {
                Modifier.border(borderWidth, borderColorOverride ?: borderColor, shape)
            } else {
                Modifier
            },
        )
}

/** A padded container with the themed surface. */
@Composable
fun ThemedPanel(
    modifier: Modifier = Modifier,
    role: SurfaceRole = SurfaceRole.Panel,
    shape: Shape = BrumiTheme.shapes.panelShape,
    padding: Dp = 14.dp,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.themedSurface(role = role, shape = shape).padding(padding),
        contentAlignment = contentAlignment,
        content = content,
    )
}

private fun Modifier.surfaceEffect(effect: SurfaceEffect, shape: Shape): Modifier =
    when (effect) {
        SurfaceEffect.None -> this
        is SurfaceEffect.Shadow ->
            shadow(
                effect.elevation,
                shape,
                clip = false,
                ambientColor = effect.color,
                spotColor = effect.color,
            )
        is SurfaceEffect.Glow ->
            shadow(
                effect.radius,
                shape,
                clip = false,
                ambientColor = effect.color,
                spotColor = effect.color,
            )
        is SurfaceEffect.HardOffset ->
            drawBehind {
                val outline = shape.createOutline(size, layoutDirection, this)
                translate(effect.dx.toPx(), effect.dy.toPx()) { drawOutline(outline, effect.color) }
            }
        is SurfaceEffect.Inset ->
            drawWithContent {
                drawContent()
                val w = effect.width.toPx()
                val outline = shape.createOutline(Size(size.width - w, size.height - w), layoutDirection, this)
                translate(w / 2, w / 2) { drawOutline(outline, effect.color, style = Stroke(w)) }
            }
    }

/** Draws the theme texture on top of the background. */
fun Modifier.texture(texture: Texture): Modifier = drawBehind { drawTexture(texture) }

fun DrawScope.drawTexture(texture: Texture) {
    when (texture) {
        is Texture.Scanlines -> {
            val step = texture.spacing.toPx().coerceAtLeast(2f)
            var y = 0f
            while (y < size.height) {
                drawRect(texture.color, topLeft = Offset(0f, y), size = Size(size.width, step / 2))
                y += step
            }
        }
        is Texture.Dots -> {
            val step = texture.spacing.toPx().coerceAtLeast(3f)
            var y = step / 2
            while (y < size.height) {
                var x = step / 2
                while (x < size.width) {
                    drawCircle(texture.color, radius = step / 8, center = Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        is Texture.Checker -> {
            val cell = texture.size.toPx().coerceAtLeast(2f)
            var row = 0
            var y = 0f
            while (y < size.height) {
                var x = if (row % 2 == 0) 0f else cell
                while (x < size.width) {
                    drawRect(texture.color, topLeft = Offset(x, y), size = Size(cell, cell))
                    x += cell * 2
                }
                y += cell
                row++
            }
        }
    }
}
