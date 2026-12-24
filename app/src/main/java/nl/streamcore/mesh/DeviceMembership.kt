package nl.streamcore.mesh

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Private key remains in Android Keystore; only the public key is exported. */
object DeviceIdentity {
    @Synchronized fun open(alias: String = "streamcore.mesh.identity.v1"): KeyPair = openKey(alias, false)
    @Synchronized fun openTransport(alias: String = "streamcore.mesh.transport.v1"): KeyPair = openKey(alias, true)
    private fun openKey(alias: String, transport: Boolean): KeyPair {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(alias)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(*(if (transport) arrayOf(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE) else arrayOf(KeyProperties.DIGEST_SHA256))).build())
            }.generateKeyPair()
        }
        val entry = store.getEntry(alias, null) as KeyStore.PrivateKeyEntry
        return KeyPair(entry.certificate.publicKey, entry.privateKey)
    }
}

/** App-private, atomic local membership registry. No implicit admission. */
class DeviceMembership(context: Context, private val keys: KeyPair = DeviceIdentity.open(),
    storageName: String = "mesh_membership_v1", private val transportKeys: KeyPair? = null) {
    private val storage = context.getSharedPreferences(storageName, Context.MODE_PRIVATE)
    val fingerprint = ObservationCrypto.peerId(keys.public)
    val localTransportKey: PublicKey? get() = transportKeys?.public
    init { require(localTransportKey == null || ObservationCrypto.peerId(localTransportKey!!) != fingerprint) }
    init {
        synchronized(lock) {
            val existing = storage.getString("owner", null)
            if (existing == null) {
                check(!storage.contains("household"))
                check(storage.edit().putString("owner", fingerprint)
                    .putString("household", PairingCodec.newHousehold()).commit())
            } else check(existing == fingerprint) // Never silently adopt trust from a lost/replaced key.
        }
    }
    val household: String get() = checkNotNull(storage.getString("household", null))
    private fun revoked() = storage.getStringSet("revoked", emptySet()).orEmpty().toSet()
    private fun records(): Map<String, PublicKey> = storage.getStringSet("members", emptySet()).orEmpty().associate {
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(it)))
        ObservationCrypto.peerId(key) to key
    }
    fun revokedPeers(): List<String> = synchronized(lock) { revoked().sorted() }
    fun peers(): List<String> = synchronized(lock) { records().keys.sorted() }
    fun invitation(now: Long): String = synchronized(lock) { PairingCodec.create(household, keys, now, localTransportKey) }
    fun review(value: String, now: Long): PairingInvitation = synchronized(lock) {
        val invitation = PairingCodec.decode(value, now)
        require(invitation.fingerprint != fingerprint && invitation.fingerprint !in revoked())
        invitation
    }
    /** Full fingerprint comparison is an explicit user decision; revalidate before committing. */
    fun accept(value: String, confirmedFingerprint: String, allowJoinHousehold: Boolean, now: Long) = synchronized(lock) {
        val invitation = review(value, now)
        require(invitation.fingerprint == confirmedFingerprint)
        val members = records()
        require(invitation.fingerprint in members || members.size < 63)
        val joining = household != invitation.household
        require(!joining || (allowJoinHousehold && members.isEmpty() && revoked().isEmpty()))
        val updated = members + (invitation.fingerprint to invitation.publicKey)
        val editor = storage.edit().putStringSet("members", updated.values.map {
            Base64.getEncoder().encodeToString(it.encoded)
        }.toSet())
        invitation.transportKey?.let { transport ->
            val id = invitation.fingerprint
            val encoded = Base64.getEncoder().encodeToString(transport.encoded)
            val previous = storage.getString("transport.$id", null)
            val issued = storage.getLong("transportTime.$id", -1L)
            require(previous == null || previous == encoded || invitation.issuedAt > issued)
            if (previous != encoded || invitation.issuedAt > issued) {
                editor.putString("transport.$id", encoded).putLong("transportTime.$id", invitation.issuedAt)
            }
        }
        if (joining) editor.putString("household", invitation.household)
        check(editor.commit())
    }
    /** Two devices held together, or a code scanned from the other screen: being there is the user's
     * decision, so nothing has to be compared by hand. It also restores a device that was revoked here.
     * Without other devices both sides arrive at the same household; otherwise each keeps its own. */
    fun acceptInPerson(value: String, now: Long): String = synchronized(lock) {
        val invitation = PairingCodec.decode(value, now)
        val id = invitation.fingerprint
        val transport = requireNotNull(invitation.transportKey) { "Update the other device" }
        require(id != fingerprint)
        val members = records()
        require(id in members || members.size < 63)
        val updated = members + (id to invitation.publicKey)
        val editor = storage.edit().putStringSet("members", updated.values.map { Base64.getEncoder().encodeToString(it.encoded) }.toSet())
            .putStringSet("revoked", revoked() - id)
            .putString("transport.$id", Base64.getEncoder().encodeToString(transport.encoded)).putLong("transportTime.$id", invitation.issuedAt)
        if ((members - id).isEmpty()) editor.putString("household", minOf(household, invitation.household))
        check(editor.commit())
        id
    }
    fun revoke(id: String) = synchronized(lock) {
        val members = records()
        require(id in members)
        val blocked = revoked()
        require(blocked.size < 1024)
        check(storage.edit().putStringSet("members", (members - id).values.map {
            Base64.getEncoder().encodeToString(it.encoded)
        }.toSet()).putStringSet("revoked", blocked + id).remove("transport.$id").remove("transportTime.$id").remove("label.$id").commit())
    }
    fun trustedTransportKey(peer: String): PublicKey? = synchronized(lock) {
        if (peer == fingerprint || peer !in records()) return@synchronized null
        val value = storage.getString("transport.$peer", null) ?: return@synchronized null
        runCatching { KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(value))) }.getOrNull()
    }
    fun peerForTransport(key: PublicKey): String? = synchronized(lock) {
        records().keys.singleOrNull { trustedTransportKey(it)?.encoded?.contentEquals(key.encoded) == true }
    }
    /** Local display name only; never sent to another device. */
    fun label(peer: String): String = storage.getString("label.$peer", null) ?: ("Device " + peer.take(4).uppercase())
    fun rename(peer: String, value: String) = synchronized(lock) {
        require(peer in records())
        val clean = value.filterNot { it.isISOControl() || it == '|' }.trim().take(40)
        check(storage.edit().apply { if (clean.isBlank()) remove("label.$peer") else putString("label.$peer", clean) }.commit())
    }
    fun trustedKey(signer: String): PublicKey? = synchronized(lock) {
        if (signer == fingerprint) keys.public else records()[signer]
    }
    fun sign(fact: MetadataFact, provenance: Provenance, now: Long, expiresAt: Long, retracted: Boolean = false): SignedObservation =
        synchronized(lock) {
            ObservationCrypto.sign(Attestation(household, fingerprint, fact, provenance, now, expiresAt, retracted), keys.private)
        }
    /** Fixed synthetic lab caller; scoped signing never exports the root private key. */
    internal fun signLabDelta(scope: ProviderItemScope, fact: MetadataFact, now: Long, expiresAt: Long): SignedScopedObservation =
        synchronized(lock) {
            require(fact.lookup.namespace == "mesh-lab")
            ScopedObservationCrypto.sign(ScopedAttestation(scope,
                Attestation(household, fingerprint, fact, Provenance.LOCAL_ANALYSIS, now, expiresAt)), keys.private)
        }
    /** Scoped actual observation, only after the live authorized host attested current eligibility.
     * The peer receives the opaque item token rather than the raw catalog title. */
    internal fun signRealDelta(input: ScopedAttestationInput, now: Long): SignedScopedObservation = synchronized(lock) {
        require(input.fact.lookup.title == input.scope.itemToken)
        ScopedObservationCrypto.sign(ScopedAttestation(input.scope,
            Attestation(household, fingerprint, input.fact, Provenance.HUMAN_CONFIRMATION, now, now + 600_000L)), keys.private)
    }
    /** Core has just revalidated this entry. Bundle relations are never signed as a confirmation. */
    internal fun signBundle(entry: BundleEntry, now: Long): SignedScopedObservation = synchronized(lock) {
        ScopedObservationCrypto.sign(ScopedAttestation(entry.scope, Attestation(household, fingerprint, entry.fact,
            if (entry.confirmed) Provenance.HUMAN_CONFIRMATION else Provenance.LOCAL_ANALYSIS, now, now + 3_600_000L)), keys.private)
    }
    /** New consumers get only current members. No network or Core integration in this increment. */
    fun newIndex(): ObservationIndex = synchronized(lock) {
        ObservationIndex(household).apply { trust(keys.public); records().values.forEach { trust(it) } }
    }
    companion object { private val lock = Any() }
}
