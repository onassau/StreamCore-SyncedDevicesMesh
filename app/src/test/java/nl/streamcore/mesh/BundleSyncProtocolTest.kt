package nl.streamcore.mesh

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class BundleSyncProtocolTest {
    private val keys = List(3) { KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair() }
    private val household = "a".repeat(64)
    private fun id(k: KeyPair) = ObservationCrypto.peerId(k.public)
    private fun tag(key: ByteArray, value: String) = LabDeltaProtocol.hex(ScopeProbe.hmac(key, value.toByteArray()))

    /** Minimal Core: a set of provider/title pairs it can access and the identities it holds. */
    private open inner class Core(val catalog: Set<Pair<String, String>>, val known: Map<Pair<String, String>, Boolean> = emptyMap(),
        val down: Boolean = false, val counts: ApplyCounts? = null, val description: BundleContent = BundleContent(true)) : BundleHost {
        var content: BundleContent? = null
        override fun content(ref: String) = description
        val received = mutableListOf<BundleEntry>()
        var exports = 0
        fun scope(key: ByteArray, item: Pair<String, String>) = ProviderItemScope(tag(key, item.first), tag(key, item.first + "|" + item.second))
        override fun export(ref: String, key: ByteArray): List<BundleEntry> { exports++; return known.map { (item, direct) -> BundleEntry(scope(key, item), MediaType.MOVIE, 2014, direct, "fixture", "id-1") } }
        override fun providers(key: ByteArray, tokens: Set<String>) = catalog.map { tag(key, it.first) }.toSet().intersect(tokens)
        override fun overlap(key: ByteArray, items: List<ProviderItemScope>) = catalog.map { scope(key, it) }.toSet().intersect(items.toSet()).map { it.itemToken }.toSet()
        override fun apply(key: ByteArray, entries: List<BundleEntry>, content: BundleContent): ApplyCounts {
            if (down) throw HostUnavailable()
            this.content = content
            received += entries
            return counts ?: ApplyCounts(entries.size, 0, 0, 0, 0)
        }
    }
    private fun trust(own: KeyPair, peer: KeyPair, signer: KeyPair = own, alive: () -> Boolean = { true }) = SessionTrust({ check(alive()) }, { e ->
        ScopedObservationCrypto.sign(ScopedAttestation(e.scope, Attestation(household, id(own), e.fact,
            if (e.confirmed) Provenance.HUMAN_CONFIRMATION else Provenance.LOCAL_ANALYSIS, 1, 1000)), signer.private)
    }, { o, l -> o.attestation.claim.signer == id(peer) && ScopedObservationCrypto.verify(o, peer.public, l, household, 10) })

    private fun exchange(a: Core, b: Core, refsA: List<String> = listOf("r1"), refsB: List<String> = emptyList(), turns: BundleTurns = BundleTurns.of(refsA),
        trustA: SessionTrust = trust(keys[0], keys[1]), trustB: SessionTrust = trust(keys[1], keys[0]), corrupt: ((ByteArray) -> ByteArray)? = null): Pair<Map<String, List<SyncState>>, Throwable?> {
        val aIn = PipedInputStream(1 shl 16); val bIn = PipedInputStream(1 shl 16)
        val aOut = PipedOutputStream(bIn); val bOut = PipedOutputStream(aIn)
        val out: OutputStream = if (corrupt == null) aOut else object : OutputStream() {
            override fun write(b: Int) = aOut.write(b)
            override fun write(data: ByteArray, off: Int, len: Int) = aOut.write(corrupt(data.copyOfRange(off, off + len)))
            override fun flush() = aOut.flush()
        }
        val states = java.util.Collections.synchronizedMap(linkedMapOf<String, MutableList<SyncState>>())
        val pool = Executors.newFixedThreadPool(2)
        val first = pool.submit<Throwable?> { runCatching { BundleSyncProtocol.run(aIn, out, true, id(keys[0]), id(keys[1]), a, trustA, turns) { r, s -> states.getOrPut(r) { mutableListOf() }.add(s) } }.exceptionOrNull().also { aOut.close() } }
        val second = pool.submit<Throwable?> { runCatching { BundleSyncProtocol.run(bIn, bOut, false, id(keys[1]), id(keys[0]), b, trustB, BundleTurns.of(refsB)) { r, s -> states.getOrPut(r) { mutableListOf() }.add(s) } }.exceptionOrNull().also { bOut.close() } }
        try { val x = first.get(20, TimeUnit.SECONDS); val y = second.get(20, TimeUnit.SECONDS); return states to (y ?: x) } finally { pool.shutdownNow() }
    }
    private val film = "provider-a" to "nl | film"; private val variant = "provider-a" to "en | film"

    @Test fun wholeBundleIsAppliedWithSeparateSentAndAppliedStatesAndTrueProvenance() {
        val b = Core(setOf(film, variant))
        val (states, error) = exchange(Core(setOf(film, variant), mapOf(film to true, variant to false)), b)
        assertNull(error)
        assertEquals(listOf(SyncState.ACTIVE, SyncState.SENT, SyncState.APPLIED), states["r1"])
        assertEquals(2, b.received.size)
        assertEquals(setOf(true, false), b.received.map { it.confirmed }.toSet())
    }
    @Test fun onlyLocallyAccessibleItemsAreDisclosed() {
        val b = Core(setOf(film, "provider-a" to "other"))
        assertNull(exchange(Core(setOf(film), mapOf(film to true, variant to false)), b).second)
        assertEquals(1, b.received.size)
    }
    @Test fun otherProviderReceivesNothingEvenForTheSameTitle() {
        val a = Core(setOf(film), mapOf(film to true)); val b = Core(setOf("provider-b" to film.second))
        val (states, error) = exchange(a, b)
        assertNull(error); assertEquals(SyncState.NO_MATCH, states["r1"]!!.last()); assertTrue(b.received.isEmpty()); assertEquals(1, a.exports)
    }
    @Test fun sameProviderWithoutOverlapChangesNothing() {
        val b = Core(setOf("provider-a" to "different"))
        assertEquals(SyncState.NO_MATCH, exchange(Core(setOf(film), mapOf(film to true)), b).first["r1"]!!.last()); assertTrue(b.received.isEmpty())
    }
    @Test fun missingKnowledgeIsNotReportedAsSuccess() =
        assertEquals(SyncState.NO_KNOWLEDGE, exchange(Core(setOf(film)), Core(setOf(film))).first["r1"]!!.last())
    @Test fun transportDeliveryWithoutCoreCommitStaysPending() =
        assertEquals(listOf(SyncState.ACTIVE, SyncState.SENT, SyncState.WAITING), exchange(Core(setOf(film), mapOf(film to true)), Core(setOf(film), down = true)).first["r1"])
    @Test fun conflictAndDuplicateHaveTheirOwnOutcome() {
        fun result(c: ApplyCounts) = exchange(Core(setOf(film), mapOf(film to true)), Core(setOf(film), counts = c)).first["r1"]!!.last()
        assertEquals(SyncState.SAME, result(ApplyCounts(0, 1, 0, 0, 0)))
        assertEquals(SyncState.CONFLICT, result(ApplyCounts(1, 0, 1, 0, 0)))
        assertEquals(SyncState.NO_KNOWLEDGE, result(ApplyCounts(0, 0, 0, 1, 0)))
        assertEquals(SyncState.NO_MATCH, result(ApplyCounts(0, 0, 0, 0, 1)))
    }
    @Test fun invalidSignatureIsRefusedBeforeCoreSeesIt() {
        val b = Core(setOf(film))
        val (states, error) = exchange(Core(setOf(film), mapOf(film to true)), b, trustA = trust(keys[0], keys[1], signer = keys[2]))
        assertNotNull(error); assertTrue(b.received.isEmpty()); assertNotEquals(SyncState.APPLIED, states["r1"]!!.last())
    }
    @Test fun recordFromAnEarlierSessionIsRefused() {
        var captured: ByteArray? = null
        val normal = Core(setOf(film))
        exchange(Core(setOf(film), mapOf(film to true)), normal) .also { assertEquals(1, normal.received.size) }
        val first = trust(keys[0], keys[1])
        val capture = SessionTrust(first.authorize, { e -> first.sign(e).also { captured = ScopedDeltaWire.encode(it) } }, first.verify)
        exchange(Core(setOf(film), mapOf(film to true)), Core(setOf(film)), trustA = capture)
        val replay = SessionTrust(first.authorize, { ScopedDeltaWire.decode(captured!!) }, first.verify)
        val target = Core(setOf(film))
        val (states, error) = exchange(Core(setOf(film), mapOf(film to true)), target, trustA = replay)
        assertNotNull(error); assertTrue(target.received.isEmpty()); assertNotEquals(SyncState.APPLIED, states["r1"]!!.last())
    }
    @Test fun changedTrafficCannotApplyAnything() {
        val b = Core(setOf(film)); var frames = 0
        val (_, error) = exchange(Core(setOf(film), mapOf(film to true)), b, corrupt = { bytes ->
            if (++frames > 3 && bytes.size > 200) bytes.copyOf().also { it[it.size - 20] = (it[it.size - 20].toInt() xor 1).toByte() } else bytes })
        assertNotNull(error); assertTrue(b.received.isEmpty())
    }
    @Test fun revocationDuringTheSessionStopsDelivery() {
        val b = Core(setOf(film)); var checks = 0
        val (_, error) = exchange(Core(setOf(film), mapOf(film to true)), b, trustB = trust(keys[1], keys[0], alive = { ++checks < 3 }))
        assertNotNull(error); assertTrue(b.received.isEmpty())
    }
    @Test fun bothDevicesDeliverInOneConnection() {
        val a = Core(setOf(film), mapOf(film to true)); val b = Core(setOf(film), mapOf(film to true))
        val (states, error) = exchange(a, b, refsB = listOf("r2"))
        assertNull(error); assertEquals(1, a.received.size); assertEquals(1, b.received.size)
        assertEquals(SyncState.APPLIED, states["r2"]!!.last())
    }
    @Test fun descriptionTravelsOnlyWithAcceptedRecords() {
        val bytes = ByteArray(BundleSyncProtocol.MAX_CONTENT) { it.toByte() }
        val a = Core(setOf(film), mapOf(film to false), description = BundleContent(true, bytes)); val b = Core(setOf(film))
        assertNull(exchange(a, b).second); assertTrue(b.content!!.push); assertArrayEquals(bytes, b.content!!.bytes)
        val elsewhere = Core(setOf("provider-b" to film.second)); exchange(a, elsewhere); assertNull(elsewhere.content)
        val batch = Core(setOf(film)); exchange(Core(setOf(film), mapOf(film to false), description = BundleContent(false)), batch)
        assertFalse(batch.content!!.push); assertNull(batch.content!!.bytes)
        assertTrue(runCatching { BundleContent(true, ByteArray(BundleSyncProtocol.MAX_CONTENT + 1)) }.isFailure)
        assertTrue(runCatching { BundleContent(false, ByteArray(1)) }.isFailure)
    }
    @Test fun anotherSessionVersionIsNamedInsteadOfWaitingForever() {
        for (client in listOf(true, false)) {
            val hello = ByteArrayOutputStream().also { DataOutputStream(it).apply { writeInt(0x53434231); writeByte(1); write(ByteArray(32)) } }.toByteArray()
            val error = runCatching { BundleSyncProtocol.run(hello.inputStream(), ByteArrayOutputStream(), client, id(keys[0]), id(keys[1]), Core(emptySet()), trust(keys[0], keys[1]), BundleTurns.of(listOf("r"))) { _, _ -> } }.exceptionOrNull()
            assertTrue("$error", error is IncompatiblePeer)
        }
    }
    /** The number of bundles is announced first; which ones they are is decided at each turn. */
    @Test fun somethingUrgentTakesTheNextTurnAndAnEmptyTurnIsHarmless() {
        val waiting = ArrayDeque(listOf("slow-1", "slow-2", "slow-3")); var turn = 0
        val turns = object : BundleTurns { override fun size() = 4
            override fun next(): String? { if (turn++ == 1) waiting.addFirst("urgent"); if (turn == 4) return null; return waiting.removeFirst() } }
        val a = Core(setOf(film), mapOf(film to true)); val b = Core(setOf(film), mapOf(film to true))
        val (states, error) = exchange(a, b, refsB = listOf("back"), turns = turns)
        assertNull(error); assertEquals(listOf("slow-1", "urgent", "slow-2"), states.keys.filter { it != "back" })
        assertEquals(3, b.received.size); assertEquals("The other direction still works after it", SyncState.APPLIED, states["back"]!!.last())
    }
    @Test fun tokensDifferPerBundleAndSession() {
        val seen = mutableSetOf<String>()
        val a = object : Core(setOf(film), mapOf(film to true)) {
            override fun export(ref: String, key: ByteArray) = super.export(ref, key).onEach { seen += it.scope.itemToken }
        }
        exchange(a, Core(setOf(film)), listOf("r1", "r2")); exchange(a, Core(setOf(film)), listOf("r1"))
        assertEquals(3, seen.size)
    }
    @Test fun entryTextIsStrictAndRedacted() {
        val e = BundleEntry(ProviderItemScope("a".repeat(64), "b".repeat(64)), MediaType.MOVIE, 2014, true, "fixture", "id-1")
        assertEquals(e, BundleEntry.decode(e.encode())); assertFalse(e.toString().contains("id-1"))
        for (bad in listOf(e.encode() + ":x", e.encode().replace("CONFIRMED", "MANUAL"), e.encode().replace("id-1", "http//x"), "")) assertTrue(runCatching { BundleEntry.decode(bad) }.isFailure)
    }
    @Test fun backoffIsBounded() {
        assertEquals(15_000L, OutboundQueue.backoff(0)); assertEquals(120_000L, OutboundQueue.backoff(8)); assertEquals(120_000L, OutboundQueue.backoff(99))
    }
}
