package nl.streamcore.mesh

import android.content.Context
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.*
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

/** Most likely reason that a waiting delivery does not progress. */
internal enum class SyncProblem { NO_NETWORK, NOT_FOUND, NOT_TRUSTED, UPDATE, CORE }

/** Automatic delivery between paired devices. Active only while something holds it: a bound Core,
 * a scheduled delivery job, or the user-enabled background availability. All limits are fixed. */
internal class MeshSyncEngine internal constructor(private val context: Context, val membership: DeviceMembership,
    private val identity: () -> MeshTlsIdentity, private val queue: OutboundQueue, private val host: BundleHost,
    private val notifyHost: (String, List<String>) -> Unit, private val releaseHost: () -> Unit,
    private val transports: () -> List<SyncTransport>, private val schedule: (Boolean) -> Unit,
    contactStore: String = "mesh_contacts_v1", private val liveAllowed: () -> Boolean = { true },
    private val invited: (String) -> Unit = {}) {
    private val holders = mutableSetOf<String>()
    private var running: Run? = null
    private val notifier = Executors.newSingleThreadExecutor()
    /** Lasting channels for StreamCore on both devices. Outlives a restart of the network part. */
    val live = LiveHub(invited = { peer -> notifier.execute { runCatching { invited(membership.label(peer)) } } }) { synchronized(this) { running }?.seek() }
    /** The device behind a handle that StreamCore knows. */
    fun peer(alias: String) = peers().firstOrNull { alias(it) == alias }

    init { queue.recover(now = System.currentTimeMillis()) }

    @Synchronized fun acquire(owner: String) {
        holders.add(owner)
        if (running == null) running = Run().also { it.start() }
    }
    @Synchronized fun release(owner: String) {
        if (!holders.remove(owner) || holders.isNotEmpty()) return
        running?.stop(); running = null
        schedule(queue.pending().isNotEmpty())
        notifier.execute { synchronized(this) { if (running == null) releaseHost() } }
    }

    fun peers() = membership.peers().filter { membership.trustedTransportKey(it) != null }
    private fun device(peer: String, state: SyncState, at: Long) = alias(peer) + "|" + state.name + "|" + at + "|" + membership.label(peer)
    fun devices() = peers().map { device(it, SyncState.IDLE, 0) }
    fun status(ref: String): List<String> {
        val trusted = peers().toSet()
        return queue.rows(ref).filter { it.peer in trusted }.map { device(it.peer, it.state, it.updatedAt) }
    }
    /** Durable before returning. Null when no authorized device matches the selection. A higher [priority]
     * goes before everything that already waits and does not wait for a session that is busy with it. */
    fun request(ref: String, targets: Set<String>, priority: Int = 0): List<String>? {
        val selected = peers().filter { targets.isEmpty() || alias(it) in targets }
        if (selected.isEmpty()) return null
        queue.plan(ref, selected, System.currentTimeMillis(), priority)
        schedule(true)
        synchronized(this) { running }?.let { if (priority > 0) it.press(); it.wake() }
        return status(ref)
    }
    /** A device was just paired: look for it now instead of at the next round. */
    fun nudge() { synchronized(this) { running }?.wake() }
    fun pending(): Boolean { val trusted = peers().toSet(); return queue.pending().any { it.peer in trusted } }
    private val contacts = context.getSharedPreferences(contactStore, Context.MODE_PRIVATE)
    /** Shown in this app only, so a user can see why a device stays away. */
    @Volatile var problem: SyncProblem? = null; private set
    fun lastContact(peer: String) = contacts.getLong("at.$peer", 0L)
    private fun contacted(peer: String, address: InetAddress?, port: Int) {
        problem = null
        contacts.edit().putLong("at.$peer", System.currentTimeMillis()).apply { address?.hostAddress?.let { putString("host.$peer", it).putInt("port.$peer", port) } }.apply()
    }
    fun revoked(peer: String) { contacts.edit().remove("at.$peer").remove("host.$peer").remove("port.$peer").apply(); queue.discard(peer); synchronized(this) { running }?.drop(peer) }

    private fun state(ref: String, peer: String, value: SyncState) {
        if (queue.state(ref, peer, value, System.currentTimeMillis())) changed(ref)
    }
    private fun changed(ref: String) = notifier.execute { runCatching { notifyHost(ref, status(ref)) } }

    private inner class Run : SyncSink {
        private val timer = Executors.newSingleThreadScheduledExecutor()
        private val sessions = ThreadPoolExecutor(0, 4 + LiveHub.MAX_CHANNELS, 30, TimeUnit.SECONDS, SynchronousQueue())
        private val adapters = transports()
        private val open = ConcurrentHashMap<ProbeCancellation, String>()
        /** Who answered at an address last time, so a live search does not disturb the others. */
        private val known = ConcurrentHashMap<String, String>()
        private val busy = ConcurrentHashMap.newKeySet<String>()
        private val sending = ConcurrentHashMap.newKeySet<String>()
        /** Bundles that a session has in hand, so two sessions with one device never deliver the same one. */
        private val flying = ConcurrentHashMap.newKeySet<String>()
        private val tried = ConcurrentHashMap<String, Long>()
        private val key = identity()
        @Volatile private var stopped = false

        fun start() {
            timer.execute { adapters.forEach { runCatching { it.start(this) } } }
            timer.scheduleWithFixedDelay({ runCatching { tick() } }, 0, 10, TimeUnit.SECONDS)
            timer.scheduleWithFixedDelay({ runCatching { if (live.searching().isNotEmpty() && live.eager() || pressing()) adapters.forEach { it.discover() } } }, 3, 3, TimeUnit.SECONDS)
        }
        @Volatile private var discovered = 0L
        @Volatile private var pressUntil = 0L
        fun press() { pressUntil = android.os.SystemClock.elapsedRealtime() + OutboundQueue.PRESSING }
        private fun pressing() = android.os.SystemClock.elapsedRealtime() < pressUntil && peers().any(::pressing)
        /** Something that somebody waits for could go to this device now, and no session has it in hand. */
        private fun pressing(peer: String): Boolean {
            val now = System.currentTimeMillis()
            return queue.due(peer, now, OutboundQueue.MAX_REFS).any { it.pressing(now) && "$peer|${it.ref}" !in flying }
        }
        /** Chooses each bundle at its turn: the most urgent first. [urgent]: leave the rest to the session that already delivers. */
        private inner class Turns(private val peer: String, private val urgent: Boolean) : BundleTurns {
            private val taken = mutableSetOf<String>()
            private var current: String? = null
            private fun rows() = queue.due(peer, Long.MAX_VALUE, OutboundQueue.MAX_REFS).filter { row ->
                // Asked again after its turn: that is a new delivery.
                (!urgent || row.priority > 0) && (row.ref !in taken || row.state == SyncState.PLANNED) && "$peer|${row.ref}" !in flying
            }
            override fun size() = rows().size
            override fun next(): String? {
                end()
                current = rows().firstOrNull { flying.add("$peer|${it.ref}") }?.ref
                return current?.also(taken::add)
            }
            /** Anything not confirmed by the receiving Core returns to the queue with back-off. */
            fun end() {
                val ref = current ?: return; current = null
                if (queue.rows(ref).any { it.peer == peer && it.state in setOf(SyncState.ACTIVE, SyncState.SENT) }) state(ref, peer, SyncState.WAITING)
                flying.remove("$peer|$ref")
            }
        }
        private fun tick() {
            if (stopped) return
            adapters.forEach { runCatching { it.refresh() } }
            val now = System.currentTimeMillis(); val trusted = peers().toSet()
            val due = queue.pending().filter { it.peer in trusted && it.nextAt <= now }
            val searching = live.searching().isNotEmpty()
            if (trusted.isEmpty()) return
            // Discovery runs for at most twenty seconds and pauses between rounds. Without own work a
            // device still announces itself now and then, so it collects what waits elsewhere.
            val elapsed = android.os.SystemClock.elapsedRealtime()
            if (due.isNotEmpty() && adapters.none { runCatching { it.available() }.getOrDefault(false) }) problem = SyncProblem.NO_NETWORK
            else if (due.isNotEmpty() && problem in setOf(null, SyncProblem.NO_NETWORK) && due.any { now - it.updatedAt > 12_000 }) problem = SyncProblem.NOT_FOUND
            if (discovered == 0L || elapsed - discovered > (if (searching) 8_000L else if (due.isEmpty()) IDLE else 45_000L) || due.any { it.state == SyncState.PLANNED || it.pressing(now) }) {
                discovered = elapsed
                adapters.forEach { runCatching { it.discover() } }
            }
            due.filter { it.state == SyncState.PLANNED && now - it.updatedAt > 12_000 }.forEach { state(it.ref, it.peer, SyncState.WAITING) }
        }
        fun wake() { tried.clear(); discovered = 0L; runCatching { timer.execute { runCatching { tick() } } } }
        /** A room opened, or a device in it was lost: look at once instead of at the next round. */
        fun seek() { runCatching { timer.execute { runCatching { if (live.searching().isNotEmpty()) adapters.forEach { it.discover() } } } } }
        fun drop(peer: String) { live.drop(peer); open.filterValues { it == peer }.keys.forEach { it.close() } }
        fun stop() {
            stopped = true
            timer.shutdownNow(); live.stop(); open.keys.forEach { it.close() }; sessions.shutdownNow()
            adapters.forEach { runCatching { it.stop() } }
            queue.recover(now = System.currentTimeMillis())
        }

        override fun server(): SSLServerSocket = (key.pairedContext(membership).serverSocketFactory.createServerSocket() as SSLServerSocket).apply {
            enabledProtocols = arrayOf("TLSv1.3"); needClientAuth = true
        }
        override fun waiting() = live.searching().isNotEmpty() || pending()
        override fun remembered() = peers().mapNotNull { p -> contacts.getString("host.$p", null)?.let { it to contacts.getInt("port.$p", LanBeacon.PORT) } }
        override fun accepted(socket: SSLSocket, allowed: () -> Boolean) = submit({ runCatching { socket.close() } }) {
            if (session(allowed, {}) { cancel -> cancel.track(socket).apply { useClientMode = false; needClientAuth = true } }) wake()
        }
        override fun reachable(endpoint: String, address: InetAddress, port: Int, allowed: () -> Boolean, open: () -> Socket) {
            val now = android.os.SystemClock.elapsedRealtime()
            val searching = live.searching()
            val peer = known[endpoint]; val press = peer != null && pressing(peer)
            // A device that is busy with a long delivery still takes a second connection for what cannot wait.
            val slot = if (press && endpoint in busy) "$endpoint!" else endpoint
            val pause = if (press || searching.isNotEmpty() && (peer == null || peer in searching)) LIVE_RETRY else if (pending()) RETRY else IDLE
            if (stopped || peers().isEmpty() || tried[slot]?.let { now - it < pause } == true || !busy.add(slot)) return
            if (tried.size > 64) tried.clear()
            tried[slot] = now
            submit({ busy.remove(slot) }) {
                val more = try {
                    session(allowed, { known[endpoint] = it }, { busy.remove(slot) }) { cancel ->
                        val raw = cancel.track(open())
                        raw.connect(InetSocketAddress(address, port), if (searching.isEmpty()) 8_000 else 4_000)
                        cancel.track(key.pairedContext(membership).socketFactory.createSocket(raw, address.hostAddress, port, true) as SSLSocket).apply { useClientMode = true }
                    }
                } finally { busy.remove(slot) }
                // Only now is this device free for the next connection.
                if (more) wake()
            }
        }
        private fun submit(rejected: () -> Unit, block: () -> Unit) {
            try { sessions.execute { runCatching(block) } } catch (_: RejectedExecutionException) { rejected() }
        }

        /** True when more waits for this device than one session carries. */
        private fun session(allowed: () -> Boolean, identified: (String) -> Unit, settled: () -> Unit = {}, connect: (ProbeCancellation) -> SSLSocket): Boolean {
            val cancel = ProbeCancellation(180_000)
            open[cancel] = ""
            var owner: String? = null; var turns: Turns? = null
            try {
                if (stopped) return false
                val socket = connect(cancel)
                socket.enabledProtocols = arrayOf("TLSv1.3"); socket.soTimeout = 30_000
                try { socket.startHandshake() } catch (e: javax.net.ssl.SSLException) { problem = SyncProblem.NOT_TRUSTED; throw e }
                require(socket.session.protocol == "TLSv1.3")
                val presented = socket.session.peerCertificates.single().publicKey
                val id = requireNotNull(membership.peerForTransport(presented))
                open[cancel] = id; identified(id)
                contacted(id, socket.inetAddress, if (socket.useClientMode) socket.port else contacts.getInt("port.$id", LanBeacon.PORT))
                fun check() {
                    cancel.requireActive(); check(!stopped && allowed())
                    check(membership.trustedTransportKey(id)?.encoded?.contentEquals(presented.encoded) == true)
                }
                fun lasting() { cancel.keep(); socket.tcpNoDelay = true; socket.soTimeout = LiveProtocol.TIMEOUT_MS; settled() }
                val client = socket.useClientMode
                // A room that waits for this device takes its connections, except for what somebody waits for as well.
                if (client && !pressing(id) && liveAllowed() && live.host(id, socket.inputStream, socket.outputStream, ::check, ::lasting, cancel::close)) return false
                val first = if (client) null else java.io.DataInputStream(socket.inputStream).readInt()
                if (first == LiveProtocol.MAGIC) { live.guest(id, socket.inputStream, socket.outputStream, liveAllowed(), ::check, ::lasting, cancel::close); return false }
                val trust = SessionTrust(::check, { membership.signBundle(it, System.currentTimeMillis()) }, { observation, lookup ->
                    val signer = membership.trustedKey(id); val claim = observation.attestation.claim
                    val now = System.currentTimeMillis()
                    // Freshness comes from the session key. Household clocks may differ slightly.
                    // The household name is not a trust decision: devices that scanned each other at the same
                    // moment may keep different ones. The paired signer and this session's tokens are.
                    signer != null && claim.signer == id && claim.observedAt <= now + CLOCK_SKEW &&
                        ScopedObservationCrypto.verify(observation, signer, lookup, claim.household, maxOf(now, claim.observedAt))
                })
                // Both devices may connect at the same moment; one session delivers, the other receives and
                // delivers only what cannot wait for the first one.
                if (sending.add(id)) owner = id
                val brief = owner == null || client && live.wanted(id) != null
                val mine = Turns(id, brief).also { turns = it }
                BundleSyncProtocol.run(socket.inputStream, socket.outputStream, socket.useClientMode, membership.fingerprint, id,
                    host, trust, mine, first) { ref, value -> state(ref, id, value); if (value == SyncState.WAITING) problem = SyncProblem.CORE }
                // More than one bounded batch, or a request made while this session was running.
                mine.end()
                return owner != null && queue.due(id, System.currentTimeMillis(), OutboundQueue.MAX_REFS).any { "$id|${it.ref}" !in flying }
            } catch (e: IncompatiblePeer) {
                problem = SyncProblem.UPDATE
                owner?.let { p -> queue.due(p, Long.MAX_VALUE).forEach { state(it.ref, p, SyncState.FAILED) } }
                throw e
            } finally {
                open.remove(cancel); cancel.close()
                turns?.end(); owner?.let(sending::remove)
            }
        }
    }

    companion object {
        private const val RETRY = 10_000L
        private const val LIVE_RETRY = 2_500L
        private const val IDLE = 5 * 60 * 1000L
        private const val CLOCK_SKEW = 5 * 60 * 1000L
        /** Core sees a stable local handle, never the device identity or its fingerprint. */
        fun alias(peer: String) = MessageDigest.getInstance("SHA-256").digest("SC-MESH-PEER-ALIAS-1:$peer".toByteArray(Charsets.US_ASCII))
            .joinToString("") { "%02x".format(it.toInt() and 255) }.take(16)
        @Volatile private var instance: MeshSyncEngine? = null
        fun get(context: Context): MeshSyncEngine = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                DeviceIdentity.openTransport()
                val membership = DeviceMembership(app, transportKeys = DeviceIdentity.openTransport())
                val client = CoreHostClient(app, MeshHostGrant(app))
                val grant = MeshHostGrant(app)
                MeshSyncEngine(app, membership, { MeshTlsIdentity.load() }, OutboundQueue(app), client, client::progress, client::release,
                    { syncTransports(app) }, { MeshSyncJob.schedule(app, it) },
                    liveAllowed = grant::liveAllowed, invited = { LiveInvitation.show(app, grant, it) }).also { instance = it }
            }
        }
    }
}
