package app.brumi.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.ThemedIcon
import kotlin.math.roundToInt

/**
 * A list the driver sorts by dragging each row by its handle; the other rows make room while it moves. Screen
 * readers get "Omhoog" and "Omlaag" instead. [onMove] gets the item and how many places it moved (negative: up).
 * [row] draws one item; `dragging` is true while it is being moved.
 */
@Composable
fun <T> ReorderableRows(
    items: List<T>,
    key: (T) -> String,
    label: (T) -> String,
    onMove: (T, Int) -> Unit,
    row: @Composable RowScope.(item: T, index: Int, dragging: Boolean) -> Unit,
) {
    val t = BrumiTheme.current
    val current by rememberUpdatedState(items)
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val tops = remember { mutableStateMapOf<String, Float>() }

    fun step(list: List<T>) =
        if (list.size > 1) (tops[key(list[1])] ?: 0f) - (tops[key(list[0])] ?: 0f) else 0f

    val step = step(items)
    val from = items.indexOfFirst { key(it) == dragging }
    val target =
        if (from < 0 ||
            step <= 0f
        ) {
            from
        } else {
            (from + (offset / step).roundToInt()).coerceIn(0, items.lastIndex)
        }
    items.forEachIndexed { i, item ->
        val k = key(item)
        val shift =
            when {
                k == dragging -> offset
                from < 0 -> 0f
                i in (from + 1)..target -> -step
                i in target until from -> step
                else -> 0f
            }
        Row(
            Modifier
                .zIndex(if (k == dragging) 1f else 0f)
                .onGloballyPositioned { if (dragging == null) tops[k] = it.positionInParent().y }
                .graphicsLayer { translationY = shift },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            row(item, i, k == dragging)
            if (items.size > 1) {
                Box(
                    Modifier
                        .size(52.dp)
                        .pointerInput(k) {
                            detectDragGestures(
                                onDragStart = {
                                    dragging = k
                                    offset = 0f
                                },
                                onDragEnd = {
                                    val list = current
                                    val start = list.indexOfFirst { key(it) == k }
                                    val gap = step(list)
                                    if (start >= 0 && gap > 0f) {
                                        val end = (start + (offset / gap).roundToInt()).coerceIn(0, list.lastIndex)
                                        if (end != start) onMove(list[start], end - start)
                                    }
                                    dragging = null
                                    offset = 0f
                                },
                                onDragCancel = {
                                    dragging = null
                                    offset = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    offset += amount.y
                                },
                            )
                        }.semantics {
                            contentDescription = "${label(item)} verslepen"
                            customActions =
                                listOfNotNull(
                                    CustomAccessibilityAction("Omhoog") { onMove(item, -1).let { true } }
                                        .takeIf { i > 0 },
                                    CustomAccessibilityAction("Omlaag") { onMove(item, 1).let { true } }
                                        .takeIf { i < items.lastIndex },
                                )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    ThemedIcon("menu", t.colors.onPanel, size = 24.dp)
                }
            }
        }
    }
}
