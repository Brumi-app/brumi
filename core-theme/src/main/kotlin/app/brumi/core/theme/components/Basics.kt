package app.brumi.core.theme.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material.ripple.createRippleModifierNode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The style of text that names none. The same values Material's body text had, so the app looks the same now
 * that it no longer depends on Material: in practice every text names its style from the theme.
 */
val LocalTextStyle =
    staticCompositionLocalOf {
        TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.5.sp, fontWeight = FontWeight.Normal)
    }

/** Text colour where neither the call nor its style names one. */
val LocalContentColor = staticCompositionLocalOf { Color.Black }

/**
 * Text, as Material's `Text` had it: [color] first, then the colour of [style], then [LocalContentColor]. Kept to
 * the parameters the app uses.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val textColor = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    BasicText(
        text,
        modifier,
        style.merge(
            color = textColor,
            fontSize = fontSize,
            fontWeight = fontWeight,
            textAlign = textAlign ?: TextAlign.Unspecified,
            lineHeight = lineHeight,
        ),
        onTextLayout,
        overflow,
        softWrap,
        maxLines,
        minLines,
    )
}

/** [Text] for text with its own styled parts. */
@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    textAlign: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val textColor = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    BasicText(
        text,
        modifier,
        style.merge(color = textColor, textAlign = textAlign ?: TextAlign.Unspecified),
        onTextLayout,
        overflow,
        softWrap,
        maxLines,
        minLines,
    )
}

/**
 * The ink spreading from a tap, as Material drew it: black at a tenth, bounded by the element. Given to every
 * clickable through the theme.
 */
object PressRipple : IndicationNodeFactory {
    private val alpha =
        RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0.1f, hoveredAlpha = 0.08f, pressedAlpha = 0.1f)

    override fun create(interactionSource: InteractionSource): DelegatableNode =
        createRippleModifierNode(interactionSource, true, Dp.Unspecified, { Color.Black }, { alpha })

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = javaClass.hashCode()
}

/**
 * A thin bar in [color] on [trackColor]: filled up to [progress], or, with no progress given, a part that keeps
 * running across it.
 */
@Composable
fun ProgressBar(
    modifier: Modifier = Modifier,
    color: Color,
    trackColor: Color,
    progress: (() -> Float)? = null,
) {
    val running =
        if (progress == null) {
            val transition = rememberInfiniteTransition(label = "progress")
            val at by transition.animateFloat(
                0f,
                1f,
                infiniteRepeatable(tween(RUN_MILLIS, easing = LinearEasing), RepeatMode.Restart),
                label = "run",
            )
            at
        } else {
            null
        }
    Box(modifier.height(BAR_HEIGHT)) {
        Canvas(Modifier.fillMaxWidth().fillMaxHeight()) {
            val y = size.height / 2
            val stroke = size.height
            val line = { from: Float, to: Float, c: Color ->
                if (to > from) {
                    drawLine(c, Offset(from * size.width, y), Offset(to * size.width, y), stroke, StrokeCap.Round)
                }
            }
            line(0f, 1f, trackColor)
            if (running != null) {
                // A part a third as wide as the bar runs from the left edge out past the right one.
                val head = running * (1 + RUN_PART)
                line((head - RUN_PART).coerceIn(0f, 1f), head.coerceIn(0f, 1f), color)
            } else {
                line(0f, progress!!().coerceIn(0f, 1f), color)
            }
        }
    }
}

private val BAR_HEIGHT = 4.dp
private const val RUN_MILLIS = 1_400
private const val RUN_PART = 0.35f
