package app.brumi.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.SurfaceRole
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams

/** True when the screen is wider than high. Layouts move panels to the side in landscape. */
val BoxWithConstraintsScope.isLandscape: Boolean get() = maxWidth > maxHeight

/** Section heading inside panels and sheets; [large] for the title of a page (the menu, history). */
@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val t = BrumiTheme.current
    // One line: a long word in a wide display font shrinks rather than breaking in the middle.
    var scale by remember(text, t) { mutableFloatStateOf(1f) }
    var fits by remember(text, t) { mutableStateOf(false) }
    val style = if (large) t.typography.display else t.typography.headline
    Text(
        t.typography.transform(text),
        style = style.copy(fontSize = style.fontSize * scale),
        color = t.colors.onPanel,
        maxLines = 1,
        softWrap = false,
        onTextLayout = {
            if (it.hasVisualOverflow && scale > MIN_TITLE_SCALE) scale *= TITLE_SHRINK else fits = true
        },
        modifier = modifier.drawWithContent { if (fits) drawContent() },
    )
}

private const val MIN_TITLE_SCALE = 0.6f
private const val TITLE_SHRINK = 0.92f

/** A heading for a group of rows. */
@Composable
fun GroupTitle(text: String, modifier: Modifier = Modifier) {
    val t = BrumiTheme.current
    // In the titles' font, a step below the page title, with room above it so each group stands apart.
    Text(
        t.typography.transform(text),
        style = t.typography.headline.copy(fontSize = 19.sp, lineHeight = 24.sp),
        color = t.colors.onPanel,
        modifier = modifier.padding(top = GROUP_SPACE),
    )
}

/** Extra room above a group heading, on top of the spacing between rows. */
private val GROUP_SPACE = 10.dp

/** Explanation under a heading: what the group is for. */
@Composable
fun Explanation(
    text: String,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
) {
    val t = BrumiTheme.current
    Text(
        text,
        style = t.typography.body,
        color = if (muted) t.colors.onPanelMuted else t.colors.onPanel,
        modifier = modifier,
    )
}

/** The back button beside a page title: a little smaller than the other buttons, so the title has room. */
val BACK_BUTTON = 42.dp

/** A row in a list: optional icon, title, subtitle and a value on the right. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: String? = null,
    iconKey: String? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    /** A small icon button at the end of the row, e.g. remove. */
    actionIcon: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val t = BrumiTheme.current
    val role = if (selected) SurfaceRole.Accent else SurfaceRole.PanelAlt
    val ink = if (selected) t.colors.onAccent else t.colors.onPanel
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .themedSurface(role, shape = t.shapes.controlShape, withEffect = false)
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .semantics { this.selected = selected }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        iconKey?.let { ThemedIcon(it, ink, size = 22.dp) }
        Column(Modifier.weight(1f)) {
            Text(title, style = t.typography.title, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let {
                Text(
                    it,
                    style = t.typography.caption,
                    color = ink.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.let { Text(it, style = t.typography.label, color = ink) }
        if (actionIcon != null && onAction != null) {
            ThemedIcon(
                actionIcon,
                ink,
                size = 22.dp,
                contentDescription = actionLabel,
                modifier = Modifier.clickable(role = Role.Button, onClick = onAction).padding(6.dp),
            )
        }
    }
}

/** A number setting with minus and plus, e.g. the speed margin. */
@Composable
fun StepperRow(
    title: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = BrumiTheme.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .themedSurface(SurfaceRole.PanelAlt, shape = t.shapes.controlShape, withEffect = false)
                .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = t.typography.title, color = t.colors.onPanel, modifier = Modifier.weight(1f))
        t.slots.actionButton(ActionButtonParams("−", null, onMinus, contentDescription = "$title lager"), Modifier)
        Text(value, style = t.typography.label, color = t.colors.onPanel)
        t.slots.actionButton(ActionButtonParams("+", null, onPlus, contentDescription = "$title hoger"), Modifier)
    }
}

/** On/off setting as a list row, like the prototype menu. */
@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** A small icon button before the state, e.g. a speaker that plays a sample. */
    actionIcon: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val t = BrumiTheme.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .themedSurface(SurfaceRole.PanelAlt, shape = t.shapes.controlShape, withEffect = false)
                .clickable(role = Role.Switch) { onToggle(!checked) }
                .semantics {
                    role = Role.Switch
                    stateDescription = if (checked) "Aan" else "Uit"
                }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = t.typography.title, color = t.colors.onPanel, modifier = Modifier.weight(1f))
        if (actionIcon != null && onAction != null) {
            ThemedIcon(
                actionIcon,
                t.colors.onPanel,
                size = 22.dp,
                contentDescription = actionLabel,
                modifier = Modifier.clickable(role = Role.Button, onClick = onAction).padding(6.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            t.typography.transform(if (checked) "Aan" else "Uit"),
            style = t.typography.label,
            color = if (checked) t.colors.positiveText else t.colors.onPanel,
        )
    }
}

/** Fills the screen with the theme background; used behind full-screen panels. */
@Composable
fun ThemedBackground(modifier: Modifier = Modifier, content: @Composable BoxWithConstraintsScope.() -> Unit) {
    BoxWithConstraints(modifier.background(BrumiTheme.colors.background), content = content)
}

/** A one-line text entry with its [label] above it. */
@Composable
fun TextInputRow(
    label: String,
    state: androidx.compose.foundation.text.input.TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    capitals: Boolean = false,
    /** A number with decimals, such as a height in meters: the keyboard shows digits. */
    decimal: Boolean = false,
) {
    val t = BrumiTheme.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = t.typography.caption, color = t.colors.onPanel)
        androidx.compose.foundation.text.BasicTextField(
            state = state,
            lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
            textStyle = t.typography.title.copy(color = t.colors.onPanel),
            cursorBrush =
                androidx.compose.ui.graphics
                    .SolidColor(t.colors.accent),
            keyboardOptions =
                androidx.compose.foundation.text.KeyboardOptions(
                    capitalization =
                        if (capitals) {
                            androidx.compose.ui.text.input.KeyboardCapitalization.Characters
                        } else {
                            androidx.compose.ui.text.input.KeyboardCapitalization.Sentences
                        },
                    keyboardType =
                        if (decimal) {
                            androidx.compose.ui.text.input.KeyboardType.Decimal
                        } else {
                            androidx.compose.ui.text.input.KeyboardType.Text
                        },
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .themedSurface(SurfaceRole.PanelAlt, shape = t.shapes.controlShape, withEffect = false)
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            decorator = { inner ->
                androidx.compose.foundation.layout.Box {
                    if (state.text.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, style = t.typography.title, color = t.colors.onPanelMuted)
                    }
                    inner()
                }
            },
        )
    }
}
