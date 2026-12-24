package nl.streamcore.mesh

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.*
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Mesh side of the generic Core host contract. Calls block a worker thread, never the UI, and end
 * in HostUnavailable when Core is absent, revoked, changed, busy or too slow. */
internal class CoreHostClient(context: Context, private val grant: MeshHostGrant) : BundleHost, AutoCloseable {
    private val app = context.applicationContext
    private val replies = HandlerThread("mesh-core-client").apply { start() }
    private val waiting = ConcurrentHashMap<String, CompletableFuture<Bundle>>()
    private data class Link(val host: MeshHostGrant.Host, val connection: ServiceConnection, val remote: CompletableFuture<Messenger>)
    private var link: Link? = null
    private val inbox = Messenger(object : Handler(replies.looper) {
        override fun handleMessage(msg: Message) {
            if (msg.what != RESPONSE || !grant.authorized(msg.sendingUid)) return
            runCatching { msg.data.getString("id")?.let { waiting.remove(it)?.complete(msg.data) } }
        }
    })

    @Synchronized private fun remote(): CompletableFuture<Messenger> {
        val host = grant.current() ?: throw HostUnavailable()
        link?.takeIf { it.host == host && !it.remote.isCompletedExceptionally }?.let { return it.remote }
        release()
        val service = app.packageManager.queryIntentServices(Intent(ACTION).setPackage(host.packageName), 0)
            .mapNotNull { it.serviceInfo }.singleOrNull { it.packageName == host.packageName && it.exported && it.enabled } ?: throw HostUnavailable()
        val component = ComponentName(service.packageName, service.name)
        val remote = CompletableFuture<Messenger>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (name == component && grant.current() == host) remote.complete(Messenger(binder)) else remote.completeExceptionally(HostUnavailable())
            }
            override fun onServiceDisconnected(name: ComponentName) {
                synchronized(this@CoreHostClient) { if (link?.remote === remote) release() }
                waiting.values.forEach { it.completeExceptionally(HostUnavailable()) }; waiting.clear()
            }
            override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)
            override fun onNullBinding(name: ComponentName) { remote.completeExceptionally(HostUnavailable()) }
        }
        link = Link(host, connection, remote)
        if (!runCatching { app.bindService(Intent(ACTION).setComponent(component), connection, Context.BIND_AUTO_CREATE) }.getOrDefault(false)) {
            release(); throw HostUnavailable()
        }
        return remote
    }
    @Synchronized fun release() { link?.let { runCatching { app.unbindService(it.connection) } }; link = null }
    override fun close() { release(); replies.quitSafely() }

    private class Unsupported : Exception()
    private fun call(op: Int, fields: Bundle, unsupported: Boolean = false): Bundle {
        check(Looper.myLooper() != Looper.getMainLooper())
        val id = UUID.randomUUID().toString()
        val answer = CompletableFuture<Bundle>()
        try {
            val target = remote().get(8, TimeUnit.SECONDS)
            waiting[id] = answer
            target.send(Message.obtain(null, op).apply { replyTo = inbox; data = fields.apply { putString("id", id); putInt("version", VERSION) } })
            val data = answer.get(28, TimeUnit.SECONDS)
            if (unsupported && data.getInt("operation") == op && data.getString("status") == "REJECTED") throw Unsupported()
            if (data.getInt("operation") != op || data.getInt("version") != VERSION || data.getString("status") != "OK") throw HostUnavailable()
            return data
        } catch (e: InterruptedException) { Thread.currentThread().interrupt(); throw HostUnavailable() }
        catch (e: Unsupported) { throw e }
        catch (_: Exception) { throw HostUnavailable() }
        finally { waiting.remove(id) }
    }
    private fun <T> parse(block: () -> T): T = try { block() } catch (_: IllegalArgumentException) { throw HostUnavailable() }
    private fun keyed(key: ByteArray) = Bundle().apply { putByteArray("key", key.copyOf()) }
    override fun export(ref: String, key: ByteArray) = call(EXPORT, keyed(key).apply { putString("ref", ref) }).let { b ->
        parse { requireNotNull(b.getStringArrayList("entries")).also { require(it.size <= BundleSyncProtocol.MAX_ITEMS) }.map(BundleEntry::decode) } }
    override fun providers(key: ByteArray, tokens: Set<String>) = call(PROVIDERS, keyed(key).apply { putStringArrayList("providers", ArrayList(tokens)) }).let { b ->
        parse { requireNotNull(b.getStringArrayList("providers")).toSet().also { require(tokens.containsAll(it)) } } }
    override fun overlap(key: ByteArray, items: List<ProviderItemScope>) = call(OVERLAP, keyed(key).apply {
        putStringArrayList("items", ArrayList(items.map { it.providerToken + ":" + it.itemToken })) }).let { b ->
        parse { requireNotNull(b.getStringArrayList("items")).toSet().also { found -> require(items.map { it.itemToken }.containsAll(found)) } } }
    /** A StreamCore from before 0.6.19 does not know this; the identity alone is still delivered. */
    override fun content(ref: String): BundleContent = try {
        val b = call(CONTENT, Bundle().apply { putString("ref", ref) }, unsupported = true)
        BundleContent(b.getBoolean("push"), b.getByteArray("content"))
    } catch (_: Unsupported) { BundleContent(true) } catch (_: IllegalArgumentException) { throw HostUnavailable() }
    override fun apply(key: ByteArray, entries: List<BundleEntry>, content: BundleContent): ApplyCounts {
        fun fields() = keyed(key).apply { putStringArrayList("entries", ArrayList(entries.map { it.encode() })) }
        return counts(try {
            call(APPLY_CONTENT, fields().apply { putBoolean("push", content.push); content.bytes?.let { putByteArray("content", it) } }, unsupported = true)
        } catch (_: Unsupported) { call(APPLY, fields()) })
    }
    private fun counts(b: Bundle): ApplyCounts =
        parse { ApplyCounts(b.getInt("applied", -1), b.getInt("same", -1), b.getInt("conflict", -1), b.getInt("rejected", -1), b.getInt("unavailable", -1)) }
    fun progress(ref: String, devices: List<String>) { call(PROGRESS, Bundle().apply { putString("ref", ref); putStringArrayList("devices", ArrayList(devices)) }) }

    companion object {
        const val ACTION = "nl.streamcore.action.KNOWLEDGE_HOST"
        const val VERSION = 1
        const val RESPONSE = 120
        const val EXPORT = 121
        const val PROVIDERS = 122
        const val OVERLAP = 123
        const val APPLY = 124
        const val PROGRESS = 125
        const val CONTENT = 126
        const val APPLY_CONTENT = 127
    }
}
