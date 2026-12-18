package app.brumi.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.brumi.core.model.ReportType
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.Text
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.core.theme.slots.ReportTileParams
import app.brumi.ui.components.SectionTitle
import kotlinx.coroutines.delay

/** What the report sheet does after a tile was tapped. */
data class ReportDoneActions(
    val onSubtype: (String) -> Unit = {},
    val onUndo: () -> Unit = {},
    val onDone: () -> Unit = {},
)

/**
 * The report screen: large tiles in the theme's icons, one tap is enough. [types] is already filtered by
 * the country rules (no enforcement reports in Germany). After the tap the report is sent and [done] shows
 * the subtypes, undo and a countdown, as in the prototype. The sheet closes by itself: 10 seconds without a
 * tap, or 6 seconds after the last choice.
 */
@Composable
fun ReportSheet(
    onReport: (ReportType) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    types: List<ReportType> = ReportType.reportable,
    done: ReportDone? = null,
    doneActions: ReportDoneActions = ReportDoneActions(),
    /** Off in screenshot tests, so the countdown does not run. */
    autoClose: Boolean = true,
) {
    val t = BrumiTheme.current
    val close by rememberUpdatedState(onClose)
    if (done == null && autoClose) {
        LaunchedEffect(Unit) {
            delay(IDLE_CLOSE_MS)
            close()
        }
    }
    Column(
        modifier
            .themedSurface()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (done != null) {
            ReportDonePanel(done, doneActions, autoClose)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Melden", Modifier.weight(1f))
            t.slots.actionButton(ActionButtonParams("Sluiten", null, onClose), Modifier)
        }
        types.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { type ->
                    t.slots.reportTile(ReportTileParams(type) { onReport(type) }, Modifier.weight(1f))
                }
                if (pair.size == 1) Row(Modifier.weight(1f)) {}
            }
        }
    }
}

@Composable
private fun ReportDonePanel(done: ReportDone, actions: ReportDoneActions, autoClose: Boolean) {
    val t = BrumiTheme.current
    val finish by rememberUpdatedState(actions.onDone)
    val left = remember { Animatable(1f) }
    // Every choice starts the countdown again.
    LaunchedEffect(done.subtype, autoClose) {
        if (!autoClose) return@LaunchedEffect
        left.snapTo(1f)
        left.animateTo(0f, tween(DONE_CLOSE_MS, easing = LinearEasing))
        finish()
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        t.slots.reportTile(ReportTileParams(done.type) {}, Modifier.weight(1f))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                t.typography.transform("${done.type.label} gemeld"),
                style = t.typography.title,
                color = t.colors.onPanel,
            )
            Text(
                t.typography.transform("Hier · jouw rijrichting"),
                style = t.typography.caption,
                color = t.colors.onPanelMuted,
            )
        }
    }
    if (done.type.subtypes.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            done.type.subtypes.forEach { sub ->
                t.slots.actionButton(
                    ActionButtonParams(sub, null, { actions.onSubtype(sub) }, selected = sub == done.subtype),
                    Modifier,
                )
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        t.slots.actionButton(ActionButtonParams("Ongedaan", null, actions.onUndo), Modifier.weight(1f))
        t.slots.actionButton(
            ActionButtonParams("Klaar", null, actions.onDone, emphasis = ButtonEmphasis.Primary),
            Modifier.weight(1f),
        )
    }
    Box(Modifier.fillMaxWidth().height(4.dp).background(t.colors.border, t.shapes.chipShape)) {
        Box(Modifier.fillMaxWidth(left.value).height(4.dp).background(t.colors.accent, t.shapes.chipShape))
    }
}

private const val IDLE_CLOSE_MS = 10_000L
private const val DONE_CLOSE_MS = 6_000
