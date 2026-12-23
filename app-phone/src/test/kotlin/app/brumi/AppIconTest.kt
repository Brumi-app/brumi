package app.brumi

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import app.brumi.core.theme.ThemeRegistry
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class)
class AppIconTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val packages = context.packageManager
    private val themes = ThemeRegistry.fromAssets(context, includeInternal = false).themes

    private fun icon(themeId: String) =
        packages
            .getActivityInfo(
                ComponentName(context, AppIcon.entry(themeId)),
                PackageManager.MATCH_DISABLED_COMPONENTS,
            ).iconResource

    @Test
    fun `every theme has its own icon`() {
        val icons = themes.map { icon(it.id) }
        assertEquals(themes.size, icons.toSet().size)
        assertEquals(R.mipmap.ic_launcher, icon(ThemeRegistry.DEFAULT_THEME_ID))
    }

    @Test
    fun `a fresh install shows the default icon only`() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
        val shown = packages.queryIntentActivities(launcher, 0).map { it.activityInfo.name }
        assertEquals(listOf("app.brumi.MainActivity"), shown)
        assertNotEquals("app.brumi.MainActivity", BrumiActivity::class.java.name)
    }

    /** All icons side by side, as a launcher shows them. */
    @Test
    @Config(qualifiers = "w720dp-h800dp-xhdpi")
    fun `icons of all themes`() {
        captureRoboImage("src/test/screenshots/app-iconen.png") {
            Column {
                themes.chunked(COLUMNS).forEach { row ->
                    Row {
                        row.forEach { theme ->
                            val drawable = checkNotNull(context.getDrawable(icon(theme.id)))
                            // The launcher shows the middle 72 of the 108 dp.
                            Image(
                                drawable.toBitmap(ICON_PX, ICON_PX).asImageBitmap(),
                                theme.name,
                                Modifier.padding(8.dp).size(86.dp).clip(RoundedCornerShape(26.dp)),
                            )
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val COLUMNS = 7
        const val ICON_PX = 256
    }
}
