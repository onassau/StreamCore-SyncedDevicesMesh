package nl.streamcore.mesh

import android.app.Service
import android.content.Intent
import android.os.*

/** Versioned, explicitly paired local Binder endpoint. Synthetic delivery is a separate
 * operation, never a production lookup. No network or provider data in this service. */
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
    override fun onUnbind(intent: Intent?): Boolean { RealHostBridge.clear(); return super.onUnbind(intent) }
    override fun onDestroy() { RealHostBridge.clear(); handler.removeCallbacksAndMessages(null); worker.quitSafely(); super.onDestroy() }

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
