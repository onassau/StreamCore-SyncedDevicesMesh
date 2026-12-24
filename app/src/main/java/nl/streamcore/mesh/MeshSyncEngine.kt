package nl.streamcore.mesh

import android.content.Context
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.*
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

/** Automatic delivery between paired devices. Active only while something holds it: a bound Core,
 * a scheduled delivery job, or the user-enabled background availability. All limits are fixed. */
internal class MeshSyncEngine internal constructor(private val context: Context, val membership: DeviceMembership,
    private val identity: () -> MeshTlsIdentity, private val queue: OutboundQueue, private val host: BundleHost,
    private val notifyHost: (String, List<String>) -> Unit, private val releaseHost: () -> Unit,
    private val transports: () -> List<SyncTransport>, private val schedule: (Boolean) -> Unit) {
    private val holders = mutableSetOf<String>()
    private var running: Run? = null
    private val notifier = Executors.newSingleThreadExecutor()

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
    /** Durable before returning. Null when no authorized device matches the selection. */
    fun request(ref: String, targets: Set<String>): List<String>? {
        val selected = peers().filter { targets.isEmpty() || alias(it) in targets }
        if (selected.isEmpty()) return null
        queue.plan(ref, selected, System.currentTimeMillis())
        schedule(true)
        synchronized(this) { running }?.wake()
        return status(ref)
    }
    fun pending(): Boolean { val trusted = peers().toSet(); return queue.pending().any { it.peer in trusted } }
    fun revoked(peer: String) { queue.discard(peer); synchronized(this) { running }?.drop(peer) }

    private fun state(ref: String, peer: String, value: SyncState) {
        if (queue.state(ref, peer, value, System.currentTimeMillis())) changed(ref)
    }
    private fun changed(ref: String) = notifier.execute { runCatching { notifyHost(ref, status(ref)) } }

    private inner class Run : SyncSink {
        private val timer = Executors.newSingleThreadScheduledExecutor()
        private val sessions = ThreadPoolExecutor(0, 4, 30, TimeUnit.SECONDS, SynchronousQueue())
        private val adapters = transports()
        private val live = ConcurrentHashMap<ProbeCancellation, String>()
        private val busy = ConcurrentHashMap.newKeySet<String>()
        private val sending = ConcurrentHashMap.newKeySet<String>()
        private val tried = ConcurrentHashMap<String, Long>()
        private val key = identity()
        @Volatile private var stopped = false

        fun start() {
            timer.execute { adapters.forEach { runCatching { it.start(this) } } }
            timer.scheduleWithFixedDelay({ runCatching { tick() } }, 0, 10, TimeUnit.SECONDS)
        }
        private var discovered = 0L
        private fun tick() {
            if (stopped) return
            adapters.forEach { runCatching { it.refresh() } }
            val now = System.currentTimeMillis(); val trusted = peers().toSet()
            val due = queue.pending().filter { it.peer in trusted && it.nextAt <= now }
            if (due.isEmpty()) return
            // Discovery runs for at most twenty seconds and pauses between rounds.
            val elapsed = android.os.SystemClock.elapsedRealtime()
            if (discovered == 0L || elapsed - discovered > 45_000 || due.any { it.state == SyncState.PLANNED }) {
                discovered = elapsed
                adapters.forEach { runCatching { it.discover() } }
            }
            due.filter { it.state == SyncState.PLANNED && now - it.updatedAt > 12_000 }.forEach { state(it.ref, it.peer, SyncState.WAITING) }
        }
        fun wake() { tried.clear(); runCatching { timer.execute { runCatching { tick() } } } }
        fun drop(peer: String) { live.filterValues { it == peer }.keys.forEach { it.close() } }
        fun stop() {
            stopped = true
            timer.shutdownNow(); live.keys.forEach { it.close() }; sessions.shutdownNow()
            adapters.forEach { runCatching { it.stop() } }
            queue.recover(now = System.currentTimeMillis())
        }

        override fun server(): SSLServerSocket = (key.pairedContext(membership).serverSocketFactory.createServerSocket() as SSLServerSocket).apply {
            enabledProtocols = arrayOf("TLSv1.3"); needClientAuth = true
        }
        override fun accepted(socket: SSLSocket, allowed: () -> Boolean) = submit({ runCatching { socket.close() } }) {
            session(allowed) { cancel -> cancel.track(socket).apply { useClientMode = false; needClientAuth = true } }
        }
        override fun reachable(endpoint: String, address: InetAddress, port: Int, allowed: () -> Boolean, open: () -> Socket) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (stopped || !pending() || now - (tried[endpoint] ?: -RETRY) < RETRY || !busy.add(endpoint)) return
            tried[endpoint] = now
            if (tried.size > 64) tried.clear()
            submit({ busy.remove(endpoint) }) {
                try {
                    session(allowed) { cancel ->
                        val raw = cancel.track(open())
                        raw.connect(InetSocketAddress(address, port), 8_000)
                        cancel.track(key.pairedContext(membership).socketFactory.createSocket(raw, address.hostAddress, port, true) as SSLSocket).apply { useClientMode = true }
                    }
                } finally { busy.remove(endpoint) }
            }
        }
        private fun submit(rejected: () -> Unit, block: () -> Unit) {
            try { sessions.execute { runCatching(block) } } catch (_: RejectedExecutionException) { rejected() }
        }

        private fun session(allowed: () -> Boolean, open: (ProbeCancellation) -> SSLSocket) {
            val cancel = ProbeCancellation(60_000)
            live[cancel] = ""
            var owner: String? = null
            try {
                if (stopped) return
                val socket = open(cancel)
                socket.enabledProtocols = arrayOf("TLSv1.3"); socket.soTimeout = 30_000
                socket.startHandshake()
                require(socket.session.protocol == "TLSv1.3")
                val presented = socket.session.peerCertificates.single().publicKey
                val id = requireNotNull(membership.peerForTransport(presented))
                live[cancel] = id
                val trust = SessionTrust({
                    cancel.requireActive(); check(!stopped && allowed())
                    check(membership.trustedTransportKey(id)?.encoded?.contentEquals(presented.encoded) == true)
                }, { membership.signBundle(it, System.currentTimeMillis()) }, { observation, lookup ->
                    val signer = membership.trustedKey(id); val claim = observation.attestation.claim
                    val now = System.currentTimeMillis()
                    // Freshness comes from the session key. Household clocks may differ slightly.
                    signer != null && claim.signer == id && claim.observedAt <= now + CLOCK_SKEW &&
                        ScopedObservationCrypto.verify(observation, signer, lookup, membership.household, maxOf(now, claim.observedAt))
                })
                // Both devices may connect at the same moment; one session delivers, the other only receives.
                if (sending.add(id)) owner = id
                val refs = if (owner == null) emptyList() else queue.due(id, System.currentTimeMillis()).map { it.ref }
                BundleSyncProtocol.run(socket.inputStream, socket.outputStream, socket.useClientMode, membership.fingerprint, id,
                    host, trust, refs) { ref, value -> state(ref, id, value) }
                // More than one bounded batch, or a request made while this session was running.
                if (owner != null && queue.due(id, System.currentTimeMillis()).isNotEmpty()) wake()
            } finally {
                live.remove(cancel); cancel.close()
                // Anything not confirmed by the receiving Core returns to the queue with back-off.
                owner?.let { p -> sending.remove(p); queue.pending().filter { it.peer == p && it.state in setOf(SyncState.ACTIVE, SyncState.SENT) }.forEach { state(it.ref, p, SyncState.WAITING) } }
            }
        }
    }

    companion object {
        private const val RETRY = 10_000L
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
                MeshSyncEngine(app, membership, { MeshTlsIdentity.load() }, OutboundQueue(app), client, client::progress, client::release,
                    { syncTransports(app) }, { MeshSyncJob.schedule(app, it) }).also { instance = it }
            }
        }
    }
}
