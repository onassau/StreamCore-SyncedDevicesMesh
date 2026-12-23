package nl.streamcore.mesh

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature

private fun validScopeToken(value: String) = value.length == 64 &&
    value.all { it in '0'..'9' || it in 'a'..'f' }

private fun scopedBytes(vararg fields: String): ByteArray = ByteArrayOutputStream().let { bytes ->
    DataOutputStream(bytes).use { out ->
        fields.forEach { field ->
            val data = field.toByteArray(Charsets.UTF_8)
            out.writeInt(data.size)
            out.write(data)
        }
    }
    bytes.toByteArray()
}

private fun scopedDigest(vararg fields: String): String =
    MessageDigest.getInstance("SHA-256").digest(scopedBytes(*fields))
        .joinToString("") { "%02x".format(it.toInt() and 255) }

/** Opaque tokens provided after Core has proven local eligibility and an authenticated
 * session has established common provider and item scope. Syntax alone grants no permission. */
data class ProviderItemScope(val providerToken: String, val itemToken: String) {
    init { require(validScopeToken(providerToken) && validScopeToken(itemToken)) }
    override fun toString() = "ProviderItemScope(redacted)"
}

/** The local host revision is intentionally not part of this cross-device task identity. */
data class ScopedLookup(val scope: ProviderItemScope, val key: LookupKey) {
    val taskId: String get() = scopedDigest("SC-MESH-SCOPED-TASK-1", scope.providerToken, scope.itemToken, key.id)
    override fun toString() = "ScopedLookup(redacted)"
}

/** Separate from the unscoped lab pack format; no conversion/fallback to lab records. */
data class ScopedAttestation(val scope: ProviderItemScope, val claim: Attestation) {
    val contentId: String get() = scopedDigest("SC-MESH-SCOPED-FACT-1", scope.providerToken, scope.itemToken, claim.fact.contentId)
    internal fun bytes(): ByteArray = scopedBytes("SC-MESH-SCOPED-ATTEST-1",
        scope.providerToken, scope.itemToken, claim.household, claim.signer, contentId,
        claim.provenance.name, claim.observedAt.toString(), claim.expiresAt.toString(), claim.retracted.toString())
    override fun toString() = "ScopedAttestation(redacted)"
}

class SignedScopedObservation(val attestation: ScopedAttestation, proof: ByteArray) {
    private val signature = proof.copyOf()
    fun signature(): ByteArray = signature.copyOf()
}

object ScopedObservationCrypto {
    fun sign(attestation: ScopedAttestation, key: PrivateKey): SignedScopedObservation =
        SignedScopedObservation(attestation, Signature.getInstance("SHA256withECDSA").run {
            initSign(key)
            update(attestation.bytes())
            sign()
        })

    /** Caller supplies the currently trusted signer key and local intersection-derived scope.
     * This checks scope, signature and freshness, not the truth of metadata or authorization.
     * Retractions retain their signed expiry and must be applied by a future scoped journal. */
    fun verify(observation: SignedScopedObservation, key: PublicKey, expected: ScopedLookup,
        household: String, now: Long): Boolean = runCatching {
        val attestation = observation.attestation
        val claim = attestation.claim
        val proof = observation.signature()
        if (now < 0 || attestation.scope != expected.scope || claim.fact.lookup != expected.key ||
            claim.household != household || claim.signer != ObservationCrypto.peerId(key) ||
            claim.observedAt > now || claim.expiresAt <= now || proof.size !in 8..80) return false
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(key)
            update(attestation.bytes())
            verify(proof)
        }
    }.getOrDefault(false)
}
