package nl.streamcore.mesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest

/** Portable, bounded Merkle page. RFC 9162 hash construction over sorted binary event IDs.
 * A root is an optimization, not authority. Never bypass signature or local scope validation. */
internal object DeltaMerkle {
    const val MAX_EVENTS = 16
    private val idPattern = Regex("[0-9a-f]{64}")
    fun validId(id: String) = idPattern.matches(id)
    fun bytes(id: String): ByteArray {
        require(validId(id))
        return id.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
    fun ordered(ids: Collection<String>): List<String> {
        require(ids.size <= MAX_EVENTS && ids.all(::validId) && ids.toSet().size == ids.size)
        return ids.sorted()
    }
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    fun root(ids: Collection<String>): ByteArray {
        val values = ordered(ids).map(::bytes)
        fun subtree(from: Int, count: Int): ByteArray = when (count) {
            0 -> hash(byteArrayOf())
            1 -> hash(byteArrayOf(0) + values[from])
            else -> {
                val k = Integer.highestOneBit(count - 1)
                hash(byteArrayOf(1) + subtree(from, k) + subtree(from + k, count - k))
            }
        }
        return subtree(0, values.size)
    }
}

internal data class ReceivedPage(val transferred: Int, val skipped: Int, val equalRoot: Boolean)

/** One bounded page per direction in an authorized SCS3 session.
 * Inbound durable event receipts are the resume checkpoint, not a remote high-water mark. */
internal object DeltaReconciliation {
    private const val MATCH = 0
    private const val DIFFERENT = 1
    private fun DataInputStream.fixed() = ByteArray(32).also { readFully(it) }

    fun send(input: DataInputStream, output: DataOutputStream, scope: ProviderItemScope,
        records: List<SignedScopedObservation>, authorized: () -> Unit): Int {
        authorized()
        require(records.size <= DeltaMerkle.MAX_EVENTS && records.all { it.attestation.scope == scope })
        val indexed = records.associateBy(ScopedDeltaWire::eventId)
        require(indexed.size == records.size)
        val ids = DeltaMerkle.ordered(indexed.keys)
        output.writeByte(ids.size); output.write(DeltaMerkle.root(ids)); output.flush()
        val mode = input.readUnsignedByte()
        authorized()
        if (mode == MATCH) return 0
        require(mode == DIFFERENT)
        ids.forEach { output.write(DeltaMerkle.bytes(it)) }; output.flush()
        val mask = input.readUnsignedShort()
        require((mask ushr ids.size) == 0) { "Invalid request mask" }
        var sent = 0
        ids.forEachIndexed { index, id ->
            if ((mask and (1 shl index)) != 0) {
                authorized()
                val encoded = ScopedDeltaWire.encode(checkNotNull(indexed[id]))
                output.writeShort(encoded.size); output.write(encoded); output.flush()
                require(input.readUnsignedByte() in 1..2)
                require(MessageDigest.isEqual(input.fixed(), DeltaMerkle.bytes(id)))
                authorized()
                sent++
            }
        }
        return sent
    }

    fun receive(input: DataInputStream, output: DataOutputStream, scope: ProviderItemScope,
        authorized: () -> Unit, known: () -> Set<String>?, hasReceipt: (String) -> Boolean,
        admit: (SignedScopedObservation) -> IngestResult): ReceivedPage {
        authorized()
        val count = input.readUnsignedByte()
        require(count in 0..DeltaMerkle.MAX_EVENTS)
        val root = input.fixed()
        val local = known()
        authorized()
        if (local != null && local.size == count && MessageDigest.isEqual(root, DeltaMerkle.root(local))) {
            output.writeByte(MATCH); output.flush()
            return ReceivedPage(0, count, true)
        }
        output.writeByte(DIFFERENT); output.flush()
        val ids = List(count) { LabDeltaProtocol.hex(input.fixed()) }
        require(ids == DeltaMerkle.ordered(ids) && MessageDigest.isEqual(root, DeltaMerkle.root(ids)))
        var mask = 0
        ids.forEachIndexed { index, id -> if (!hasReceipt(id)) mask = mask or (1 shl index) }
        authorized()
        output.writeShort(mask); output.flush()
        var received = 0
        ids.forEachIndexed { index, id ->
            if ((mask and (1 shl index)) != 0) {
                authorized()
                val length = input.readUnsignedShort()
                require(length in 1..ScopedDeltaWire.MAX_RECORD_BYTES)
                val incoming = ScopedDeltaWire.decode(ByteArray(length).also { input.readFully(it) })
                require(incoming.attestation.scope == scope && ScopedDeltaWire.eventId(incoming) == id)
                authorized()
                val result = admit(incoming)
                require(result == IngestResult.ACCEPTED || result == IngestResult.DUPLICATE)
                authorized()
                // Receipt means accepted by the journal, never a Core commit acknowledgment.
                output.writeByte(if (result == IngestResult.DUPLICATE) 2 else 1)
                output.write(DeltaMerkle.bytes(id)); output.flush()
                received++
            }
        }
        return ReceivedPage(received, count - received, false)
    }
}
