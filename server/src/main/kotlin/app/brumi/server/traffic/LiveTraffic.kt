package app.brumi.server.traffic

import app.brumi.server.RouteLine
import app.brumi.server.Valhalla
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Puts the measured speeds of NDW into Valhalla's live traffic, so routes go around queues and their times
 * include them. Each motorway site covers the road up to the next site downstream ([FlowLinks]); that stretch
 * is matched once to Valhalla's edges. A slow site (below [TrafficService.BUSY_KMH], the same as a jam on the
 * route) gets its speed on those edges; when it is no longer slow the edges go back to "no live speed".
 *
 * The app's route then already holds these queues: [routed] tells the traffic service which jams those are,
 * so the app does not count their delay twice.
 */
class LiveTraffic(
    private val valhalla: Valhalla,
    private val tiles: TrafficTiles,
    private val traffic: TrafficService,
) {
    private val log = LoggerFactory.getLogger(LiveTraffic::class.java)
    private val edges = ConcurrentHashMap<String, LongArray>()
    private val failed = ConcurrentHashMap.newKeySet<String>()

    /** Sites whose speed is in Valhalla now, with the speed written. */
    private val written = ConcurrentHashMap<String, Int>()

    fun routed(site: String): Boolean = written.containsKey(site)

    /** One round: reopen after a rebuild, match a batch of stretches, write the speeds. */
    fun step() {
        if (tiles.refresh()) {
            edges.clear()
            failed.clear()
            written.clear()
        }
        if (!tiles.open) return
        val s = traffic.snapshot
        match(s)
        write(s)
    }

    private fun match(s: TrafficSnapshot) {
        // Slow sites first: they are the ones that change routes.
        val todo =
            s.links.keys
                .asSequence()
                .filter { !edges.containsKey(it) && it !in failed }
                .sortedBy { s.speeds[it] ?: Double.MAX_VALUE }
                .take(BATCH)
                .toList()
        for (id in todo) {
            val from = s.sites[id] ?: continue
            val to = s.links[id]?.let { s.sites[it] } ?: continue
            val found =
                runCatching {
                    val shape = valhalla.route(from.position, to.position, from.heading, to.heading) ?: return@runCatching null
                    val line = RouteLine.decode(shape, 6)
                    val straight = from.position.distanceTo(to.position)
                    if (line.length > straight * DETOUR + DETOUR_SLACK_M) return@runCatching null
                    valhalla.edges(line.points, exact = true)?.map { it.id }?.toLongArray()
                }.getOrNull()
            if (found == null || found.isEmpty()) failed += id else edges[id] = found
        }
    }

    private fun write(s: TrafficSnapshot) {
        for ((id, ids) in edges) {
            val speed = s.speeds[id]
            val slow = speed != null && speed < TrafficService.BUSY_KMH
            if (slow) {
                val kmh = speed!!.toInt().coerceAtLeast(MIN_KMH)
                if (written[id] != kmh) {
                    ids.forEach { tiles.set(it, kmh) }
                    written[id] = kmh
                }
            } else if (written.remove(id) != null) {
                ids.forEach { tiles.set(it, null) }
            }
        }
    }

    fun start(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            var rounds = 0
            while (isActive) {
                runCatching { step() }.onFailure { log.warn("Live traffic for routing failed", it) }
                if (++rounds % LOG_EVERY == 0 && tiles.open) {
                    log.info("Live traffic: {} stretches matched, {} slow in routing", edges.size, written.size)
                }
                delay(STEP_MS)
            }
        }
    }

    private companion object {
        const val BATCH = 400
        const val STEP_MS = 30_000L
        const val LOG_EVERY = 20
        const val DETOUR = 1.6
        const val DETOUR_SLACK_M = 300.0

        /** A standing queue still moves now and then; 0 would mean "closed" to Valhalla. */
        const val MIN_KMH = 5
    }
}
