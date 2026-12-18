package app.brumi.core.theme

import android.content.Context
import app.brumi.core.theme.packages.ThemeFileSource
import app.brumi.core.theme.packages.ThemePackageLoader

/**
 * All available themes, by id. Loaded once from the theme packages in assets.
 * Internal themes are only listed when [includeInternal] is set (debug builds).
 */
class ThemeRegistry(source: ThemeFileSource, private val includeInternal: Boolean) {
    private val all: List<ThemeSpec> = ThemePackageLoader(source).loadAll()
    private val byId = all.associateBy { it.id }

    /** Themes the user can choose, in catalogue order. */
    val themes: List<ThemeSpec> = all.filter { includeInternal || !it.internal }

    val default: ThemeSpec get() = byId.getValue(DEFAULT_THEME_ID)

    /** The theme with [id], or the default theme when it does not exist or is not available. */
    operator fun get(id: String?): ThemeSpec {
        val wanted = RENAMED[id] ?: id
        return themes.firstOrNull { it.id == wanted } ?: default
    }

    companion object {
        const val DEFAULT_THEME_ID = "brumi"

        /** Old theme ids, kept for a choice saved before they were merged ("klassiek-donker" is now Brumi at night). */
        private val RENAMED =
            mapOf(
                "klassiek-licht" to "brumi",
                "klassiek-donker" to "brumi",
                "klassiek-nacht" to "brumi-nacht",
                "satelliet" to "brumi",
                // Neon-glasbuizen made way for Retro-pc.
                "neonbuizen" to "retro-pc",
            )
        const val ASSET_ROOT = "brumi-themes"

        fun fromAssets(context: Context, includeInternal: Boolean): ThemeRegistry {
            val assets = context.applicationContext.assets
            return ThemeRegistry(
                source = { path -> assets.open("$ASSET_ROOT/$path").bufferedReader().use { it.readText() } },
                includeInternal = includeInternal,
            )
        }
    }
}
