package nl.streamcore.mesh

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

/** Two complete engines with separate Keystore identities, trust, queues and mutual TLS. */
@RunWith(AndroidJUnit4::class)
class MeshSyncEngineDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val run = UUID.randomUUID().toString().take(8)
    private class Core(var ready: Boolean = true) : BundleHost {
        val received = CopyOnWriteArrayList<BundleEntry>(); @Volatile var reachable = true
        /** How long this StreamCore works on one bundle, like a large batch on a slow device. */
        @Volatile var work = 0L
        private fun up() { if (!reachable) throw HostUnavailable() }
        private fun scope(key: ByteArray) = ProviderItemScope(LabDeltaProtocol.hex(ScopeProbe.hmac(key, "p".toByteArray())), LabDeltaProtocol.hex(ScopeProbe.hmac(key, "i".toByteArray())))
        override fun export(ref: String, key: ByteArray): List<BundleEntry> { up(); return if (ready) listOf(BundleEntry(scope(key), MediaType.MOVIE, 2014, true, "fixture", "id-1")) else emptyList() }
        override fun providers(key: ByteArray, tokens: Set<String>): Set<String> { up(); return setOf(scope(key).providerToken).intersect(tokens) }
        override fun overlap(key: ByteArray, items: List<ProviderItemScope>): Set<String> { up(); return items.filter { it == scope(key) }.map { it.itemToken }.toSet() }
        override fun content(ref: String) = BundleContent(true, "text".toByteArray())
        override fun apply(key: ByteArray, entries: List<BundleEntry>, content: BundleContent): ApplyCounts {
            up(); if (work > 0) Thread.sleep(work); val new = received.isEmpty(); if (new) received += entries
            return if (new) ApplyCounts(1, 0, 0, 0, 0) else ApplyCounts(0, 1, 0, 0, 0)
        }
    }
    private class Loopback(private val own: () -> Int, private val other: () -> Int, private val silent: () -> Int, private val bound: (Int) -> Unit) : SyncTransport {
        private var sink: SyncSink? = null; private var server: SSLServerSocket? = null
        private val local = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        override fun start(sink: SyncSink) {
            this.sink = sink
            val s = sink.server().apply { bind(InetSocketAddress(local, 0), 4) }; server = s; bound(s.localPort)
            thread(isDaemon = true) { while (!s.isClosed) { val c = try { s.accept() as SSLSocket } catch (_: Exception) { break }; sink.accepted(c) { true } } }
        }
        override fun discover() { for (p in listOf(silent(), other())) if (p > 0) sink?.reachable("loop:$p", local, p, { true }) { Socket() } }
        override fun stop() { sink = null; server?.close(); bound(0) }
    }
    private inner class Node(val name: String) {
        val alias = "sync-$run-$name"
        val membership = DeviceMembership(context, DeviceIdentity.open("$alias-id"), alias, DeviceIdentity.openTransport("$alias-tls"))
        val core = Core(); @Volatile var port = 0; lateinit var peer: Node
        /** Another address that this device tries, of something that answers but never says anything. */
        @Volatile var silent = 0
        val updates = CopyOnWriteArrayList<String>(); val events = CopyOnWriteArrayList<LiveEvent>(); @Volatile var live = true
        fun engine() = MeshSyncEngine(context, membership, { MeshTlsIdentity.load("$alias-tls") }, OutboundQueue(context, "$alias.db"), core,
            { _, rows -> updates += rows }, {}, { listOf(Loopback({ port }, { peer.port }, { silent }) { port = it }) }, {}, "$alias-contacts", liveAllowed = { live })
        /** Synthetic run: event names only. */
        fun trail() = events.filter { it.type != LiveEventType.DATA }.joinToString { it.type.name + (it.refusal?.let { r -> ":$r" } ?: "") }
        fun state(e: MeshSyncEngine, ref: String) = e.status(ref).singleOrNull()?.split('|')?.get(1)
    }
    private lateinit var a: Node; private lateinit var b: Node
    private val engines = mutableListOf<MeshSyncEngine>()
    private fun MeshSyncEngine.on() = apply { engines += this; acquire("test") }
    private fun until(seconds: Int = 40, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (System.currentTimeMillis() < end) { if (condition()) return; Thread.sleep(100) }
        fail("Condition not reached at line ${Throwable().stackTrace.first { it.methodName !in setOf("until", "until\$default") }.lineNumber}; a=${a.trail()}; b=${b.trail()}")
    }
    private fun pair() {
        val now = System.currentTimeMillis()
        b.membership.accept(a.membership.invitation(now), a.membership.fingerprint, true, now)
        a.membership.accept(b.membership.invitation(now), b.membership.fingerprint, false, now)
    }
    @Before fun setup() { a = Node("a"); b = Node("b"); a.peer = b; b.peer = a }
    @After fun cleanup() {
        engines.forEach { runCatching { it.release("test") } }
        for (n in listOf(a, b)) { context.deleteSharedPreferences(n.alias); context.deleteSharedPreferences(n.alias + "-contacts"); context.deleteDatabase(n.alias + ".db")
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(n.alias + "-id"); deleteEntry(n.alias + "-tls") } }
    }

    @Test fun oneRequestIsDeliveredConfirmedAndIdempotent() {
        pair(); val ea = a.engine().on(); b.engine().on(); until { a.port > 0 && b.port > 0 }
        a.membership.rename(b.membership.fingerprint, "Tablet|\nKelly")
        val ref = UUID.randomUUID().toString()
        assertEquals("PLANNED", ea.request(ref, emptySet())!!.single().split('|')[1])
        until { a.state(ea, ref) == "APPLIED" }
        assertEquals(1, b.core.received.size); assertEquals("TabletKelly", ea.status(ref).single().split('|')[3])
        until { a.updates.any { it.contains("|APPLIED|") } }
        ea.request(ref, emptySet()); until { a.state(ea, ref) == "SAME" }
        assertEquals(1, b.core.received.size)
    }
    /** Both codes were made before either was accepted, so the devices keep different household names. */
    @Test fun crosswisePairedDevicesStillDeliver() {
        val now = System.currentTimeMillis(); val fromA = a.membership.invitation(now); val fromB = b.membership.invitation(now)
        a.membership.accept(fromB, b.membership.fingerprint, true, now); b.membership.accept(fromA, a.membership.fingerprint, true, now)
        assertNotEquals(a.membership.household, b.membership.household)
        val ea = a.engine().on(); b.engine().on(); until { a.port > 0 && b.port > 0 }
        val ref = UUID.randomUUID().toString(); ea.request(ref, emptySet()); until { a.state(ea, ref) == "APPLIED" }
        assertTrue(ea.lastContact(b.membership.fingerprint) > 0)
    }
    @Test fun touchPairingIsMutualRepeatableAndRestoresARevokedDevice() {
        fun touch() {
            val card = TapCard({ b.membership.invitation(System.currentTimeMillis()) }) { b.membership.acceptInPerson(it, System.currentTimeMillis()); true }
            a.membership.acceptInPerson(TapProtocol.read(a.membership.invitation(System.currentTimeMillis()), card::process), System.currentTimeMillis())
        }
        touch(); touch(); assertEquals(a.membership.household, b.membership.household)
        assertEquals(listOf(b.membership.fingerprint), a.membership.peers()); assertEquals(listOf(a.membership.fingerprint), b.membership.peers())
        b.membership.revoke(a.membership.fingerprint); touch(); assertTrue(b.membership.revokedPeers().isEmpty())
        val ea = a.engine().on(); b.engine().on(); until { a.port > 0 && b.port > 0 }
        val ref = UUID.randomUUID().toString(); ea.request(ref, emptySet()); until { a.state(ea, ref) == "APPLIED" }
    }
    @Test fun offlineDeviceReceivesAfterReconnectAndEngineRestart() {
        pair(); var ea = a.engine().on(); val ref = UUID.randomUUID().toString()
        ea.request(ref, emptySet()); Thread.sleep(1500)
        assertTrue(a.state(ea, ref) in setOf("PLANNED", "WAITING"))
        ea.release("test"); ea = a.engine(); assertTrue(ea.pending()); ea.on()
        b.engine().on(); until(70) { a.state(ea, ref) == "APPLIED" }
    }
    @Test fun unavailableReceivingCoreIsNeverSuccessAndResumesLater() {
        pair(); b.core.reachable = false; val ea = a.engine().on(); b.engine().on(); until { a.port > 0 && b.port > 0 }
        val ref = UUID.randomUUID().toString(); ea.request(ref, emptySet()); until { a.state(ea, ref) == "WAITING" }
        assertTrue(b.core.received.isEmpty()); assertTrue(a.updates.none { it.contains("|APPLIED|") })
        b.core.reachable = true; until(70) { a.state(ea, ref) == "APPLIED" }
    }
    @Test fun revokedDeviceGetsAndSendsNothing() {
        pair(); val ea = a.engine().on(); b.engine().on(); until { a.port > 0 && b.port > 0 }
        b.membership.revoke(a.membership.fingerprint)
        val ref = UUID.randomUUID().toString(); ea.request(ref, emptySet()); Thread.sleep(5000)
        assertNotEquals("APPLIED", a.state(ea, ref)); assertTrue(b.core.received.isEmpty())
        val peer = b.membership.fingerprint; a.membership.revoke(peer); ea.revoked(peer)
        assertFalse(ea.pending()); assertNull(ea.request(UUID.randomUUID().toString(), emptySet()))
    }
    @Test fun unpairedDeviceCannotOpenASession() {
        val ea = a.engine().on(); b.engine().on()
        assertNull(ea.request(UUID.randomUUID().toString(), emptySet())); assertTrue(ea.devices().isEmpty())
        val now = System.currentTimeMillis()
        a.membership.accept(b.membership.invitation(now), b.membership.fingerprint, true, now) // one-sided trust only
        val ref = UUID.randomUUID().toString(); ea.request(ref, emptySet()); Thread.sleep(4000)
        assertNotEquals("APPLIED", a.state(ea, ref)); assertTrue(b.core.received.isEmpty())
    }
    /** The complete path: discovery, pinned TLS, room, frames, loss, return and revocation. */
    @Test fun liveRoomConnectsDeliversReconnectsAndEndsWithTrust() {
        pair(); val ea = a.engine().on(); val eb = b.engine().on(); until { a.port > 0 && b.port > 0 }
        ea.live.attach { a.events += it }; eb.live.attach { b.events += it }
        val room = UUID.randomUUID().toString(); val pa = a.membership.fingerprint; val pb = b.membership.fingerprint
        ea.live.open(room, setOf(pb)); until { a.events.any { it.type == LiveEventType.CONNECTED } && b.events.any { it.type == LiveEventType.CONNECTED } }
        val started = System.nanoTime()
        for (i in 1..50) { assertTrue(ea.live.send(room, pb, byteArrayOf(i.toByte()))); until { b.events.count { it.type == LiveEventType.DATA } == i } }
        val each = (System.nanoTime() - started) / 50_000_000; assertTrue("$each ms per frame", each < 250)
        assertTrue(eb.live.send(room, pa, byteArrayOf(7))); until { a.events.any { it.type == LiveEventType.DATA && it.data!![0] == 7.toByte() } }
        // An ordinary delivery works beside the live room.
        val ref = UUID.randomUUID().toString(); ea.request(ref, emptySet()); until { a.state(ea, ref) == "APPLIED" }
        eb.release("test"); until { a.events.lastOrNull()?.type == LiveEventType.DISCONNECTED }
        eb.acquire("test"); until(20) { a.events.lastOrNull()?.type == LiveEventType.CONNECTED && b.events.lastOrNull()?.type == LiveEventType.CONNECTED }
        b.membership.revoke(pa); eb.revoked(pa); until { a.events.lastOrNull()?.type == LiveEventType.DISCONNECTED }
        Thread.sleep(4000); assertFalse(ea.live.send(room, pb, byteArrayOf(1))); assertEquals(LiveEventType.DISCONNECTED, b.events.lastOrNull()?.type)
        assertTrue(a.trail(), a.events.none { it.type == LiveEventType.REFUSED })
    }
    @Test fun liveRoomNeedsConsentOnBothDevices() {
        pair(); b.live = false; val ea = a.engine().on(); val eb = b.engine().on(); until { a.port > 0 && b.port > 0 }
        ea.live.attach { a.events += it }; eb.live.attach { b.events += it }
        ea.live.open(UUID.randomUUID().toString(), setOf(b.membership.fingerprint)); until { a.events.any { it.refusal == LiveRefusal.CONSENT } }
        assertTrue(b.events.isEmpty()); a.live = false; ea.live.open(UUID.randomUUID().toString(), setOf(b.membership.fingerprint)); Thread.sleep(4000)
        assertTrue(a.events.none { it.type == LiveEventType.CONNECTED })
    }
    private fun open(e: MeshSyncEngine, n: Node, refs: List<String>) = refs.count { n.state(e, it) !in setOf("APPLIED", "SAME") }
    /** Time until [ref] is confirmed. The rest keeps its turn afterwards. */
    private fun ask(e: MeshSyncEngine, targets: Set<String> = emptySet()): Double {
        val at = System.nanoTime(); val ref = UUID.randomUUID().toString(); e.request(ref, targets, 2)
        until { e.status(ref).single().split('|')[1] in setOf("APPLIED", "SAME") }
        return ((System.nanoTime() - at) / 1e9).also { android.util.Log.i("MEASURE", "question confirmed after $it s") }
    }
    /** Twenty bundles that keep the other device busy for at least a second each. */
    @Test fun aQuestionDoesNotWaitForWhatThisDeviceIsSending() {
        pair(); b.core.work = 1_000; val ea = a.engine().on(); b.engine().on(); until { a.port > 0 && b.port > 0 }
        val rest = List(20) { UUID.randomUUID().toString() }; rest.forEach { ea.request(it, emptySet()) }; until { open(ea, a, rest) < 20 }
        ask(ea); assertTrue("${open(ea, a, rest)} waiting", open(ea, a, rest) >= 10)
        b.core.work = 0; until(90) { open(ea, a, rest) == 0 }
    }
    @Test fun aQuestionDoesNotWaitForWhatThisDeviceIsReceiving() {
        pair(); a.core.work = 1_000; val ea = a.engine().on(); val eb = b.engine().on(); until { a.port > 0 && b.port > 0 }
        val rest = List(20) { UUID.randomUUID().toString() }; rest.forEach { eb.request(it, emptySet()) }; until { open(eb, b, rest) < 20 }
        ask(ea); assertTrue("${open(eb, b, rest)} waiting", open(eb, b, rest) >= 10)
        a.core.work = 0; until(90) { open(eb, b, rest) == 0 }
    }
    /** A third paired device accepts connections, says nothing, and has a queue of its own. */
    @Test fun aQuestionDoesNotWaitForAnotherDeviceThatStaysAway() {
        val c = Node("c")
        try {
            val now = System.currentTimeMillis(); a.membership.accept(c.membership.invitation(now), c.membership.fingerprint, true, now)
            b.membership.accept(a.membership.invitation(now), a.membership.fingerprint, true, now); a.membership.accept(b.membership.invitation(now), b.membership.fingerprint, false, now)
            java.net.ServerSocket(0, 50, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
                a.silent = server.localPort; val ea = a.engine().on(); b.engine().on(); until { a.port > 0 && b.port > 0 }
                fun only(n: Node) = setOf(MeshSyncEngine.alias(n.membership.fingerprint))
                val rest = List(20) { UUID.randomUUID().toString() }; rest.forEach { ea.request(it, only(c), 2) }; Thread.sleep(2_000)
                val seconds = ask(ea, only(b)); assertTrue("$seconds s", seconds < 15); assertEquals(20, open(ea, a, rest))
            }
        } finally { context.deleteDatabase(c.alias + ".db"); context.deleteSharedPreferences(c.alias); context.deleteSharedPreferences(c.alias + "-contacts")
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(c.alias + "-id"); deleteEntry(c.alias + "-tls") } }
    }
    /** An open room takes the connections to a device; a question for that device still leaves. */
    @Test fun aQuestionDoesNotWaitForARoomThatNobodyEnters() {
        pair(); val ea = a.engine().on(); b.engine().on(); until { a.port > 0 && b.port > 0 }
        ea.live.attach { a.events += it }; b.live = false
        ea.live.open(UUID.randomUUID().toString(), setOf(b.membership.fingerprint)); until { a.events.any { it.type == LiveEventType.REFUSED } }
        ea.live.open(UUID.randomUUID().toString(), setOf(b.membership.fingerprint)); assertTrue(ask(ea) < 15)
    }
    @Test fun queueServesTheMostUrgentFirstAndKeepsWhatWaitedBeforeAnUpdate() {
        val name = "order-$run.db"; val (old, plain, late, urgent) = List(4) { UUID.randomUUID().toString() }
        try {
            // The table as it was until build 22.
            context.openOrCreateDatabase(name, 0, null).use { db ->
                db.execSQL("CREATE TABLE outbound(ref TEXT NOT NULL, peer TEXT NOT NULL, state TEXT NOT NULL, attempts INTEGER NOT NULL, next_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY(ref, peer))")
                db.execSQL("INSERT INTO outbound VALUES('$old','p','WAITING',1,0,1000)"); db.version = 1
            }
            OutboundQueue(context, name).use { q ->
                q.plan(plain, listOf("p"), 1001); q.plan(late, listOf("p"), 1002, 1); q.plan(urgent, listOf("p"), 1003, 2)
                assertEquals(listOf(urgent, late, old, plain), q.due("p", 2000).map { it.ref })
                // Long absence of the device must not cost the question its place, and a failure keeps its priority.
                q.state(urgent, "p", SyncState.ACTIVE, 2000); q.state(urgent, "p", SyncState.WAITING, 2001)
                assertEquals(2, q.rows(urgent).single().priority); assertEquals(2001 + 15_000L, q.rows(urgent).single().nextAt)
                // Asked again while the first version was on its way: that result is not the answer to the second.
                q.state(plain, "p", SyncState.ACTIVE, 2002); q.plan(plain, listOf("p"), 2003)
                assertFalse(q.state(plain, "p", SyncState.APPLIED, 2004)); assertEquals(SyncState.PLANNED, q.rows(plain).single().state)
                for (i in 1..OutboundQueue.MAX_REFS) q.plan(UUID.randomUUID().toString(), listOf("p"), 3000L + i)
                assertEquals(1, q.rows(urgent).size); assertTrue(q.rows(old).isEmpty())
            }
        } finally { context.deleteDatabase(name) }
    }
    @Test fun queueStoresNoKnowledgeAndSurvivesReopen() {
        val name = "queue-$run.db"; val ref = UUID.randomUUID().toString()
        try {
            OutboundQueue(context, name).use { q -> q.plan(ref, listOf("p1", "p2"), 1000); q.state(ref, "p1", SyncState.ACTIVE, 1001); q.state(ref, "p2", SyncState.ACTIVE, 1001); q.state(ref, "p2", SyncState.APPLIED, 1001) }
            OutboundQueue(context, name).use { q ->
                assertEquals(1, q.recover(now = 1002)); assertEquals(SyncState.WAITING, q.rows(ref).single { it.peer == "p1" }.state)
                assertEquals(1, q.pending().size); assertTrue(q.due("p1", 1003).isNotEmpty())
                q.state(ref, "p1", SyncState.ACTIVE, 1003); q.state(ref, "p1", SyncState.WAITING, 1004)
                assertTrue(q.due("p1", 1005).isEmpty()); assertTrue(q.due("p1", 1004 + 15_000).isNotEmpty())
                val columns = q.readableDatabase.rawQuery("SELECT * FROM outbound", null).use { it.columnNames.toSet() }
                assertEquals(setOf("ref", "peer", "state", "attempts", "next_at", "updated_at", "priority"), columns)
            }
        } finally { context.deleteDatabase(name) }
    }
}
