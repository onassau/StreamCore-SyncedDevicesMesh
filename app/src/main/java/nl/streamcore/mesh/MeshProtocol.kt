package nl.streamcore.mesh

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.AlgorithmParameters

private const val MAX_AGE = 30L * 24 * 60 * 60 * 1000
private const val CLOCK_SKEW = 5L * 60 * 1000
private val digestPattern = Regex("[0-9a-f]{64}")
private val identifier = Regex("[A-Za-z0-9._-]{1,64}")
private val localePattern = Regex("[a-z]{2,3}(-[A-Z]{2})?")
private fun safeTitle(value: String) = value.isNotBlank() && value.length <= 256 &&
    value.none { it.isISOControl() } && !value.contains("://") && !value.contains('@')
private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
private fun encode(vararg fields: String): ByteArray = ByteArrayOutputStream().let { bytes ->
    DataOutputStream(bytes).use { out ->
        fields.forEach { field -> val data = field.toByteArray(Charsets.UTF_8); out.writeInt(data.size); out.write(data) }
    }
    bytes.toByteArray()
}

enum class MediaType { MOVIE, SERIES }
enum class Provenance { LOCAL_ANALYSIS, EXTERNAL_METADATA, HUMAN_CONFIRMATION }

data class LookupKey(val namespace: String, val type: MediaType, val title: String, val year: Int, val locale: String) {
    init { require(identifier.matches(namespace) && safeTitle(title) && year in 1888..2100 && localePattern.matches(locale)) }
    val id: String get() = sha(encode("SC-MESH-LOOKUP-1", namespace, type.name, title, year.toString(), locale))
}
data class MetadataFact(val lookup: LookupKey, val externalId: String) {
    init { require(identifier.matches(externalId)) }
    val contentId: String get() = sha(encode("SC-MESH-FACT-1", lookup.id, externalId))
}
data class Attestation(val household: String, val signer: String, val fact: MetadataFact,
    val provenance: Provenance, val observedAt: Long, val expiresAt: Long, val retracted: Boolean = false) {
    init {
        require(digestPattern.matches(household) && digestPattern.matches(signer))
        require(observedAt >= 0 && expiresAt > observedAt && expiresAt - observedAt <= MAX_AGE)
        // Retractions must outlive every earlier valid fact, even if delivered before that fact.
        require(!retracted || expiresAt - observedAt == MAX_AGE)
    }
    internal fun bytes() = encode("SC-MESH-ATTEST-1", household, signer, fact.contentId,
        provenance.name, observedAt.toString(), expiresAt.toString(), retracted.toString())
}
class SignedObservation(val claim: Attestation, signature: ByteArray) {
    private val proof = signature.copyOf()
    fun signature(): ByteArray = proof.copyOf()
}
object ObservationCrypto {
    private val p256 by lazy {
        AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
            .getParameterSpec(java.security.spec.ECParameterSpec::class.java)
    }
    fun peerId(key: PublicKey): String {
        require(key is ECPublicKey && key.params.curve == p256.curve && key.params.generator == p256.generator &&
            key.params.order == p256.order && key.params.cofactor == p256.cofactor)
        return sha(key.encoded)
    }
    fun sign(claim: Attestation, privateKey: PrivateKey): SignedObservation {
        val signer = Signature.getInstance("SHA256withECDSA").apply { initSign(privateKey); update(claim.bytes()) }
        return SignedObservation(claim, signer.sign())
    }
    fun verify(observation: SignedObservation, key: PublicKey): Boolean = runCatching {
        val signature = observation.signature()
        if (signature.size !in 8..80 || peerId(key) != observation.claim.signer) return false
        Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(observation.claim.bytes()); verify(signature) }
    }.getOrDefault(false)
}

/** A local trusted-key registry is explicit, never populated from unsigned network data. */
class ObservationIndex(private val household: String, private val maxAttestations: Int = 4096) {
    init { require(digestPattern.matches(household) && maxAttestations in 1..100_000) }
    private val trusted = mutableMapOf<String, PublicKey>()
    private val claims = mutableMapOf<Pair<String, String>, Attestation>()
    @Synchronized fun trust(key: PublicKey): String {
        val id = ObservationCrypto.peerId(key)
        require(id in trusted || trusted.size < 64)
        trusted[id] = key
        return id
    }
    @Synchronized fun revoke(id: String) { trusted.remove(id); claims.keys.removeAll { it.first == id } }
    @Synchronized fun ingest(observation: SignedObservation, now: Long): Boolean {
        require(now >= 0 && now <= Long.MAX_VALUE - CLOCK_SKEW)
        val a = observation.claim
        val key = trusted[a.signer] ?: return false
        if (a.household != household || a.observedAt > now + CLOCK_SKEW || a.expiresAt <= now ||
            !ObservationCrypto.verify(observation, key)) return false
        // Retractions occupy their entry until expiry; retain expired claims for skew-bounded replay protection.
        claims.entries.removeAll { it.value.expiresAt <= now }
        val slot = a.signer to a.fact.contentId
        val prior = claims[slot]
        if (prior != null) {
            if (prior == a) return true
            // Equal timestamps only allow conservative retraction, not contradictory replacements.
            if (a.observedAt < prior.observedAt || (a.observedAt == prior.observedAt &&
                (!a.retracted || prior.retracted))) return false
            // A retraction must outlive the fact that it invalidates to prevent replay.
            if (a.retracted && a.expiresAt < prior.expiresAt) return false
        }
        if (prior == null && claims.size >= maxAttestations) return false
        claims[slot] = a
        return true
    }
    @Synchronized fun candidates(lookup: LookupKey, now: Long): List<MetadataFact> =
        claims.values.asSequence().filter { it.signer in trusted && !it.retracted &&
            it.observedAt <= now && it.expiresAt > now && it.fact.lookup == lookup }
            .map { it.fact }.distinctBy { it.contentId }.sortedBy { it.contentId }.toList()

    /** Returns a candidate, not an instruction to merge. Local Core still validates evidence. */
    @Synchronized fun candidate(lookup: LookupKey, now: Long, localRejected: Boolean): MetadataFact? =
        if (localRejected) null else candidates(lookup, now).singleOrNull()
}
