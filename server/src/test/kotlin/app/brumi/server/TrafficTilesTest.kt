package app.brumi.server

import app.brumi.server.traffic.TrafficTiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.CleanupMode
import org.junit.jupiter.api.io.TempDir
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path

class TrafficTilesTest {
    @TempDir(cleanup = CleanupMode.NEVER)
    lateinit var dir: Path

    /** A traffic file as valhalla_build_extract makes it: index.bin, then one tile with [edges] edges. */
    private fun build(
        tileKey: Long,
        edges: Int,
    ): Path {
        val data = 512 * 2
        val bytes = ByteBuffer.allocate(data + 32 + 8 * edges + 512).order(ByteOrder.LITTLE_ENDIAN)
        "index.bin".toByteArray().forEachIndexed { i, b -> bytes.put(i, b) }
        String.format("%011o", 16).toByteArray().forEachIndexed { i, b -> bytes.put(124 + i, b) }
        bytes.putLong(512, data.toLong())
        bytes.putInt(520, tileKey.toInt())
        bytes.putInt(524, 32 + 8 * edges)
        bytes.putLong(data, tileKey)
        bytes.putInt(data + 16, edges)
        bytes.putInt(data + 20, 3)
        val file = dir.resolve("traffic.tar")
        Files.write(file, bytes.array())
        return file
    }

    private fun speedWord(
        file: Path,
        index: Int,
    ) = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN).getLong(512 * 2 + 32 + 8 * index)

    @Test
    fun `speed goes to the edge of its graph id, and back to unknown`() {
        // Level 1, tile 50225, edge 7.
        val tile = 1L or (50_225L shl 3)
        val edge = tile or (7L shl 25)
        val file = build(tile, 10)
        val tiles = TrafficTiles(file)
        assertTrue(tiles.refresh())
        assertFalse(tiles.refresh(), "same file: nothing new")
        assertTrue(tiles.set(edge, 30))
        assertEquals(TrafficTiles.encode(30), speedWord(file, 7))
        assertTrue(tiles.set(edge, null))
        assertEquals(0L, speedWord(file, 7))
        assertFalse(tiles.set(tile or (10L shl 25), 30), "no such edge")
        assertFalse(tiles.set(2L, 30), "no such tile")
    }

    @Test
    fun `encoding as valhalla reads it`() {
        val w = TrafficTiles.encode(30)
        assertEquals(15L, w and 0x7f)
        assertEquals(15L, (w ushr 7) and 0x7f)
        assertEquals(127L, (w ushr 14) and 0x7f)
        assertEquals(255L, (w ushr 28) and 0xff)
        assertTrue(((w ushr 44) and 0x3f) in 1L..63L)
    }
}
