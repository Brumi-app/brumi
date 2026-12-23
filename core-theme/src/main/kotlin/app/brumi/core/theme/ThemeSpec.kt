package app.brumi.core.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import app.brumi.core.model.SoundStyle
import app.brumi.core.theme.icons.ThemeIcons
import app.brumi.core.theme.slots.ThemeSlots
import app.brumi.core.theme.tokens.MapDecor
import app.brumi.core.theme.tokens.StartLook
import app.brumi.core.theme.tokens.SurfaceEffect
import app.brumi.core.theme.tokens.Texture
import app.brumi.core.theme.tokens.ThemeFonts
import app.brumi.core.theme.tokens.ThemeShapes
import app.brumi.core.theme.tokens.ThemeVariant
import app.brumi.core.theme.tokens.Topping

/**
 * Complete description of a theme, in four layers (see docs/ontwikkelplan.md, "Thema-engine"):
 *
 * 1. Tokens: [fonts], [shapes], [borderWidth], [effect], [texture] and the colours in [day] and [night].
 * 2. Map style: [ThemeVariant.map], [mapDecor] and [ThemeVariant.mapStyleAsset], always for day and night.
 * 3. Assets: [icons], report colours, badges, speed sign and matrix board style.
 * 4. Slots: [slots], replaceable drawing functions for whole components.
 *
 * A theme decides how things look, never when they appear.
 */
@Immutable
data class ThemeSpec(
    val id: String,
    val name: String,
    val group: String,
    /** Internal themes (such as the test theme) are never shipped in release builds. */
    val internal: Boolean,
    val day: ThemeVariant,
    val night: ThemeVariant,
    val fonts: ThemeFonts,
    val shapes: ThemeShapes,
    val borderWidth: Dp,
    val effect: SurfaceEffect,
    val texture: Texture?,
    val icons: ThemeIcons,
    val mapDecor: MapDecor,
    /**
     * Theme wording for a few display words (for example "left" becomes "bakboord" in steampunk).
     * Only words, never what is shown when.
     */
    val words: Map<String, String>,
    val slots: ThemeSlots,
    /** Slot names this theme overrides, for diagnostics and tests. */
    val overriddenSlots: Set<String>,
    /** The instrument the warning sounds are played on. */
    val sound: SoundStyle = SoundStyle.STUDIO,
    val topping: Topping = Topping.None,
    /** The start screen while the app opens; the same by day and by night, like the app icon. */
    val start: StartLook = StartLook.Brand,
) {
    fun variant(night: Boolean): ThemeVariant = if (night) this.night else day

    /** The theme's word for [key], or [default]. */
    fun word(key: String, default: String): String = words[key] ?: default
}

/**
 * The same theme on aerial photos: its roads, labels and route stay, drawn over the photos instead of its own land.
 * The photos are dimmer at night.
 */
fun ThemeSpec.withImagery(): ThemeSpec =
    copy(
        day = day.copy(map = day.map.copy(imagery = true)),
        night =
            night.copy(
                map =
                    night.map.copy(
                        imagery = true,
                        imageryBrightness = minOf(night.map.imageryBrightness, NIGHT_PHOTOS),
                    ),
            ),
    )

private const val NIGHT_PHOTOS = 0.7f

/** The same theme with its buildings in 3D, by day and by night, in the theme's own building colours. */
fun ThemeSpec.with3d(): ThemeSpec =
    copy(
        day = day.copy(map = day.map.copy(buildings3d = true)),
        night = night.copy(map = night.map.copy(buildings3d = true)),
    )
