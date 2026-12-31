package nl.streamcore.mesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom

/** One portable identity from Core. Tokens only have meaning under one per-bundle session key. */
internal data class BundleEntry(val scope: ProviderItemScope, val kind: MediaType, val year: Int,
    val confirmed: Boolean, val namespace: String, val externalId: String) {
    val fact get() = MetadataFact(LookupKey(namespace, kind, scope.itemToken, year, BundleSyncProtocol.LOCALE), externalId)
    init { fact }
    fun encode() = listOf(scope.providerToken, scope.itemToken, kind.name, year.toString(),
        if (confirmed) "CONFIRMED" else "RELATED", namespace, externalId).joinToString(":")
    override fun toString() = "BundleEntry(redacted)"
    companion object {
        fun decode(raw: String): BundleEntry {
            val p = raw.split(':')
            require(raw.length <= 400 && p.size == 7 && p[4] in setOf("CONFIRMED", "RELATED"))
            return BundleEntry(ProviderItemScope(p[0], p[1]), MediaType.valueOf(p[2]), p[3].toInt(), p[4] == "CONFIRMED", p[5], p[6])
        }
    }
}
internal data class ApplyCounts(val applied: Int, val same: Int, val conflict: Int, val rejected: Int, val unavailable: Int) {
    init { require(listOf(applied, same, conflict, rejected, unavailable).all { it in 0..BundleSyncProtocol.MAX_ITEMS }) }
    /** Success is only what the receiving Core reported after its own durable transaction. */
    val outcome get() = when {
        conflict > 0 -> SyncState.CONFLICT
        applied > 0 -> SyncState.APPLIED
        same > 0 -> SyncState.SAME
        rejected > 0 -> SyncState.NO_KNOWLEDGE
        else -> SyncState.NO_MATCH
    }
}
internal enum class SyncState { IDLE, PLANNED, WAITING, ACTIVE, SENT, APPLIED, SAME, NO_MATCH, NO_KNOWLEDGE, CONFLICT, FAILED;
    val open get() = this in setOf(PLANNED, WAITING, ACTIVE, SENT)
}
/** Core is not reachable or refused; nothing was applied and the same bundle may be retried. */
internal class HostUnavailable : IOException("Host unavailable")
/** The other device runs a different session version; retrying does not help until it is updated. */
internal class IncompatiblePeer : IOException("Incompatible peer")
/** Whether the user pushed this bundle, and the description that Core sends with it. Opaque here. */
internal class BundleContent(val push: Boolean, val bytes: ByteArray? = null) {
    init { require(bytes == null || push && bytes.size in 1..BundleSyncProtocol.MAX_CONTENT) }
    override fun toString() = "BundleContent(redacted)"
}

/** Core stays the only owner of catalog, scope, evidence and application. */
internal interface BundleHost {
    fun export(ref: String, key: ByteArray): List<BundleEntry>
    fun providers(key: ByteArray, tokens: Set<String>): Set<String>
    fun overlap(key: ByteArray, items: List<ProviderItemScope>): Set<String>
    fun content(ref: String): BundleContent
    fun apply(key: ByteArray, entries: List<BundleEntry>, content: BundleContent): ApplyCounts
}
/** What this device delivers in one session. The number is announced first, the bundle itself is chosen
 * when its turn comes, so something urgent that arrives in the meantime takes the next turn. */
internal interface BundleTurns {
    fun size(): Int
    /** Null when nothing is left; the turn is then empty for the other device. */
    fun next(): String?
    companion object {
        fun of(refs: List<String>) = object : BundleTurns { private val left = ArrayDeque(refs); override fun size() = left.size; override fun next() = left.removeFirstOrNull() }
    }
}
internal class SessionTrust(val authorize: () -> Unit, val sign: (BundleEntry) -> SignedScopedObservation,
    val verify: (SignedScopedObservation, ScopedLookup) -> Boolean)

/** SCB2: both paired devices deliver their queued bundles over one mutually pinned TLS session.
 * Disclosure is stepwise: provider tokens, then item tokens inside common providers, then signed
 * identities for items the receiving Core can access itself. Every bundle uses a fresh key from
 * both nonces, so records from another session, bundle, direction or device pair never verify. The
 * description is authenticated by the pinned session and only follows a non-empty set of records. */
internal object BundleSyncProtocol {
    const val MAX_ITEMS = 64
    const val MAX_PROVIDERS = 16
    const val MAX_BUNDLES = 8
    const val LOCALE = "und"
    const val MAX_CONTENT = 400 * 1024
    private const val MAGIC = 0x53434231
    private const val VERSION = 2
    private const val OK = 0
    private const val UNAVAILABLE = 1
    private val random = SecureRandom()

