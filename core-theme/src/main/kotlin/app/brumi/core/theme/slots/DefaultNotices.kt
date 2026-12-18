package app.brumi.core.theme.slots

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brumi.core.model.Format
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.ReportBadge
import app.brumi.core.theme.components.SurfaceRole
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.tokens.ReportTileStyle

/** Pill under the banner: report icon and "Flitser over 400 m". */
@Composable
internal fun DefaultHazardNotice(p: HazardNoticeParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Row(
        modifier
            .themedSurface(SurfaceRole.Warning, shape = t.shapes.chipShape, withEffect = false)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ThemedIcon(p.hazard.type.key, t.colors.onWarning, size = 18.dp)
        Text(
            t.typography.transform(SlotText.hazard(t, p.hazard, p.speed.limitKmh, p.speed.currentKmh)),
            style = t.typography.label.copy(fontSize = 14.sp),
            color = t.colors.onWarning,
        )
    }
}

/** A chip with icon, label and distance, and a line down to the point on the road. */
@Composable
internal fun DefaultReportTooltip(p: ReportTooltipParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier
                .themedSurface(SurfaceRole.Warning, shape = t.shapes.chipShape, withEffect = false)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ThemedIcon(p.hazard.type.key, t.colors.onWarning, size = 16.dp)
            Text(
                t.typography.transform("${p.hazard.label} · ${Format.distance(p.hazard.distanceMeters)}"),
                style = t.typography.label.copy(fontSize = 13.sp),
                color = t.colors.onWarning,
                maxLines = 1,
            )
        }
        Box(Modifier.width(2.dp).height(TOOLTIP_STEM).background(t.map.hazard))
    }
}

internal val TOOLTIP_STEM = 34.dp

/**
 * Average speed check, as in the prototype: icon, "Trajectcontrole · 4,2 km", the running average against the
 * maximum and the distance left, with a progress bar. Over the limit the average turns to the danger colour.
 */
