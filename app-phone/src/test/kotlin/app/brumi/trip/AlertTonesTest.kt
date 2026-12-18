package app.brumi.trip

import app.brumi.core.model.SoundStyle
import app.brumi.core.navigation.AlertSound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AlertTonesTest {
    @Test
    fun `every warning has its own short sound in every style`() {
        SoundStyle.entries.forEach { style ->
            val sounds = AlertSound.entries.map { AlertTones.samples(it, style).toList() }
            assertEquals("$style: all different", sounds.size, sounds.toSet().size)
            AlertSound.entries.forEach {
                assertTrue("$style/$it is short", AlertTones.millis(it, style) in 100..1_200)
                assertEquals(
                    AlertTones.millis(it, style) * AlertTones.SAMPLE_RATE / 1000,
                    AlertTones.samples(it, style).size.toLong(),
                )
            }
        }
    }

    @Test
    fun `notes come in softly and the sound dies away instead of stopping`() {
        SoundStyle.entries.forEach { style ->
            AlertSound.entries.forEach { sound ->
                val samples = AlertTones.samples(sound, style)
                val peak = samples.maxOf { kotlin.math.abs(it.toInt()) }
                // Loud enough to hear over the road, never clipping.
                val heard = samples.take(AlertTones.SAMPLE_RATE * 4 / 10).map { it / 32768.0 }
                val loudness = kotlin.math.sqrt(heard.sumOf { it * it } / heard.size)
                assertTrue("$style/$sound is loud enough: $loudness", loudness > 0.12)
                assertTrue("$style/$sound does not clip", peak < Short.MAX_VALUE * 0.95)
                // The first millisecond is nearly silent: a swell, not a click.
                val first = samples.take(AlertTones.SAMPLE_RATE / 1000).maxOf { kotlin.math.abs(it.toInt()) }
                assertTrue("$style/$sound starts softly", first < peak / 20)
                // The last sample is silent, the last 10 ms quiet.
                assertEquals(0, samples.last().toInt())
                val end = samples.takeLast(AlertTones.SAMPLE_RATE / 100).maxOf { kotlin.math.abs(it.toInt()) }
                assertTrue("$style/$sound ends softly", end < peak / 10)
            }
        }
    }

    @Test
    fun `every style sounds different`() {
        val cameras = SoundStyle.entries.map { AlertTones.samples(AlertSound.CAMERA, it).toList() }
        assertEquals(cameras.size, cameras.toSet().size)
    }

    /** With BRUMI_TONES_OUT set: writes every sound as a WAV file there, to listen to them. */
    @Test
    fun `write the sounds to listen to`() {
        val dir = System.getenv("BRUMI_TONES_OUT")?.let(::File) ?: return
        dir.mkdirs()
        SoundStyle.entries.forEach { style ->
            AlertSound.entries.forEach { sound ->
                val samples = AlertTones.samples(sound, style)
                val data = ByteArray(samples.size * 2)
                samples.forEachIndexed { i, v ->
                    data[2 * i] = (v.toInt() and 0xFF).toByte()
                    data[2 * i + 1] = (v.toInt() shr 8 and 0xFF).toByte()
                }
                val header =
                    ByteBuffer
                        .allocate(44)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .put("RIFF".toByteArray())
                        .putInt(36 + data.size)
                        .put("WAVEfmt ".toByteArray())
                        .putInt(16)
                        .putShort(1)
                        .putShort(1)
                        .putInt(AlertTones.SAMPLE_RATE)
                        .putInt(AlertTones.SAMPLE_RATE * 2)
                        .putShort(2)
                        .putShort(16)
                        .put("data".toByteArray())
                        .putInt(data.size)
                        .array()
                File(dir, "${style.key}-${sound.name.lowercase()}.wav").writeBytes(header + data)
            }
        }
    }
}
