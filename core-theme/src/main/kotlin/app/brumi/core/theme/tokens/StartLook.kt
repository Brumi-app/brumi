package app.brumi.core.theme.tokens

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** What is drawn behind the logo on the start screen. The keys are those of `pattern` in the theme's "appIcon". */
enum class StartPattern {
    HALFTONE,
    STUDS,
    STRIPES,
    SCANLINES,
    GRID,
    CHECKER,
    WEAVE,
    RAYS,
    RINGS,
    SNOW,
    STARS,
    FLOWERS,
    LEAVES,
    WAVES,
    HILLS,
    FOLDS,
    SHAPES,
    TRACK,
    DRIPS,
    FRAME,
    GEARS,
    ;

    companion object {
        fun fromKey(key: String): StartPattern? = entries.firstOrNull { it.name.equals(key, ignoreCase = true) }
    }
}

/** The start screen of a theme, in the style of its app icon: [colors] from top to bottom and a [pattern] on them. */
@Immutable
data class StartLook(
    val colors: List<Color>,
    val pattern: StartPattern? = null,
    val patternColor: Color = Color.Transparent,
) {
    /**
     * The one colour behind the logo. Android's own start window can only show a single colour; the screen starts in
     * it and then blends in the rest, so the one flows into the other. Also in `tools/app-icons.py`.
     */
    val middle: Color =
        (colors.size - 1).let {
            val a = colors[it / 2]
            val b = colors[(it + 1) / 2]
            Color((a.red + b.red) / 2, (a.green + b.green) / 2, (a.blue + b.blue) / 2)
        }

    /** Whether the top of the screen, under the status bar, is dark. */
    val isDark: Boolean = colors.first().luminance() < 0.35f

    companion object {
        /** Brumi's own purple. */
        val Brand = StartLook(listOf(Color(0xFF5B3DF5)))
    }
}