@Composable
internal fun DefaultSectionCheck(p: SectionCheckParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val c = p.check
    Column(
        modifier.themedSurface().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemedIcon("traject", t.colors.onPanel, size = 24.dp)
            Column {
                Text(
                    t.typography.transform(SlotText.sectionTitle(c)),
                    style = t.typography.label,
                    color = t.colors.onPanel,
                )
                // One text with coloured parts, so wide theme fonts simply wrap.
                Text(
                    buildAnnotatedString {
                        c.averageKmh?.let {
                            withStyle(
                                SpanStyle(
                                    color = if (c.tooFast) t.colors.danger else t.colors.onPanel,
                                    fontWeight = t.typography.label.fontWeight,
                                ),
                            ) { append(t.typography.transform("Gemiddeld $it km/u")) }
                        }
                        append(t.typography.transform(SlotText.sectionRest(c)))
                    },
                    style = t.typography.caption,
                    color = t.colors.onPanelMuted,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(6.dp).background(t.colors.border, t.shapes.chipShape)) {
            Box(
                Modifier
                    .fillMaxWidth(c.progress)
                    .height(6.dp)
                    .background(if (c.tooFast) t.colors.danger else t.colors.accent, t.shapes.chipShape),
            )
        }
    }
}

@Composable
internal fun DefaultRerouteAdvice(p: RerouteAdviceParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Column(modifier.themedSurface().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            t.typography.transform("${p.offer.savedMinutes} min sneller via ${p.offer.viaRoad}"),
            style = t.typography.title,
            color = t.colors.onPanel,
        )
        Text(t.typography.transform(p.offer.reason), style = t.typography.caption, color = t.colors.onPanelMuted)
        // Side by side when both fit; in a narrow card (wide pixel fonts, large system text) one above the other,
        // so "Blijven" never breaks into "Blijve / n".
        BoxWithConstraints {
            if (maxWidth >= REROUTE_SIDE_BY_SIDE * LocalDensity.current.fontScale) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    t.slots.actionButton(ActionButtonParams("Blijven", null, p.onDismiss), Modifier.weight(1f))
                    t.slots.actionButton(
                        ActionButtonParams("Kies route", null, p.onAccept, ButtonEmphasis.Primary),
                        Modifier.weight(1f),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    t.slots.actionButton(
                        ActionButtonParams("Kies route", null, p.onAccept, ButtonEmphasis.Primary),
                        Modifier.fillMaxWidth(),
                    )
                    t.slots.actionButton(ActionButtonParams("Blijven", null, p.onDismiss), Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
internal fun DefaultToast(p: ToastParams, modifier: Modifier) {
    val t = BrumiTheme.current
    Row(
        modifier.themedSurface().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            t.typography.transform(p.message.text),
            style = t.typography.label,
            color = t.colors.onPanel,
            modifier = Modifier.weight(1f, fill = false),
        )
        val secondary = p.message.secondaryLabel
        if (secondary != null && p.onSecondary != null) {
            Text(
                t.typography.transform(secondary),
                style = t.typography.label.copy(textDecoration = TextDecoration.Underline),
                color = t.colors.onPanel,
                modifier =
                    Modifier
                        .clickable(
                            role = Role.Button,
                            onClick = p.onSecondary,
                        ).padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
            )
        }
        val undo = p.message.undoLabel
        if (undo != null && p.onUndo != null) {
            Text(
                t.typography.transform(undo),
                style = t.typography.label.copy(textDecoration = TextDecoration.Underline),
                color = t.colors.onPanel,
                modifier =
                    Modifier
                        .clickable(
                            role = Role.Button,
                            onClick = p.onUndo,
                        ).padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
internal fun DefaultActionButton(p: ActionButtonParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val role =
        when {
            p.selected -> SurfaceRole.Accent
            p.emphasis == ButtonEmphasis.Primary -> SurfaceRole.Highlight
            p.emphasis == ButtonEmphasis.Danger -> SurfaceRole.Danger
            else -> SurfaceRole.Control
        }
    val ink =
        when (role) {
            SurfaceRole.Accent -> t.colors.onAccent
            SurfaceRole.Highlight -> t.colors.onHighlight
            SurfaceRole.Danger -> t.colors.onDanger
            else -> t.colors.onPanel
        }
    val a11y = Modifier.semantics { p.contentDescription?.let { contentDescription = it } }
    if (p.label == null) {
        Box(
            modifier
                .size(52.dp)
                .themedSurface(role, shape = t.shapes.controlShape)
                .clickable(role = Role.Button, onClick = p.onClick)
                .then(a11y),
            contentAlignment = Alignment.Center,
        ) {
            p.iconKey?.let { ThemedIcon(it, p.iconTint ?: ink, size = 24.dp) }
        }
    } else if (p.stacked) {
        Column(
            modifier
                .heightIn(min = 88.dp)
                .themedSurface(role, shape = t.shapes.controlShape, withEffect = false)
                .clickable(role = Role.Button, onClick = p.onClick)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            p.iconKey?.let { ThemedIcon(it, p.iconTint ?: ink, size = 32.dp) }
            Text(
                t.typography.transform(p.label),
                style = t.typography.label.copy(fontSize = 15.sp),
                color = ink,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    } else {
        Row(
            modifier
                .heightIn(min = 48.dp)
                .themedSurface(
                    role,
                    shape = if (p.prominent) t.shapes.chipShape else t.shapes.controlShape,
                    withEffect = false,
                ).clickable(role = Role.Button, onClick = p.onClick)
                .padding(horizontal = 22.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            p.iconKey?.let { ThemedIcon(it, p.iconTint ?: ink, size = 22.dp) }
            Text(
                t.typography.transform(p.label),
                style = t.typography.label.copy(fontSize = 16.sp),
                color = ink,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun DefaultReportTile(p: ReportTileParams, modifier: Modifier) {
    val t = BrumiTheme.current
    val variant = t.variant
    val style: ReportTileStyle = variant.reportTile
    val reportColor = variant.reportColor(p.type)
    val bg = style.background.resolve(reportColor, variant.colors)
    val ink = style.content.resolve(reportColor, variant.colors)
    val borderColor = style.border.resolve(reportColor, variant.colors)
    Row(
        modifier
            .heightIn(min = 84.dp)
            .themedSurface(shape = t.shapes.controlShape, border = false, withEffect = false, color = bg)
            .border(t.spec.borderWidth.coerceAtLeast(2.dp), borderColor, t.shapes.controlShape)
            .clickable(role = Role.Button, onClick = p.onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ReportBadge(p.type, size = 46.dp)
        Text(
            t.typography.transform(p.type.label),
            style = t.typography.title.copy(fontFamily = t.typography.display.fontFamily),
            color = ink,
        )
    }
}

// ---------------------------------------------------------------------------------------------------------
// Map: vehicle and hazard marker
// ---------------------------------------------------------------------------------------------------------

/** The reroute card puts its two buttons side by side from this width (at normal text size). */
internal val REROUTE_SIDE_BY_SIDE = 280.dp
