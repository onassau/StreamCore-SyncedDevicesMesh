package nl.streamcore.mesh

import android.app.Service
import android.content.Intent
import android.os.*

/** Versioned, explicitly paired local Binder endpoint. Synthetic delivery is a separate
 * operation. Bundle operations exchange opaque references and states only. */
class MeshHostService : Service() {
    private lateinit var worker: HandlerThread
    private lateinit var handler: Handler
    private lateinit var messenger: Messenger
    private lateinit var grant: MeshHostGrant

    override fun onCreate() {
        super.onCreate()
        grant = MeshHostGrant(this)
        worker = HandlerThread("mesh-host-ipc").apply { start() }
        handler = object : Handler(worker.looper) {
            override fun handleMessage(msg: Message) { receive(msg) }
        }
        messenger = Messenger(handler)
    }
    override fun onBind(intent: Intent?): IBinder? =
        if (intent?.action == MeshIpcContract.DISCOVERY_ACTION) messenger.binder else null
    override fun onUnbind(intent: Intent?): Boolean { RealHostBridge.clear(); leave(); return super.onUnbind(intent) }
    override fun onDestroy() { RealHostBridge.clear(); leave(); handler.removeCallbacksAndMessages(null); worker.quitSafely(); super.onDestroy() }

    @Suppress("DEPRECATION")
    private fun receive(msg: Message) {
        val uid = msg.sendingUid
        if (!grant.authorized(uid)) return
        if (msg.what == RealHostBridge.ANSWER) {
            runCatching { RealHostBridge.answer(uid, msg.data) }; return
        }
        val reply = msg.replyTo ?: return
        // Drop untrusted requests before unparcelling any payload.
        if (!grant.authorized(uid)) return
        if (msg.what in MeshIpcContract.BUNDLE_OPERATIONS) { bundle(uid, msg, reply); return }
        val request = runCatching {
            val data = msg.data
            require(data.keySet() == setOf("version", "id"))
            require(data.get("version") is Int && data.get("id") is String)
            val id = requireNotNull(data.getString("id"))
            require(MeshIpcContract.canonicalUuid(id))
            id to data.getInt("version")
        }.getOrNull() ?: return
        val (id, version) = request
        if (msg.what == RealHostBridge.EXCHANGE && version == MeshIpcContract.VERSION) {
            val session = RealHostBridge.Session(grant, uid, id, reply)
            if (RealHostBridge.begin(session)) {
                if (runCatching { session.announce() }.isFailure) RealHostBridge.finish(session, null)
                return
            }
        }
        val body = Bundle().apply {
            putString("id", id); putInt("version", MeshIpcContract.VERSION); putInt("operation", msg.what)
            when {
                version != MeshIpcContract.VERSION -> putString("status", "INCOMPATIBLE")
                msg.what == MeshIpcContract.Operation.STATUS.what -> {
                    putString("status", "OK")
                    putString("capabilities", "status,synthetic-delivery")
                    putBoolean("ready", false)
                }
                msg.what == MeshHostWire.SYNTHETIC_DELIVERY -> {
                    val records = runCatching { syntheticRecords() }.getOrNull()
                    if (records == null) putString("status", "FAILED") else {
                        putString("status", "OK")
                        putStringArrayList("records", ArrayList(records))
                    }
                }
                else -> putString("status", "REJECTED")
            }
        }
        if (!grant.authorized(uid)) return
        runCatching { reply.send(Message.obtain(null, MeshIpcContract.RESPONSE).apply { data = body }) }
    }

    private var held = false
    @Synchronized private fun hold(engine: MeshSyncEngine) { if (!held) { held = true; engine.acquire(OWNER) } }
    @Synchronized private fun leave() { attached?.live?.detach(); attached = null; if (held) { held = false; MeshSyncEngine.get(this).release(OWNER) } }

