package app.brumi.server.traffic

import kotlin.time.Duration.Companion.hours

/**
 * What drivers say about incidents from the road authority they just passed. Those are placed and taken away
 * automatically and may linger: one "weg" more than "staat er nog" hides a vehicle or obstacle for everyone, an
 * accident takes two. After [HIDDEN_MS] it shows again if the road authority still has it.
 *
 * Only in memory, with the hashed device key, and gone together with the incident: no trace of who drove where.
 */
class EventVotes(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Vote(
        val stillThere: Boolean,
        val at: Long,
    )

    /** Per incident the last answer of each device. */
    private val votes = HashMap<String, HashMap<String, Vote>>()

    @Synchronized
    fun vote(
        id: String,
        device: String,
        stillThere: Boolean,
    ) {
        votes.getOrPut(id) { HashMap() }[device] = Vote(stillThere, clock())
    }

    /** One device answering about very many incidents is not a driver. */
    @Synchronized
    fun tooMany(device: String): Boolean =
        votes.values.count { v -> v[device]?.let { clock() - it.at < HIDDEN_MS } == true } >= MAX_PER_HOUR

    @Synchronized
    fun gone(s: Situation): Boolean {
        if (!s.votable) return false
        val recent = votes[s.id]?.values?.filter { clock() - it.at < HIDDEN_MS } ?: return false
        val balance = recent.count { !it.stillThere } - recent.count { it.stillThere }
        return balance >= if (s.type == "ongeluk") ACCIDENT_VOTES else 1
    }

    /** Forgets the votes on incidents that are no longer there, and old ones. */
    @Synchronized
    fun keepOnly(ids: Set<String>) {
        votes.keys.retainAll(ids)
        votes.values.forEach { v -> v.values.removeIf { clock() - it.at >= HIDDEN_MS } }
        votes.values.removeIf { it.isEmpty() }
    }

    companion object {
        val HIDDEN_MS = 1.hours.inWholeMilliseconds
        const val ACCIDENT_VOTES = 2
        const val MAX_PER_HOUR = 20
    }
}
