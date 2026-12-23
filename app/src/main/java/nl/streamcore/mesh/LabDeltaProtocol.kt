package nl.streamcore.mesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom

/** Pair-local synthetic epoch. This is not a household-wide key or production authorization.
 * One slot is bound to the local household, roots, and one synthetic provider. */
internal interface LabEpochSlot {
    fun load(): ByteArray?
    fun saveNew(secret: ByteArray)
}

internal data class LabDeltaResult(val reusedEpoch: Boolean, val duplicate: Boolean)

internal object LabDeltaProtocol {
    private const val SIZE = 32
    private val random = SecureRandom()
    private fun DataInputStream.fixed() = ByteArray(SIZE).also { readFully(it) }
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    internal fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun label(value: String) = value.toByteArray(Charsets.UTF_8)

    internal fun scope(secret: ByteArray, binding: String): ProviderItemScope {
        require(secret.size == SIZE)
        val provider = ScopeProbe.hmac(secret, label("SC-MESH-LAB-PROVIDER-1\u0000" + binding))
        val item = ScopeProbe.hmac(secret, label("SC-MESH-LAB-ITEM-1\u0000" + hex(provider) + "\u0000fixture-common"))
        return ProviderItemScope(hex(provider), hex(item))
    }

    /** Execute only after the SCS2 scope check, on the same mutually pinned TLS session.
     * The caller checks local consent, current peer and scope before each phase.
     * Missing or unequal stored epochs fail closed; no automatic recovery or fallback. */
    fun exchange(inputStream: InputStream, outputStream: OutputStream, listener: Boolean, binding: String,
        slot: LabEpochSlot, requireAuthorized: () -> Unit,
        sign: (ProviderItemScope) -> SignedScopedObservation,
        admit: (ProviderItemScope, SignedScopedObservation) -> IngestResult): LabDeltaResult {
        requireAuthorized()
        val input = DataInputStream(inputStream)
        val output = DataOutputStream(outputStream)
        val existing = slot.load()
        require(existing == null || existing.size == SIZE)
        val reused = existing != null
        var secret: ByteArray? = existing
        try {
            fun writeState() {
                requireAuthorized()
                output.writeByte(if (existing == null) 0 else 1)
                if (existing != null) output.write(digest(existing))
                output.flush()
            }
            fun readState(): Pair<Boolean, ByteArray?> {
                val flag = input.readUnsignedByte()
                require(flag in 0..1)
                return (flag == 1) to if (flag == 1) input.fixed() else null
            }
            val remote = if (listener) readState().also { writeState() } else {
                writeState(); readState()
            }
            require(remote.first == reused) { "Epoch state differs; reset both devices" }
            requireAuthorized()
            if (existing != null) {
                require(MessageDigest.isEqual(digest(existing), checkNotNull(remote.second))) { "Epoch mismatch" }
            } else {
                val local = ByteArray(SIZE).also(random::nextBytes)
                val other = if (listener) input.fixed().also {
                    requireAuthorized(); output.write(local); output.flush()
                } else {
                    output.write(local); output.flush(); input.fixed()
                }
                val material = if (listener) other + local else local + other
                val derived = try {
                    ScopeProbe.hkdf(ByteArray(SIZE), material, label("SC-MESH-LAB-EPOCH-1\u0000" + binding))
                } finally { material.fill(0); local.fill(0); other.fill(0) }
                secret = derived
                requireAuthorized()
                slot.saveNew(derived)
            }
            val key = checkNotNull(secret)
            // Confirm both stores committed the same epoch before a record may be sent.
            val confirmation = ScopeProbe.hmac(key, label("SC-MESH-LAB-EPOCH-CONFIRM-1"))
            fun writeConfirmation() { requireAuthorized(); output.write(confirmation); output.flush() }
            val peerConfirmation = if (listener) input.fixed().also { writeConfirmation() } else {
                writeConfirmation(); input.fixed()
            }
            require(MessageDigest.isEqual(confirmation, peerConfirmation))
            val scope = scope(key, binding)
            requireAuthorized()
            val record = sign(scope)
            require(record.attestation.scope == scope)
            fun send() {
                requireAuthorized()
                val encoded = ScopedDeltaWire.encode(record)
                output.writeShort(encoded.size); output.write(encoded); output.flush()
                val receipt = input.readUnsignedByte()
                require(receipt in 1..2)
                require(hex(input.fixed()) == ScopedDeltaWire.eventId(record))
            }
            fun receive(): Boolean {
                requireAuthorized()
                val length = input.readUnsignedShort()
                require(length in 1..ScopedDeltaWire.MAX_RECORD_BYTES)
                val incoming = ScopedDeltaWire.decode(ByteArray(length).also { input.readFully(it) })
                require(incoming.attestation.scope == scope)
                requireAuthorized()
                val result = admit(scope, incoming)
                require(result == IngestResult.ACCEPTED || result == IngestResult.DUPLICATE)
                requireAuthorized()
                // Receipt means accepted into the pending journal, NOT committed by Core.
                output.writeByte(if (result == IngestResult.DUPLICATE) 2 else 1)
                output.write(hexToBytes(ScopedDeltaWire.eventId(incoming))); output.flush()
                return result == IngestResult.DUPLICATE
            }
            val duplicate = if (listener) receive().also { send() } else { send(); receive() }
            requireAuthorized()
            return LabDeltaResult(reused, duplicate)
        } finally { secret?.fill(0) }
    }

    private fun hexToBytes(value: String) = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
