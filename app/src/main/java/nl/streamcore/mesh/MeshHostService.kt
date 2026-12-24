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
    @Synchronized private fun leave() { if (held) { held = false; MeshSyncEngine.get(this).release(OWNER) } }

    private fun bundle(uid: Int, msg: Message, reply: Messenger) {
        val op = msg.what; val data = runCatching { Bundle(msg.data).apply { keySet() } }.getOrNull() ?: return
        val id = runCatching { data.getString("id") }.getOrNull()?.takeIf(MeshIpcContract::canonicalUuid) ?: return
        val body = Bundle().apply { putString("id", id); putInt("version", MeshIpcContract.VERSION); putInt("operation", op) }
        fun fields(vararg extra: String) = require(data.keySet() == setOf("id", "version") + extra)
        fun ref() = requireNotNull(data.getString("ref")).also { require(MeshIpcContract.canonicalUuid(it)) }
        val status = runCatching {
            if (data.getInt("version") != MeshIpcContract.VERSION) return@runCatching "INCOMPATIBLE"
            if (op == MeshIpcContract.CAPABILITIES) { fields(); body.putString("capabilities", "bundle-sync"); return@runCatching "OK" }
            if (!grant.bundleAllowed()) return@runCatching "CONSENT_REQUIRED"
            val engine = MeshSyncEngine.get(this)
            when (op) {
                MeshIpcContract.PRESENCE -> { fields(); hold(engine); "OK" }
                MeshIpcContract.DEVICES -> { fields(); body.putStringArrayList("devices", ArrayList(engine.devices())); "OK" }
                MeshIpcContract.SYNC_STATUS -> { fields("ref"); body.putStringArrayList("devices", ArrayList(engine.status(ref()))); "OK" }
                else -> {
                    fields("ref", "targets")
                    val targets = requireNotNull(data.getStringArrayList("targets"))
                    require(targets.size <= 64 && targets.all { Regex("[0-9a-f]{16}").matches(it) })
                    val rows = engine.request(ref(), targets.toSet())
                    if (rows == null) "NO_DEVICE" else { hold(engine); body.putStringArrayList("devices", ArrayList(rows)); "OK" }
                }
            }
        }.getOrElse { if (it is IllegalArgumentException) "INVALID" else "FAILED" }
        body.putString("status", status)
        if (grant.authorized(uid)) runCatching { reply.send(Message.obtain(null, MeshIpcContract.RESPONSE).apply { this.data = body }) }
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
