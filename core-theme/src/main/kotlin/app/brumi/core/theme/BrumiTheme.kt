package app.brumi.core.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import app.brumi.core.theme.components.PressRipple
import app.brumi.core.theme.icons.ThemeIcons
import app.brumi.core.theme.slots.ThemeSlots
import app.brumi.core.theme.tokens.MapPalette
import app.brumi.core.theme.tokens.ThemeColors
import app.brumi.core.theme.tokens.ThemeShapes
import app.brumi.core.theme.tokens.ThemeTypography
import app.brumi.core.theme.tokens.ThemeVariant

/** A [ThemeSpec] with the day or night variant chosen: what components actually draw with. */
@Immutable
class ResolvedTheme(val spec: ThemeSpec, val isNight: Boolean) {
    val variant: ThemeVariant = spec.variant(isNight)
    val colors: ThemeColors get() = variant.colors
    val map: MapPalette get() = variant.map
    val shapes: ThemeShapes get() = spec.shapes
    val icons: ThemeIcons get() = spec.icons
    val slots: ThemeSlots get() = spec.slots
    val typography: ThemeTypography = ThemeTypography.from(spec.fonts)
}

val LocalBrumiTheme =
    staticCompositionLocalOf<ResolvedTheme> {
        error("No BrumiTheme provided. Wrap the UI in BrumiTheme(spec, isNight) { ... }.")
    }

/**
 * Provides the theme to everything inside [content], with the ink of a tap and the colour of selected text in the
 * theme's accent.
 */
@Composable
fun BrumiTheme(spec: ThemeSpec, isNight: Boolean, content: @Composable () -> Unit) {
    val resolved = remember(spec, isNight) { ResolvedTheme(spec, isNight) }
    val selection =
        remember(resolved) {
            val accent = resolved.colors.accent
            TextSelectionColors(handleColor = accent, backgroundColor = accent.copy(alpha = SELECTION_ALPHA))
        }
    CompositionLocalProvider(
        LocalBrumiTheme provides resolved,
        LocalIndication provides PressRipple,
        LocalTextSelectionColors provides selection,
        content = content,
    )
}

private const val SELECTION_ALPHA = 0.4f

/** Shorthand accessors: `BrumiTheme.colors.accent`, `BrumiTheme.slots.toast(...)`. */
object BrumiTheme {
    val current: ResolvedTheme
        @Composable @ReadOnlyComposable
        get() = LocalBrumiTheme.current
    val colors: ThemeColors
        @Composable @ReadOnlyComposable
        get() = LocalBrumiTheme.current.colors
    val map: MapPalette
        @Composable @ReadOnlyComposable
        get() = LocalBrumiTheme.current.map
    val shapes: ThemeShapes
        @Composable @ReadOnlyComposable
        get() = LocalBrumiTheme.current.shapes
    val typography: ThemeTypography
        @Composable @ReadOnlyComposable
        get() = LocalBrumiTheme.current.typography
    val slots: ThemeSlots
        @Composable @ReadOnlyComposable
        get() = LocalBrumiTheme.current.slots
}