    fun run(inputStream: InputStream, outputStream: OutputStream, client: Boolean, localId: String, peerId: String,
        host: BundleHost, trust: SessionTrust, refs: BundleTurns, first: Int? = null, state: (String, SyncState) -> Unit) {
        val input = DataInputStream(inputStream); val output = DataOutputStream(outputStream.buffered(4096))
        trust.authorize()
        val nonce = ByteArray(32).also(random::nextBytes)
        fun hello() { output.writeInt(MAGIC); output.writeByte(VERSION); output.write(nonce); output.flush() }
        fun peerHello(): ByteArray {
            // A server has already read the first number to choose the protocol.
            require((first ?: input.readInt()) == MAGIC) { "Unknown protocol" }
            if (input.readUnsignedByte() != VERSION) {
                if (!client) hello() // lets a newer peer see why this ends
                throw IncompatiblePeer()
            }
            return ByteArray(32).also { input.readFully(it) }
        }
        val remote = if (client) { hello(); peerHello() } else peerHello().also { hello() }
        val order = if (client) nonce + remote else remote + nonce
        val pair = if (client) "$localId:$peerId" else "$peerId:$localId"
        val secret = ScopeProbe.hkdf(ByteArray(32), order, "SC-BUNDLE-SYNC-1:$pair".toByteArray(Charsets.US_ASCII))
        try {
            // Always both directions: whoever reconnects also collects what was waiting for it.
            if (client) { send(input, output, secret, "C", host, trust, refs, state); receive(input, output, secret, "S", host, trust) }
            else { receive(input, output, secret, "C", host, trust); send(input, output, secret, "S", host, trust, refs, state) }
        } finally { secret.fill(0); order.fill(0) }
    }
    private fun key(secret: ByteArray, direction: String, index: Int) =
        ScopeProbe.hmac(secret, "SC-BUNDLE-KEY-1:$direction:$index".toByteArray(Charsets.US_ASCII))
    private fun DataInputStream.count(max: Int) = readUnsignedByte().also { require(it <= max) }
    private fun DataInputStream.token() = LabDeltaProtocol.hex(ByteArray(32).also { readFully(it) })
    private fun DataOutputStream.token(value: String) = write(DeltaMerkle.bytes(value))
    private fun DataOutputStream.indices(all: List<String>, present: Set<String>) {
        writeByte(OK); all.forEach { writeByte(if (it in present) 1 else 0) }; flush()
    }
    private fun DataInputStream.indices(size: Int): List<Boolean> {
        if (count(UNAVAILABLE) == UNAVAILABLE) throw HostUnavailable()
        return List(size) { count(1) == 1 }
    }

    private fun send(input: DataInputStream, output: DataOutputStream, secret: ByteArray, direction: String,
        host: BundleHost, trust: SessionTrust, refs: BundleTurns, state: (String, SyncState) -> Unit) {
        val size = refs.size().coerceAtMost(MAX_BUNDLES)
        output.writeByte(size); output.flush()
        for (index in 0 until size) {
            val ref = refs.next()
            // No providers: the same as a bundle that StreamCore no longer knows.
            if (ref == null) { output.writeByte(0); output.flush(); continue }
            val key = key(secret, direction, index)
            try {
                trust.authorize()
                state(ref, SyncState.ACTIVE)
                state(ref, try { sendOne(input, output, key, host, trust, ref) { state(ref, SyncState.SENT) } }
                    catch (_: HostUnavailable) { SyncState.WAITING })
            } finally { key.fill(0) }
        }
    }
    private fun sendOne(input: DataInputStream, output: DataOutputStream, key: ByteArray, host: BundleHost,
        trust: SessionTrust, ref: String, sent: () -> Unit): SyncState {
        val entries = try { host.export(ref, key).also { require(it.size <= MAX_ITEMS) } }
            catch (e: HostUnavailable) { output.writeByte(0); output.flush(); throw e }
        val providers = entries.map { it.scope.providerToken }.distinct()
        require(providers.size <= MAX_PROVIDERS)
        output.writeByte(providers.size); providers.forEach { output.token(it) }; output.flush()
        if (providers.isEmpty()) return SyncState.NO_KNOWLEDGE
        val common = input.indices(providers.size).let { flags -> providers.filterIndexed { i, _ -> flags[i] } }
        val eligible = entries.filter { it.scope.providerToken in common }
        trust.authorize()
        output.writeByte(eligible.size)
        eligible.forEach { output.writeByte(providers.indexOf(it.scope.providerToken)); output.token(it.scope.itemToken) }
        output.flush()
        if (eligible.isEmpty()) return SyncState.NO_MATCH
        val flags = input.indices(eligible.size)
        val overlap = eligible.filterIndexed { i, _ -> flags[i] }
        // Current catalog, scope and confirmation again, immediately before disclosing an identity.
        val current = try { host.export(ref, key).toSet() } catch (e: HostUnavailable) { output.writeByte(0); output.flush(); throw e }
        val records = overlap.filter { it in current }
        val content = if (records.isEmpty()) null else try { host.content(ref) } catch (e: HostUnavailable) { output.writeByte(0); output.flush(); throw e }
        trust.authorize()
        output.writeByte(records.size)
        records.forEach { entry ->
            val bytes = ScopedDeltaWire.encode(trust.sign(entry))
            output.writeShort(bytes.size); output.write(bytes)
        }
        if (content != null) {
            output.writeByte(if (content.push) 1 else 0); output.writeInt(content.bytes?.size ?: 0); content.bytes?.let(output::write)
        }
        output.flush()
        if (records.isEmpty()) return SyncState.NO_MATCH
        sent()
        if (input.count(UNAVAILABLE) == UNAVAILABLE) throw HostUnavailable()
        val counts = ApplyCounts(input.count(MAX_ITEMS), input.count(MAX_ITEMS), input.count(MAX_ITEMS), input.count(MAX_ITEMS), input.count(MAX_ITEMS))
        trust.authorize()
        return counts.outcome
    }

