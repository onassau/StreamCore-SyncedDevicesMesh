package nl.streamcore.mesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom

/** One explicitly authorized actual item only. No raw provider hostname, title, account,
 * local item ID, URLs or history ever enter peer transport. Session scopes are not durable IDs. */
internal data class RealOffer(val scope: ProviderItemScope, val kind: MediaType, val year: Int,
    val locale: String, val namespace: String?, val externalId: String?) {
    init {
        require(year in 1888..2100 && locale.matches(Regex("[a-z]{2,3}")))
        require((namespace == null) == (externalId == null))
        if (namespace != null) MetadataFact(key(namespace), requireNotNull(externalId))
    }
    fun key(namespace: String) = LookupKey(namespace, kind, scope.itemToken, year, locale)
}
internal data class RealResult(val overlap: Boolean, val candidate: MetadataFact?)
internal object RealKnowledgeProtocol {
    private const val MAGIC = 0x53434b31 // SCK1 (not lab protocol)
    private val random = SecureRandom()
    private fun DataInputStream.fixed() = ByteArray(32).also { readFully(it) }

    fun exchange(inputStream: InputStream, outputStream: OutputStream, listener: Boolean,
        offer: (ByteArray) -> RealOffer, authorize: () -> Unit,
        sign: (ScopedAttestationInput) -> SignedScopedObservation,
        verify: (SignedScopedObservation, ScopedLookup) -> Boolean): RealResult {
        val input = DataInputStream(inputStream)
        val output = DataOutputStream(outputStream)
        authorize()
        val local = ByteArray(32).also(random::nextBytes)
        val remote = if (listener) {
            require(input.readInt() == MAGIC)
            input.fixed().also { output.writeInt(MAGIC); output.write(local); output.flush() }
        } else {
            output.writeInt(MAGIC); output.write(local); output.flush()
            require(input.readInt() == MAGIC)
            input.fixed()
        }
        val nonces = if (listener) remote + local else local + remote
        val secret = ScopeProbe.hkdf(ByteArray(32), nonces, "SC-KNOWLEDGE-PILOT-1".toByteArray(Charsets.US_ASCII))
        nonces.fill(0); local.fill(0); remote.fill(0)
        try {
            val current = offer(secret)
            fun tag(value: String): Boolean {
                authorize()
                val own = DeltaMerkle.bytes(value)
                val peer = if (listener) input.fixed().also { output.write(own); output.flush() }
                    else { output.write(own); output.flush(); input.fixed() }
                return MessageDigest.isEqual(own, peer)
            }
            if (!tag(current.scope.providerToken) || !tag(current.scope.itemToken)) return RealResult(false, null)
            // Core must revalidate the active generation, current authorization and exact local item
            // immediately before releasing evidence and again before committing the candidate.
            require(offer(secret) == current)
            authorize()
            val outRecord = current.namespace?.let { ns ->
                ScopedDeltaWire.encode(sign(ScopedAttestationInput(current.scope,
                    MetadataFact(current.key(ns), requireNotNull(current.externalId)))))
            }
            fun send() {
                authorize()
                output.writeShort(outRecord?.size ?: 0)
                if (outRecord != null) output.write(outRecord)
                output.flush()
            }
            fun receive(): MetadataFact? {
                authorize()
                val len = input.readUnsignedShort()
                require(len in 0..ScopedDeltaWire.MAX_RECORD_BYTES)
                if (len == 0) return null
                val observation = ScopedDeltaWire.decode(ByteArray(len).also { input.readFully(it) })
                val fact = observation.attestation.claim.fact
                require(!observation.attestation.claim.retracted &&
                    observation.attestation.claim.provenance == Provenance.HUMAN_CONFIRMATION &&
                    verify(observation, ScopedLookup(current.scope, current.key(fact.lookup.namespace))))
                return fact
            }
            val candidate = if (listener) receive().also { send() } else { send(); receive() }
            require(offer(secret) == current)
            authorize()
            return RealResult(true, candidate)
        } finally { secret.fill(0) }
    }
}
internal data class ScopedAttestationInput(val scope: ProviderItemScope, val fact: MetadataFact)
