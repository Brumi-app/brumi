package app.brumi.server.limits

import app.brumi.server.Overpass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import java.time.Duration

/**
 * One time window of a conditional limit: [kmh] (null: no limit, German "none") on the days in [days]
 * (bit 0 = Monday … bit 6 = Sunday) from minute [from] to minute [to] of the day; a window past midnight
 * has `to < from` and belongs to the day it starts.
 */
@Serializable
data class TimedLimit(val kmh: Int?, val days: Int, val from: Int, val to: Int)

/** Ways that share the same rules. */
@Serializable
data class ConditionalGroup(val rules: List<TimedLimit>, val ways: List<Long>)

@Serializable
data class ConditionalTable(val groups: List<ConditionalGroup>, val updatedAt: Long)

/**
 * Time-dependent speed limits from OSM `maxspeed:conditional` (the Dutch "100, 130 from 19:00 to 06:00",
 * German school and night zones). Routing (Valhalla) only knows the plain `maxspeed`; the app asks Valhalla
 * for the way ids along its route and applies these rules itself. Conditions other than days and times
 * (wet, weight, holidays, months) are left out.
 */
object ConditionalLimits {
    const val QUERY =
        """[out:csv(::id,"maxspeed:conditional";false;"|")][timeout:900];${Overpass.REGION}""" +
            """way["highway"]["maxspeed:conditional"](area.a);out;"""

    private val DAYS = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
    private const val ALL_DAYS = 0b1111111
    private const val DAY = 24 * 60
    private val TIME = Regex("""(\d{1,2}):(\d{2})""")

    /** `id|value` lines from Overpass into groups of ways with the same parsed rules. */
    fun parseCsv(csv: String): List<ConditionalGroup> {
        val byRules = LinkedHashMap<List<TimedLimit>, MutableList<Long>>()
        csv.lineSequence().forEach { line ->
            val id = line.substringBefore('|').trim().toLongOrNull() ?: return@forEach
            val rules = parse(line.substringAfter('|')) ?: return@forEach
            byRules.getOrPut(rules) { mutableListOf() } += id
        }
        return byRules.map { (rules, ways) -> ConditionalGroup(rules, ways) }
    }

    /** "130 @ (19:00-06:00); 80 @ wet" → the time windows that could be read, or null when none. */
    fun parse(value: String): List<TimedLimit>? {
        val rules = mutableListOf<TimedLimit>()
        for (part in splitTopLevel(value)) {
            val at = part.indexOf('@')
            if (at < 0) continue
            val speed = part.substring(0, at).trim().lowercase()
            val kmh =
                when {
                    speed == "none" -> null
                    speed.toIntOrNull() != null -> speed.toInt()
                    else -> continue
                }
            val condition = part.substring(at + 1).trim().removePrefix("(").removeSuffix(")")
            condition.split(';').forEach { spec -> rules += window(spec.trim(), kmh) }
        }
        return rules.takeIf { it.isNotEmpty() }
    }

    /** "Mo-Fr 07:00-09:00,16:00-18:00" → windows; anything else gives none. */
    private fun window(spec: String, kmh: Int?): List<TimedLimit> {
        if (spec.isEmpty()) return emptyList()
        val words = spec.split(' ').filter { it.isNotBlank() }
        val first = words.first()
        val hasDays = first.first().isLetter()
        val days = if (hasDays) days(first) ?: return emptyList() else ALL_DAYS
        val rest = words.drop(if (hasDays) 1 else 0)
        if (rest.size > 1) return emptyList()
        if (rest.isEmpty()) return listOf(TimedLimit(kmh, days, 0, DAY))
        return rest.single().split(',').map { range ->
            val times = range.split('-')
            if (times.size != 2) return emptyList()
            val from = minutes(times[0]) ?: return emptyList()
            val to = minutes(times[1]) ?: return emptyList()
            TimedLimit(kmh, days, from, to)
        }
    }

    private fun minutes(t: String): Int? {
        val m = TIME.matchEntire(t.trim()) ?: return null
        val v = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
        return v.takeIf { it in 0..DAY }
    }

    /** "Mo-Fr", "Sa,Su", "Fr-Mo" → bit mask; null for anything else (PH, months). */
    private fun days(spec: String): Int? {
        var mask = 0
        for (piece in spec.split(',')) {
            val ends = piece.split('-')
            val a = DAYS.indexOf(ends[0])
            val b = DAYS.indexOf(ends.getOrElse(1) { ends[0] })
            if (a < 0 || b < 0 || ends.size > 2) return null
            var d = a
            while (true) {
                mask = mask or (1 shl d)
                if (d == b) break
                d = (d + 1) % 7
            }
        }
        return mask
    }

    /** Splits on `;` outside brackets. */
    private fun splitTopLevel(value: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        val current = StringBuilder()
        for (c in value) {
            when {
                c == '(' -> depth++
                c == ')' -> depth = (depth - 1).coerceAtLeast(0)
            }
            if (c == ';' && depth == 0) {
                parts += current.toString()
                current.clear()
            } else {
                current.append(c)
            }
        }
        parts += current.toString()
        return parts.filter { it.isNotBlank() }
    }
}

/**
 * Keeps the table in memory and refreshes it once a day. The official Dutch limits ([official], from
 * Rijkswaterstaat) go into the same table and win over OSM where both know a way.
 */
class ConditionalLimitImporter(
    private val overpass: Overpass = Overpass(),
    private val official: () -> ConditionalTable? = { null },
) {
    private val log = LoggerFactory.getLogger(ConditionalLimitImporter::class.java)

    @Volatile
    private var osm: ConditionalTable = ConditionalTable(emptyList(), 0)

    @Volatile
    private var merged: Triple<ConditionalTable, ConditionalTable?, ConditionalTable>? = null

    /** OSM's time-dependent limits with the official ones in place of OSM's where they overlap. */
    val table: ConditionalTable
        get() {
            val o = osm
            val f = official()
            merged?.let { (a, b, m) -> if (a === o && b === f) return m }
            val m = if (f == null) o else ConditionalTable(merge(o.groups, f.groups), maxOf(o.updatedAt, f.updatedAt))
            merged = Triple(o, f, m)
            return m
        }

    fun refresh() {
        val groups = ConditionalLimits.parseCsv(overpass.query(ConditionalLimits.QUERY))
        val ways = groups.sumOf { it.ways.size }
        // Keep the last good table when a download comes back (nearly) empty.
        if (ways < 100) throw IllegalStateException("Too few conditional limits from Overpass: $ways")
        osm = ConditionalTable(groups, System.currentTimeMillis())
        log.info("OSM: {} ways with time-dependent limits in {} groups", ways, groups.size)
    }

    companion object {
        /** [osm] without the ways that [official] covers, then [official]. */
        fun merge(
            osm: List<ConditionalGroup>,
            official: List<ConditionalGroup>,
        ): List<ConditionalGroup> {
            val taken = official.flatMapTo(HashSet()) { it.ways }
            val rest = osm.mapNotNull { g -> g.ways.filter { it !in taken }.takeIf { it.isNotEmpty() }?.let { g.copy(ways = it) } }
            return rest + official
        }
    }

    fun start(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            // After the camera import, so Overpass sees our queries spaced.
            delay(Duration.ofMinutes(2).toMillis())
            while (isActive) {
                val ok = runCatching { refresh() }.onFailure { log.warn("Conditional limit import failed", it) }.isSuccess
                delay(if (ok) Duration.ofHours(24).toMillis() else Duration.ofMinutes(30).toMillis())
            }
        }
    }
}