    private fun receive(input: DataInputStream, output: DataOutputStream, secret: ByteArray, direction: String,
        host: BundleHost, trust: SessionTrust) {
        repeat(input.count(MAX_BUNDLES)) { index ->
            val key = key(secret, direction, index)
            try { trust.authorize(); receiveOne(input, output, key, host, trust) } finally { key.fill(0) }
        }
    }
    private fun receiveOne(input: DataInputStream, output: DataOutputStream, key: ByteArray, host: BundleHost, trust: SessionTrust) {
        val providers = List(input.count(MAX_PROVIDERS)) { input.token() }
        if (providers.isEmpty()) return
        require(providers.distinct().size == providers.size)
        val common = try { host.providers(key, providers.toSet()) } catch (_: HostUnavailable) { output.writeByte(UNAVAILABLE); output.flush(); return }
        output.indices(providers, common)
        val items = List(input.count(MAX_ITEMS)) { ProviderItemScope(providers[input.count(providers.size - 1)], input.token()) }
        if (items.isEmpty()) return
        require(items.map { it.itemToken }.distinct().size == items.size && items.all { it.providerToken in common })
        val present = try { host.overlap(key, items) } catch (_: HostUnavailable) { output.writeByte(UNAVAILABLE); output.flush(); return }
        output.indices(items.map { it.itemToken }, present)
        val allowed = items.filter { it.itemToken in present }.associateBy { it.itemToken }
        val records = List(input.count(MAX_ITEMS)) {
            val size = input.readUnsignedShort(); require(size in 1..ScopedDeltaWire.MAX_RECORD_BYTES)
            ByteArray(size).also { bytes -> input.readFully(bytes) }
        }
        if (records.isEmpty()) return
        val push = input.count(1) == 1
        val size = input.readInt(); require(size in 0..MAX_CONTENT && (push || size == 0))
        val content = BundleContent(push, if (size == 0) null else ByteArray(size).also { input.readFully(it) })
        trust.authorize()
        val entries = records.map { bytes ->
            val observation = ScopedDeltaWire.decode(bytes)
            val claim = observation.attestation.claim; val lookup = claim.fact.lookup
            val scope = requireNotNull(allowed[observation.attestation.scope.itemToken]) { "Item outside agreed scope" }
            require(!claim.retracted && lookup.locale == LOCALE && lookup.title == scope.itemToken &&
                claim.provenance in setOf(Provenance.HUMAN_CONFIRMATION, Provenance.LOCAL_ANALYSIS))
            require(trust.verify(observation, ScopedLookup(scope, lookup))) { "Invalid signature" }
            BundleEntry(scope, lookup.type, lookup.year, claim.provenance == Provenance.HUMAN_CONFIRMATION, lookup.namespace, claim.fact.externalId)
        }
        require(entries.map { it.scope.itemToken }.distinct().size == entries.size) { "Duplicate item" }
        val counts = try { host.apply(key, entries, content) } catch (_: HostUnavailable) { output.writeByte(UNAVAILABLE); output.flush(); return }
        output.writeByte(OK)
        listOf(counts.applied, counts.same, counts.conflict, counts.rejected, counts.unavailable).forEach { output.writeByte(it) }
        output.flush()
    }
}
