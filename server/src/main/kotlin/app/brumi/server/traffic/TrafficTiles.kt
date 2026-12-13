package app.brumi.server.traffic

import org.slf4j.LoggerFactory
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * Valhalla's live traffic file (`traffic.tar`, built with `valhalla_build_extract -t`), written in place.
 * Valhalla maps the same file and reads a speed per directed edge on every route request with
 * `date_time` type 0 ("now"), so a write here counts in the next route.
 *
 * Layout: a tar whose first member `index.bin` lists every tile as (offset of its data: u64, tile id: u32,
 * size: u32); a tile is a 32-byte header (tile id u64, last update u64, edge count u32, version u32, 2 × spare)
 * and then one 64-bit [TrafficSpeed][encode] per directed edge, in edge order.
 */
class TrafficTiles(
    private val path: Path,
) {
    private val log = LoggerFactory.getLogger(TrafficTiles::class.java)
    private var map: MappedByteBuffer? = null
    private var tiles: Map<Long, Pair<Int, Int>> = emptyMap()
    private var identity: Any? = null

    /** Whether the file is there and readable. */
    val open: Boolean get() = map != null

    /**
     * Opens the file, or opens it again when it was replaced (a new build). Returns true when it is new to
     * us: all speeds are then cleared and edge ids learnt before no longer hold.
     */
    @Synchronized
    fun refresh(): Boolean {
        if (!Files.exists(path)) {
            if (map != null) log.info("Traffic file {} is gone", path)
            map = null
            identity = null
            return false
        }
        val attributes = Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes::class.java)
        val id = attributes.fileKey() ?: attributes.creationTime()
        if (map != null && id == identity) return false
        FileChannel.open(path, StandardOpenOption.READ, StandardOpenOption.WRITE).use { channel ->
            val m = channel.map(FileChannel.MapMode.READ_WRITE, 0, channel.size())
            m.order(ByteOrder.LITTLE_ENDIAN)
            tiles = index(m)
            map = m
        }
        identity = id
        clearAll()
        log.info("Traffic file {} opened: {} tiles", path, tiles.size)
        return true
    }

    /** Sets the live speed of one directed edge (a Valhalla GraphId); null makes it unknown again. */
    @Synchronized
    fun set(
        edgeId: Long,
        kmh: Int?,
    ): Boolean {
        val m = map ?: return false
        val (offset, count) = tiles[tileKey(edgeId)] ?: return false
        val index = edgeIndex(edgeId)
        if (index >= count) return false
        m.putLong(offset + HEADER + 8 * index, if (kmh == null) 0L else encode(kmh))
        return true
    }

    @Synchronized
    private fun clearAll() {
        val m = map ?: return
        for ((offset, count) in tiles.values) {
            for (i in 0 until count) m.putLong(offset + HEADER + 8 * i, 0L)
        }
    }

    companion object {
        private const val HEADER = 32
        private const val TAR_BLOCK = 512

        /** Valhalla's `TrafficSpeed`: speeds in steps of 2 km/h (7 bits), 127 = unknown. */
        private const val UNKNOWN = 127L
        private const val WHOLE_EDGE = 255L

        /**
         * One speed for the whole edge: overall speed and the first sub-segment speed set, the other two
         * unknown, both breakpoints at the end (255), congestion of the first part on Valhalla's 1–63 scale.
         * A zero word (as built) means "no live speed".
         */
        fun encode(kmh: Int): Long {
            val speed = (kmh.coerceIn(2, 254) shr 1).toLong()
            val congestion = (63 - kmh.coerceIn(0, 124) / 2).coerceIn(1, 63).toLong()
            return speed or
                (speed shl 7) or
                (UNKNOWN shl 14) or
                (UNKNOWN shl 21) or
                (WHOLE_EDGE shl 28) or
                (WHOLE_EDGE shl 36) or
                (congestion shl 44)
        }

        /** Level (3 bits) and tile (22 bits) of a GraphId, as the index of the traffic file keys them. */
        fun tileKey(edgeId: Long): Long = edgeId and 0x1ffffffL

        fun edgeIndex(edgeId: Long): Int = ((edgeId ushr 25) and 0x1fffffL).toInt()

        /** The tiles listed in `index.bin`: tile key to (data offset, edge count). */
        internal fun index(m: java.nio.ByteBuffer): Map<Long, Pair<Int, Int>> {
            val name = String(ByteArray(9).also { m.get(0, it) }, Charsets.US_ASCII)
            require(name == "index.bin") { "Geen verkeersbestand van Valhalla" }
            val sizeField = String(ByteArray(11).also { m.get(124, it) }, Charsets.US_ASCII).trim('\u0000', ' ')
            val size = sizeField.toInt(8)
            val out = HashMap<Long, Pair<Int, Int>>(size / 16)
            var at = TAR_BLOCK
            while (at < TAR_BLOCK + size) {
                val offset = m.getLong(at)
                val tile = m.getInt(at + 8).toLong() and 0xffffffffL
                val count = m.getInt(offset.toInt() + 16)
                out[tile] = offset.toInt() to count
                at += 16
            }
            return out
        }
    }
}
