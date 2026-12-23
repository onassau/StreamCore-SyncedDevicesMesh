package nl.streamcore.mesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.util.UUID

/** Advisory two-peer reservation test only. No external API or playback task can be invoked.
 * Both callers already verified pinned TLS, exact provider/item intersection and epoch.
 * All leases are released on exit; a partition cannot provide a global distributed lock. */
internal enum class LabTaskOutcome { LOCAL, PEER, DEFERRED }

internal object TaskReservationLab {
    const val LEASE_MS = 15_000L

    internal fun choose(local: String, peer: String, localEligible: Boolean, peerEligible: Boolean): String? {
        require(DeltaMerkle.validId(local) && DeltaMerkle.validId(peer) && local != peer)
        return when {
            localEligible && peerEligible -> minOf(local, peer)
            localEligible -> local
            peerEligible -> peer
            else -> null
        }
    }

    /** Fixed portable framing: scoped task hash, availability, client-proposed UUID, both reservation votes.
     * Each side independently enforces local expiry using monotonic time. The one-shot session
     * only demonstrates agreement and never authorizes actual task execution. */
    fun exchange(input: DataInputStream, output: DataOutputStream, listener: Boolean, task: ScopedLookup,
        local: String, peer: String, available: Boolean, coordinator: TaskCoordinator,
        now: () -> Long, authorized: () -> Unit): LabTaskOutcome {
        val id = task.taskId
        authorized()
        fun writeOffer() {
            authorized()
            output.write(DeltaMerkle.bytes(id)); output.writeByte(if (available) 1 else 0); output.flush()
        }
        fun readOffer(): Boolean {
            val offered = ByteArray(32).also { input.readFully(it) }
            require(MessageDigest.isEqual(offered, DeltaMerkle.bytes(id)))
            val flag = input.readUnsignedByte()
            require(flag in 0..1)
            return flag == 1
        }
        val peerAvailable = if (listener) readOffer().also { writeOffer() } else { writeOffer(); readOffer() }
        authorized()
        val owner = choose(local, peer, available, peerAvailable) ?: return LabTaskOutcome.DEFERRED
        val claim = if (listener) UUID(input.readLong(), input.readLong()) else UUID.randomUUID().also {
            output.writeLong(it.mostSignificantBits); output.writeLong(it.leastSignificantBits); output.flush()
        }
        authorized()
        val lease = coordinator.claim(id, owner, now(), LEASE_MS, claim)
        try {
            fun writeVote() { authorized(); output.writeByte(if (lease != null && now() < lease.expiresElapsedMs) 1 else 0); output.flush() }
            fun readVote(): Boolean {
                val flag = input.readUnsignedByte()
                require(flag in 0..1)
                return flag == 1
            }
            val voted = if (listener) readVote().also { writeVote() } else { writeVote(); readVote() }
            authorized()
            if (!voted || lease == null || now() >= lease.expiresElapsedMs) return LabTaskOutcome.DEFERRED
            return if (owner == local) LabTaskOutcome.LOCAL else LabTaskOutcome.PEER
        } finally { lease?.let { coordinator.release(it) } }
    }
}
