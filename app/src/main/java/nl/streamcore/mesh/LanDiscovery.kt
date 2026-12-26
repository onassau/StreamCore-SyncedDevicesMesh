package nl.streamcore.mesh

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import java.io.Closeable
import java.net.InetAddress
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** DNS-SD is a replaceable discovery adapter: an endpoint hint is NEVER authenticated. */
internal object DiscoveryPolicy {
    const val TYPE = "_scmesh._tcp."
    const val MAX_HINTS = 16
    private val label = Regex("scm-[0-9a-f]{16}")
    fun newName(): String = "scm-" + UUID.randomUUID().toString().replace("-", "").take(16)
    fun validName(name: String?) = name != null && label.matches(name)
    fun validType(type: String?) = type?.removeSuffix(".")?.equals(TYPE.removeSuffix("."), ignoreCase = true) == true

    fun hint(name: String?, type: String?, address: InetAddress?, port: Int,
        allowed: (InetAddress) -> Boolean): DiscoveryHint? {
        if (!validName(name) || !validType(type) || address == null || port !in 1..65535 ||
            !LanAddresses.privateAddress(address) || !allowed(address)) return null
        return DiscoveryHint(checkNotNull(name), checkNotNull(address.hostAddress), port)
    }
}

internal fun DiscoveryPolicy.firstHint(name: String?, type: String?, addresses: List<InetAddress>, port: Int,
    allowed: (InetAddress) -> Boolean): DiscoveryHint? = addresses.firstNotNullOfOrNull { hint(name, type, it, port, allowed) }

/** No stable peer ID, provider identifier or claim of trust in this type. */
internal data class DiscoveryHint(val name: String, val address: String, val port: Int)

/** Announce only while an explicitly started one-shot listener is alive.
 * No TXT fields, stable device name, fingerprint, household or catalog data. */
internal class LanAdvertisement(context: Context, port: Int, private val status: (Boolean) -> Unit) : Closeable {
    private val manager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    /** Random per listener; lets this device skip its own announcement. */
    val name = DiscoveryPolicy.newName()
    private val closed = AtomicBoolean(false)
    private val unregistering = AtomicBoolean(false)
    private val unregisterRetried = AtomicBoolean(false)
    private val listener = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) {
            if (closed.get()) unregister() else status(true)
        }
        override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
            if (!closed.get()) status(false)
        }
        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
        override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {
            if (unregisterRetried.compareAndSet(false, true)) {
                unregistering.set(false)
                unregister()
            }
        }
    }

    init {
        require(port in 1..65535)
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = DiscoveryPolicy.TYPE
            setPort(port)
        }
        manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }
    private fun unregister() {
        if (unregistering.compareAndSet(false, true)) {
            if (runCatching { manager.unregisterService(listener) }.isFailure) unregistering.set(false)
        }
    }
    override fun close() {
        closed.set(true)
        unregister()
    }
}

/** Main-thread lifecycle, bounded service resolution (one in flight, max 16 attempts).
 * API-29 NSD is OS-global; resolved addresses are independently filtered by the
 * selected current local interface before use. No automatic connections. */
@Suppress("DEPRECATION")
internal class LanDiscovery(context: Context, private val allows: (InetAddress) -> Boolean,
    private val onHints: (List<DiscoveryHint>) -> Unit, private val onFinished: (String) -> Unit) : Closeable {

    private val manager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val main = Handler(Looper.getMainLooper())
    private var closed = false
    private var started = false
    private var attempts = 0
    private var resolving = false
    private var stopRetried = false
    private val seen = linkedSetOf<String>()
    private val live = linkedSetOf<String>()
    private val retried = mutableSetOf<String>()
    private val queue = ArrayDeque<NsdServiceInfo>()
    private val hints = linkedMapOf<String, DiscoveryHint>()
    private val timeout = Runnable { finish("Discovery finished. Select an endpoint or enter it manually.") }

    private val listener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(type: String) { main.post {
            if (closed) stopPlatform() else started = true
        } }
        override fun onStartDiscoveryFailed(type: String, code: Int) { main.post {
            if (!closed) finish("Discovery unavailable. Manual address entry still works.")
        } }
        override fun onStopDiscoveryFailed(type: String, code: Int) { main.post {
            if (!stopRetried) { stopRetried = true; stopPlatform() }
        } }
        override fun onDiscoveryStopped(type: String) { main.post {
            started = false
            if (!closed) finish("Discovery stopped.")
        } }
        override fun onServiceFound(info: NsdServiceInfo) { main.post {
            if (!closed && DiscoveryPolicy.validType(info.serviceType) && DiscoveryPolicy.validName(info.serviceName)) {
                val name = info.serviceName
                if (seen.size < DiscoveryPolicy.MAX_HINTS && seen.add(name)) {
                    live.add(name)
                    queue.addLast(info)
                    resolveNext()
                }
            }
        } }
        override fun onServiceLost(info: NsdServiceInfo) { main.post {
            val name = info.serviceName
            if (!closed && live.remove(name)) {
                hints.remove(name)
                publish()
            }
        } }
    }

    fun start() {
        check(Looper.myLooper() == Looper.getMainLooper() && !closed && !started)
        main.postDelayed(timeout, 20_000)
        try {
            manager.discoverServices(DiscoveryPolicy.TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            started = true
        } catch (_: Exception) { finish("Discovery unavailable. Manual address entry still works.") }
    }

    private fun publish() {
        if (!closed) onHints(hints.values.distinctBy { it.address to it.port }.take(DiscoveryPolicy.MAX_HINTS))
    }

    private fun resolveNext() {
        if (closed || resolving || attempts >= DiscoveryPolicy.MAX_HINTS) return
        while (queue.isNotEmpty()) {
            val info = queue.removeFirst()
            val found = info
            val name = info.serviceName
            if (name !in live) continue
            resolving = true
            attempts++
            val resolver = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, code: Int) { main.post {
                    resolving = false
                    // Android resolves one service at a time for all apps together; try again shortly.
                    if (!closed && retried.add(name)) main.postDelayed({ if (!closed && name in live) { queue.addLast(found); resolveNext() } }, 1_500)
                    resolveNext()
                } }
                override fun onServiceResolved(resolved: NsdServiceInfo) { main.post {
                    resolving = false
                    if (!closed && name in live && resolved.serviceName == name) {
                        // Newer Android versions list IPv6 first; any usable address of the device is enough.
                        val addresses = if (android.os.Build.VERSION.SDK_INT >= 34) resolved.hostAddresses else listOfNotNull(resolved.host)
                        DiscoveryPolicy.firstHint(name, resolved.serviceType, addresses, resolved.port, allows)?.let { hints[name] = it }
                        publish()
                    }
                    resolveNext()
                } }
            }
            try { manager.resolveService(info, resolver) } catch (_: Exception) {
                resolving = false
                continue
            }
            return
        }
    }

    private fun stopPlatform() {
        runCatching { manager.stopServiceDiscovery(listener) }
    }
    private fun finish(message: String) {
        if (closed) return
        close()
        onFinished(message)
    }
    override fun close() {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed) return
        closed = true
        main.removeCallbacks(timeout)
        queue.clear()
        live.clear()
        hints.clear()
        if (started) stopPlatform()
        // API 29 has no resolve cancellation; late callbacks are ignored.
    }
}
