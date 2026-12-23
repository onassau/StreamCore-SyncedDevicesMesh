package nl.streamcore.mesh

enum class TaskDecision { REUSE_LOCAL, REVIEW_MESH, WAIT_FOR_PEER, CLAIM_LOCAL, DEFER }
data class TaskLease(val task: String, val owner: String, val expiresElapsedMs: Long, val claimId: java.util.UUID)

/** Monotonic, session-local leases. A future authenticated transport must arbitrate peer claims.
 * Never equate this local table with a distributed consensus lock. */
class TaskCoordinator(private val maxLeases: Int = 2048) {
    init { require(maxLeases in 1..100_000) }
    private val leases = mutableMapOf<String, TaskLease>()
    private fun valid(id: String) = id.length == 64 && id.all { it in '0'..'9' || it in 'a'..'f' }
    @Synchronized fun decide(task: String, now: Long, localFresh: Boolean, meshCandidate: Boolean,
        localEligible: Boolean): TaskDecision {
        require(valid(task) && now >= 0)
        leases.entries.removeAll { it.value.expiresElapsedMs <= now }
        return when {
            localFresh -> TaskDecision.REUSE_LOCAL
            meshCandidate -> TaskDecision.REVIEW_MESH
            leases.containsKey(task) -> TaskDecision.WAIT_FOR_PEER
            !localEligible || leases.size >= maxLeases -> TaskDecision.DEFER
            else -> TaskDecision.CLAIM_LOCAL
        }
    }
    @Synchronized fun claim(task: String, owner: String, now: Long, durationMs: Long, claimId: java.util.UUID = java.util.UUID.randomUUID()): TaskLease? {
        require(valid(task) && valid(owner) && now >= 0 && now <= Long.MAX_VALUE - 120_000L && durationMs in 1..120_000)
        leases.entries.removeAll { it.value.expiresElapsedMs <= now }
        if (task in leases || leases.size >= maxLeases) return null
        return TaskLease(task, owner, now + durationMs, claimId).also { leases[task] = it }
    }
    @Synchronized fun release(lease: TaskLease): Boolean = leases.remove(lease.task, lease)
    @Synchronized fun disconnected(owner: String) { leases.entries.removeAll { it.value.owner == owner } }
}
