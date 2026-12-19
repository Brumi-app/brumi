package app.brumi.core.theme.icons

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.PathParser

/** One drawable part of a vector glyph: a path that is filled or stroked in the tint colour. */
@Immutable
class GlyphPart(
    val pathData: String,
    val stroke: Boolean,
    val strokeWidth: Float,
    val cap: StrokeCap,
    val join: StrokeJoin,
    /** Dash and gap lengths in viewport units (stitches); null draws a solid line. */
    val dash: FloatArray? = null,
) {
    val path: Path by lazy { PathParser().parsePathString(pathData).toPath() }
}

/** A monochrome icon. Either vector parts on a square viewport, or a pixel bitmap (rows of '0' and '1'). */
@Immutable
sealed interface Glyph {
    /** [sketch]: every line drawn twice, a little apart, like a pencil going over it again. */
    data class Vector(val viewport: Float, val parts: List<GlyphPart>, val sketch: Boolean = false) : Glyph

    data class Pixels(val rows: List<String>) : Glyph {
        val width: Int = rows.maxOfOrNull { it.length } ?: 0
        val height: Int = rows.size
    }
}

/** Named set of glyphs. Icon keys are stable strings such as `flitser`, `right`, `menu`. */
@Immutable
data class IconSet(val id: String, val glyphs: Map<String, Glyph>)

/**
 * Icon lookup for a theme: the theme's own sets first, then the fallbacks, ending with the classic set.
 * A theme only has to provide the icons it changes.
 */
@Immutable
class ThemeIcons(private val sets: List<IconSet>) {
    operator fun get(key: String): Glyph? = sets.firstNotNullOfOrNull { it.glyphs[key] }

    fun has(key: String): Boolean = get(key) != null

    val setIds: List<String> get() = sets.map { it.id }

    /** Every icon key any of the sets knows. */
    val keys: Set<String> get() = sets.flatMap { it.glyphs.keys }.toSet()
}
