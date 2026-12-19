package app.brumi.core.theme.tokens

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.brumi.core.theme.R

/**
 * Fonts available to theme packages, by key. All bundled fonts are open-licence Google Fonts; their licence
 * texts are in assets/licenses/fonts.
 */
object FontLibrary {
    private val weights = listOf(400, 500, 600, 700, 800, 900)

    /** A variable font file, instantiated at the usual weights. */
    private fun variable(res: Int, min: Int = 400, max: Int = 900): FontFamily =
        FontFamily(
            weights.map { w ->
                val clamped = w.coerceIn(min, max)
                Font(
                    res,
                    FontWeight(w),
                    variationSettings = FontVariation.Settings(FontVariation.weight(clamped)),
                )
            },
        )

    /** A font with one weight; bold text uses it as drawn. */
    private fun single(res: Int): FontFamily = FontFamily(Font(res, FontWeight.Normal))

    private val families: Map<String, FontFamily> by lazy {
        mapOf(
            // Brumi's own type, as on the website: Unbounded for headings and distances, Figtree for the rest.
            "figtree" to variable(R.font.figtree, min = 300),
            "unbounded" to variable(R.font.unbounded, min = 200),
            "pixelify" to variable(R.font.pixelify_sans, max = 700),
            "silkscreen" to
                FontFamily(
                    Font(R.font.silkscreen_regular, FontWeight.Normal),
                    Font(R.font.silkscreen_bold, FontWeight.Bold),
                ),
            "courier-prime" to
                FontFamily(
                    Font(R.font.courier_prime_regular, FontWeight.Normal),
                    Font(R.font.courier_prime_bold, FontWeight.Bold),
                ),
            "vt323" to FontFamily(Font(R.font.vt323, FontWeight.Normal)),
            "cinzel" to variable(R.font.cinzel),
            "special-elite" to FontFamily(Font(R.font.special_elite, FontWeight.Normal)),
            "orbitron" to variable(R.font.orbitron),
            "rajdhani" to
                FontFamily(
                    Font(R.font.rajdhani_medium, FontWeight.Medium),
                    Font(R.font.rajdhani_bold, FontWeight.Bold),
                ),
            // Fonts of the other themes (prototype). Every font file is cut down to Latin letters, punctuation, arrows and
            // symbols (fontTools subset, no hinting): see docs/ontwikkelplan.md, "Lettertypen".
            "bitter" to variable(R.font.bitter),
            "bungee" to single(R.font.bungee),
            "caveat" to variable(R.font.caveat, max = 700),
            "chewy" to single(R.font.chewy),
            "creepster" to single(R.font.creepster),
            "dotgothic" to single(R.font.dotgothic16),
            "fraunces" to variable(R.font.fraunces),
            "fredoka" to variable(R.font.fredoka, max = 700),
            "italiana" to single(R.font.italiana),
            "jost" to variable(R.font.jost),
            "kalam" to
                FontFamily(
                    Font(R.font.kalam_regular, FontWeight.Normal),
                    Font(R.font.kalam_bold, FontWeight.Bold),
                ),
            "limelight" to single(R.font.limelight),
            "literata" to variable(R.font.literata),
            "lobster" to single(R.font.lobster),
            "nunito" to variable(R.font.nunito),
            "oswald" to variable(R.font.oswald, max = 700),
            "outfit" to variable(R.font.outfit),
            "pacifico" to single(R.font.pacifico),
            "quicksand" to variable(R.font.quicksand, max = 700),
            "righteous" to single(R.font.righteous),
            "rubik" to variable(R.font.rubik),
            "sancreek" to single(R.font.sancreek),
            "sniglet" to
                FontFamily(
                    Font(R.font.sniglet_regular, FontWeight.Normal),
                    Font(R.font.sniglet_extrabold, FontWeight.ExtraBold),
                ),
            "luckiest-guy" to single(R.font.luckiest_guy),
            "lilita-one" to single(R.font.lilita_one),
            "comic-neue" to
                FontFamily(
                    Font(R.font.comic_neue_regular, FontWeight.Normal),
                    Font(R.font.comic_neue_bold, FontWeight.Bold),
                ),
            "bangers" to single(R.font.bangers),
            "archivo-black" to single(R.font.archivo_black),
            "baloo" to variable(R.font.baloo2, max = 800),
            "cabin-sketch" to
                FontFamily(
                    Font(R.font.cabin_sketch_regular, FontWeight.Normal),
                    Font(R.font.cabin_sketch_bold, FontWeight.Bold),
                ),
            "cormorant" to variable(R.font.cormorant_garamond, max = 700),
            "dm-sans" to variable(R.font.dm_sans),
            "dm-serif" to single(R.font.dm_serif_display),
            "gochi-hand" to single(R.font.gochi_hand),
            "im-fell" to single(R.font.im_fell_english),
            "im-fell-sc" to single(R.font.im_fell_english_sc),
            "josefin" to variable(R.font.josefin_sans, max = 700),
            "patrick-hand" to single(R.font.patrick_hand),
            "permanent-marker" to single(R.font.permanent_marker),
            "playfair" to variable(R.font.playfair_display),
            "roboto-slab" to variable(R.font.roboto_slab),
            "space-grotesk" to variable(R.font.space_grotesk, max = 700),
            "space-mono" to
                FontFamily(
                    Font(R.font.space_mono_regular, FontWeight.Normal),
                    Font(R.font.space_mono_bold, FontWeight.Bold),
                ),
            "sans" to FontFamily.SansSerif,
            "serif" to FontFamily.Serif,
            "mono" to FontFamily.Monospace,
        )
    }