    private fun bundle(uid: Int, msg: Message, reply: Messenger) {
        val op = msg.what; val data = runCatching { Bundle(msg.data).apply { keySet() } }.getOrNull() ?: return
        val id = runCatching { data.getString("id") }.getOrNull()?.takeIf(MeshIpcContract::canonicalUuid) ?: return
        val body = Bundle().apply { putString("id", id); putInt("version", MeshIpcContract.VERSION); putInt("operation", op) }
        fun fields(vararg extra: String) = require(data.keySet() == setOf("id", "version") + extra)
        fun ref() = requireNotNull(data.getString("ref")).also { require(MeshIpcContract.canonicalUuid(it)) }
        val status = runCatching {
            if (data.getInt("version") != MeshIpcContract.VERSION) return@runCatching "INCOMPATIBLE"
            if (op == MeshIpcContract.CAPABILITIES) { fields(); body.putString("capabilities", "bundle-sync,live"); return@runCatching "OK" }
            if (!(if (op >= MeshIpcContract.LIVE_ATTACH) grant.liveAllowed() else grant.bundleAllowed())) return@runCatching "CONSENT_REQUIRED"
            val engine = MeshSyncEngine.get(this)
            fun room() = requireNotNull(data.getString("room")).also { require(MeshIpcContract.canonicalUuid(it)) }
            fun peers(names: List<String>) = names.also { require(it.size <= LiveHub.MAX_CHANNELS && it.all(alias::matches)) }.mapNotNull(engine::peer)
            when (op) {
                MeshIpcContract.PRESENCE -> { fields(); hold(engine); "OK" }
                MeshIpcContract.DEVICES -> { fields(); body.putStringArrayList("devices", ArrayList(engine.devices())); "OK" }
                MeshIpcContract.SYNC_STATUS -> { fields("ref"); body.putStringArrayList("devices", ArrayList(engine.status(ref()))); "OK" }
                MeshIpcContract.LIVE_ATTACH -> { fields(); hold(engine); attached = engine; LiveInvitation.clear(this); engine.live.attach { event(uid, reply, engine, it) }; "OK" }
                MeshIpcContract.LIVE_OPEN -> {
                    fields("room", "targets")
                    val targets = peers(requireNotNull(data.getStringArrayList("targets"))).toSet()
                    if (targets.isEmpty()) "NO_DEVICE" else { hold(engine); engine.live.open(room(), targets); "OK" }
                }
                MeshIpcContract.LIVE_SEND -> {
                    fields("room", "peer", "data")
                    val frame = requireNotNull(data.getByteArray("data")); require(frame.size in 1..LiveProtocol.MAX_FRAME)
                    val peer = peers(listOf(requireNotNull(data.getString("peer")))).singleOrNull()
                    if (peer != null && engine.live.send(room(), peer, frame)) "OK" else "NO_DEVICE"
                }
                MeshIpcContract.LIVE_CLOSE -> { fields("room"); engine.live.close(room()); "OK" }
                else -> {
                    // An older StreamCore does not send a priority.
                    val ranked = data.containsKey("priority")
                    if (ranked) fields("ref", "targets", "priority") else fields("ref", "targets")
                    val priority = if (ranked) data.getInt("priority", -1).also { require(it in 0..MeshIpcContract.MAX_PRIORITY) } else 0
                    val targets = requireNotNull(data.getStringArrayList("targets"))
                    require(targets.size <= 64 && targets.all(alias::matches))
                    val rows = engine.request(ref(), targets.toSet(), priority)
                    if (rows == null) "NO_DEVICE" else { hold(engine); body.putStringArrayList("devices", ArrayList(rows)); "OK" }
                }
            }
        }.getOrElse { if (it is IllegalArgumentException) "INVALID" else "FAILED" }
        body.putString("status", status)
        if (grant.authorized(uid)) runCatching { reply.send(Message.obtain(null, MeshIpcContract.RESPONSE).apply { this.data = body }) }
    }
    private val alias = Regex("[0-9a-f]{16}")
    @Volatile private var attached: MeshSyncEngine? = null
    /** Failing here means StreamCore is gone; the hub then keeps what arrives for a short time. */
    private fun event(uid: Int, reply: Messenger, engine: MeshSyncEngine, event: LiveEvent) {
        check(grant.authorized(uid) && grant.liveAllowed())
        reply.send(Message.obtain(null, MeshIpcContract.LIVE_EVENT).apply { data = Bundle().apply {
            putInt("version", MeshIpcContract.VERSION); putString("event", event.type.name); putString("room", event.room)
            putString("peer", MeshSyncEngine.alias(event.peer)); putString("label", engine.membership.label(event.peer)); putBoolean("inbound", event.inbound)
            event.data?.let { putByteArray("data", it) }; event.refusal?.let { putString("reason", it.name) }
        } })
    }
    private companion object { const val OWNER = "host" }

    private fun syntheticRecords(): List<String> {
        if (!getDatabasePath("mesh_lab_deltas_v1").exists()) return emptyList()
        val membership = DeviceMembership(this)
        return DeltaJournal(this, membership, cipher = DeltaPayloadCipher.device("streamcore.mesh.lab.delta.v1"),
            databaseName = "mesh_lab_deltas_v1").use { it.syntheticHostRecords(System.currentTimeMillis()) }
    }
}

internal object MeshHostWire {
    const val SYNTHETIC_DELIVERY = 90
    const val MAX_RECORDS = 16
    private val locales = setOf("en", "nl", "de", "fr", "es", "it", "pt", "sv")
    fun record(event: String, locale: String): String {
        require(DeltaMerkle.validId(event) && locale in locales)
        return "$event:$locale:fixture-001"
    }
}
