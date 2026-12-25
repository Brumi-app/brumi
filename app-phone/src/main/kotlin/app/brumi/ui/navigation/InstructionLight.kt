package app.brumi.ui.navigation

import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import kotlin.math.sqrt

/**
 * Makes the screen somewhat brighter while [on], and gives it back to Android afterwards. Only for this window: the
 * phone's own brightness setting stays as it is, and another app in front is not affected.
 */
@Composable
internal fun InstructionLight(on: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, on) {
        val now = Settings.System.getInt(window.context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
        val wanted = if (on && now >= 0) brighter(now / 255f) else null
        // Android fades to the new brightness by itself.
        if (wanted != null) window.light(wanted)
        onDispose { if (wanted != null) window.light(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
    }
}

private fun android.view.Window.light(value: Float) {
    attributes = attributes.apply { screenBrightness = value }
}

/**
 * One clear step up from [now] (0 to 1), as the eye sees it: small in the dark, so it never dazzles. Null when the
 * screen is already bright: a fixed value could then even be darker than what Android gives in full sun.
 */
internal fun brighter(now: Float): Float? {
    if (now >= BRIGHT) return null
    val seen = sqrt(now.coerceAtLeast(0f)) + STEP
    return (seen * seen).coerceAtMost(1f)
}

private const val BRIGHT = 0.8f
private const val STEP = 0.2f