    val keys: Set<String> get() = families.keys

    fun family(key: String): FontFamily = families[key] ?: FontFamily.Default
}

/** Font choice of a theme. Sizes are fixed by the engine for legibility while driving. */
@Immutable
data class ThemeFonts(
    /** Distances, headings. */
    val displayKey: String,
    /** Running text, labels. */
    val bodyKey: String,
    /** Speed, minutes, clock times. Defaults to the display font. */
    val numberKey: String = displayKey,
    /** Small tags and badges (arcade terminal text, cyberpunk tags). Defaults to the body font. */
    val accentKey: String = bodyKey,
    /** Numbers on road signs (speed limit, matrix signs), which must stay narrow. Defaults to the number font. */
    val signKey: String = numberKey,
    val displayWeight: Int = 800,
    val uppercaseLabels: Boolean = false,
    val letterSpacingEm: Float = 0f,
)

/** Resolved text styles used by all components. */
@Immutable
data class ThemeTypography(
    val fonts: ThemeFonts,
    /** Large numbers: distance in the instruction banner. */
    val display: TextStyle,
    /** Screen and dialog titles. */
    val headline: TextStyle,
    /** Bold numbers such as speed and ETA minutes. */
    val number: TextStyle,
    /** Numbers on road signs. */
    val sign: TextStyle,
    val title: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    /** Tags and terminal-style text. */
    val accent: TextStyle,
) {
    /** Applies the theme's text transform (for example uppercase in pixel themes). */
    fun transform(text: String): String = if (fonts.uppercaseLabels) text.uppercase() else text

    companion object {
        fun from(fonts: ThemeFonts): ThemeTypography {
            val display = FontLibrary.family(fonts.displayKey)
            val body = FontLibrary.family(fonts.bodyKey)
            val number = FontLibrary.family(fonts.numberKey)
            val accent = FontLibrary.family(fonts.accentKey)
            val sign = FontLibrary.family(fonts.signKey)
            val heavy = FontWeight(fonts.displayWeight)
            val spacing: TextUnit = fonts.letterSpacingEm.em

            fun style(family: FontFamily, weight: FontWeight, size: Int, line: Int) =
                TextStyle(
                    fontFamily = family,
                    fontWeight = weight,
                    fontSize = size.sp,
                    lineHeight = line.sp,
                    letterSpacing = spacing,
                )
            return ThemeTypography(
                fonts = fonts,
                display = style(display, heavy, 30, 34),
                headline = style(display, heavy, 22, 26),
                number = style(number, heavy, 24, 26),
                sign = style(sign, heavy, 24, 26),
                title = style(body, FontWeight.Bold, 17, 21),
                body = style(body, FontWeight.Medium, 15, 20),
                label = style(body, FontWeight.Bold, 15, 19),
                caption = style(body, FontWeight.Medium, 13, 17),
                accent = style(accent, FontWeight.Bold, 15, 19),
            )
        }
    }
}
