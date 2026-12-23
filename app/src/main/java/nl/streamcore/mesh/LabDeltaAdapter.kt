package nl.streamcore.mesh

import android.content.Context
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64

/** All keys and records from the synthetic network experiment are isolated from production storage. */
internal class LabEpochStore(context: Context, private val cipher: DeltaPayloadCipher = DeltaPayloadCipher.device("streamcore.mesh.lab.epochs.v1"),
    storageName: String = "mesh_lab_epochs_v1") {
    private val prefs = context.getSharedPreferences(storageName, Context.MODE_PRIVATE)
    fun slot(peer: String, binding: String, authorized: () -> Unit): LabEpochSlot {
        require(peer.matches(Regex("[0-9a-f]{64}")))
        val key = "$peer." + LabDeltaProtocol.hex(MessageDigest.getInstance("SHA-256").digest(binding.toByteArray(Charsets.UTF_8)))
        return object : LabEpochSlot {
            override fun load(): ByteArray? = synchronized(lock) {
                authorized()
                prefs.getString(key, null)?.let {
                    cipher.open(key, Base64.getDecoder().decode(it)).also { bytes -> require(bytes.size == 32) }
                }
            }
            override fun saveNew(secret: ByteArray) = synchronized(lock) {
                authorized()
                require(secret.size == 32 && !prefs.contains(key) && prefs.all.size < 128)
                check(prefs.edit().putString(key, Base64.getEncoder().encodeToString(cipher.seal(key, secret))).commit())
                authorized()
            }
        }
    }
    fun resetPeer(peer: String) = synchronized(lock) {
        require(peer.matches(Regex("[0-9a-f]{64}")))
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("$peer.") }.forEach { editor.remove(it) }
        check(editor.commit())
    }
    companion object { private val lock = Any() }
}

internal class LabDeltaAdapter(private val context: Context, private val membership: DeviceMembership,
    private val peer: String, private val offer: ScopeLabOffer,
    private val epochs: LabEpochStore = LabEpochStore(context),
    private val databaseName: String = "mesh_lab_deltas_v1", private val clock: () -> Long = System::currentTimeMillis,
    val taskMode: Boolean = false, private val taskAvailable: Boolean = true,
    private val coordinator: TaskCoordinator = labCoordinator) {

    fun exchange(input: InputStream, output: OutputStream, listener: Boolean,
        result: ScopeProbeResult, requirePeer: () -> Unit): LabDeltaResult? {
        // Fixtures contain at most one possible common item; do not infer scope from arbitrary count.
        if (!result.sameProvider || result.commonItems != 1 || "fixture-common" !in offer.items) return null
        val binding = listOf(membership.household, membership.fingerprint, peer).let {
            it.first() + ":" + it.drop(1).sorted().joinToString(":") + ":" + offer.domain
        }
        fun authorized() {
            requirePeer()
            require(membership.trustedTransportKey(peer) != null && membership.trustedKey(peer) != null)
        }
        val slot = epochs.slot(peer, binding, ::authorized)
        // The only permitted lookup and result are fixed fictional lab data.
        val facts = listOf("en", "nl", "de", "fr", "es", "it", "pt", "sv").map { locale ->
            MetadataFact(LookupKey("mesh-lab", MediaType.MOVIE, "Synthetic fixture common", 2020, locale), "fixture-001")
        }
        val journal = DeltaJournal(context, membership, cipher = DeltaPayloadCipher.device("streamcore.mesh.lab.delta.v1"), databaseName = databaseName)
        try {
            return LabDeltaProtocol.exchange(input, output, listener, binding, slot, ::authorized,
                { scope ->
                    val now = clock()
                    val day = now - now % 86_400_000L
                    facts.map { membership.signLabDelta(scope, it, day, day + 7 * 86_400_000L) }
                },
                { scope -> journal.receiptPage(scope, peer, clock()) { authorized(); true } },
                { scope, id -> journal.hasReceipt(scope, peer, id, clock()) { authorized(); true } },
                { scope, incoming ->
                    authorized()
                    require(incoming.attestation.claim.signer == peer &&
                        incoming.attestation.claim.fact in facts &&
                        incoming.attestation.claim.provenance == Provenance.LOCAL_ANALYSIS &&
                        !incoming.attestation.claim.retracted)
                    journal.enqueue(incoming, ScopedLookup(scope, incoming.attestation.claim.fact.lookup), clock()) {
                        authorized(); true
                    }
                }, if (taskMode) { scope, dataIn, dataOut ->
                    val task = ScopedLookup(scope, LookupKey("mesh-lab-task", MediaType.MOVIE, "Synthetic fixture common", 2020, "en"))
                    TaskReservationLab.exchange(dataIn, dataOut, listener, task, membership.fingerprint, peer,
                        taskAvailable, coordinator, android.os.SystemClock::elapsedRealtime, ::authorized)
                } else null)
        } finally { journal.close() }
    }

    companion object {
        private val labCoordinator = TaskCoordinator()
        fun reset(context: Context, membership: DeviceMembership, peer: String) {
            LabEpochStore(context).resetPeer(peer)
            if (context.getDatabasePath("mesh_lab_deltas_v1").exists()) {
                DeltaJournal(context, membership, cipher = DeltaPayloadCipher.device("streamcore.mesh.lab.delta.v1"), databaseName = "mesh_lab_deltas_v1").use { it.discardSigner(peer) }
            }
        }
    }
}
