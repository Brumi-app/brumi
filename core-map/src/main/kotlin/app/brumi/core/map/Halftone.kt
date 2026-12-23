package app.brumi.core.map

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.brumi.core.theme.tokens.MapPalette
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.maplibre.android.maps.Style

/** The printed dots of a comic, as repeating images for the map, for themes that ask for them. */
internal object Halftone {
    const val LAND = "brumi-dots-land"
    const val PARK = "brumi-dots-park"
    const val WATER = "brumi-dots-water"

    fun background(image: String): Map<String, JsonElement> = mapOf("background-pattern" to JsonPrimitive(image))

    fun addImages(style: Style, palette: MapPalette, density: Float) {
        val images = HashMap<String, Bitmap>()
        palette.landDots?.let { images[LAND] = tile(it, density) }
        palette.parkDots?.let { images[PARK] = tile(it, density) }
        palette.waterDots?.let { images[WATER] = tile(it, density) }
        if (images.isNotEmpty()) style.addImages(images)
    }

    /** Two dots on the diagonal of a see-through square, which repeat as staggered rows. */
    private fun tile(color: Color, density: Float): Bitmap {
        val px = (TILE_DP * density).toInt()
        val image = ImageBitmap(px, px)
        CanvasDrawScope().draw(
            Density(density),
            LayoutDirection.Ltr,
            Canvas(image),
            Size(px.toFloat(), px.toFloat()),
        ) {
            listOf(0.25f, 0.75f).forEach { drawCircle(color, DOT_DP * density, Offset(px * it, px * it)) }
        }
        return image.asAndroidBitmap().apply { this.density = (density * 160).toInt() }
    }

    private const val TILE_DP = 12f
    private const val DOT_DP = 1.7f
}
