package app.brumi.ui.menu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.slots.ActionButtonParams

/** Buttons to pick one of [options]; tapping the chosen one again leaves it open. */
@Composable
internal fun <T> Choices(
    options: List<T>,
    chosen: T?,
    label: (T) -> String,
    icon: (T) -> String?,
    onChoose: (T?) -> Unit,
) {
    val t = BrumiTheme.current
    options.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { o ->
                t.slots.actionButton(
                    ActionButtonParams(
                        label(o),
                        icon(o),
                        { onChoose(if (o == chosen) null else o) },
                        selected = o == chosen,
                    ),
                    Modifier.weight(1f),
                )
            }
            repeat(2 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

/** Square tiles, three to a row, with the icon above the name; [selected] tells which are on. */
@Composable
internal fun <T> TileGrid(
    options: List<T>,
    selected: (T) -> Boolean,
    label: (T) -> String,
    icon: (T) -> String?,
    onTap: (T) -> Unit,
) {
    val t = BrumiTheme.current
    options.chunked(TILES_PER_ROW).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { o ->
                t.slots.actionButton(
                    ActionButtonParams(label(o), icon(o), { onTap(o) }, selected = selected(o), stacked = true),
                    Modifier.weight(1f).aspectRatio(1f),
                )
            }
            repeat(TILES_PER_ROW - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

internal const val TILES_PER_ROW = 3
