package app.brumi.ui

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.brumi.R
import app.brumi.core.theme.ThemeRegistry
import app.brumi.ui.start.StartArt
import app.brumi.ui.start.StartArtwork
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class StartScreenTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val themes = ThemeRegistry.fromAssets(context, includeInternal = false).themes

    /** Fails after a change in a theme's "appIcon" without running tools/app-icons.py. */
    @Test
    fun `the start window has the colour the start screen begins with`() {
        assertEquals(themes.size, themes.map { StartArt.of(it.id).window }.toSet().size)
        themes.forEach { theme ->
            val style = context.resources.newTheme().apply { applyStyle(StartArt.of(theme.id).window, true) }
            val values = style.obtainStyledAttributes(intArrayOf(android.R.attr.windowSplashScreenBackground))
            val window = values.getColor(0, 0)
            values.recycle()
            listOf(0, 8, 16).forEach { shift ->
                val a = window shr shift and 0xFF
                val b = theme.start.middle.toArgb() shr shift and 0xFF
                assertEquals("${theme.id} ${Integer.toHexString(window)}", a.toFloat(), b.toFloat(), 2f)
            }
        }
        assertEquals(R.style.Theme_Brumi_Start, StartArt.of(ThemeRegistry.DEFAULT_THEME_ID).window)
    }

    /** The start screens of all themes side by side, at half size. */
    @Test
    @Config(qualifiers = "w1000dp-h1100dp-xhdpi")
    fun `start screens of all themes`() {
        captureRoboImage("src/test/screenshots/opstartschermen.png") {
            CompositionLocalProvider(LocalDensity provides Density(0.5f)) {
                Column {
                    themes.chunked(9).forEach { row ->
                        Row {
                            row.forEach {
                                Box(
                                    Modifier.size(400.dp, 860.dp).clipToBounds(),
                                ) { StartArtwork(it) { 1f } }
                            }
                        }
                    }
                }
            }
        }
    }
}
