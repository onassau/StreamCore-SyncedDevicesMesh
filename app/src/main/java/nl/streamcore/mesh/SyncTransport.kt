package nl.streamcore.mesh

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

/** Replaceable reachability only. Authentication, scope and protocol always stay in the engine. */
internal interface SyncTransport {
    fun start(sink: SyncSink)
    /** Called periodically while active; repairs listeners after network changes. */
    fun refresh() = Unit
    /** False when this device has no usable network, so the reason can be shown. */
    fun available() = true
    /** Look for devices once; called only while deliveries are waiting. */
    fun discover()
    fun stop()
}
internal interface SyncSink {
    fun server(): SSLServerSocket
    /** Where paired devices answered before. Only a hint, like every other endpoint. */
    fun remembered(): List<Pair<String, Int>> = emptyList()
    /** Something waits for another device, so every sign of one counts. */
    fun waiting(): Boolean = true
    fun accepted(socket: SSLSocket, allowed: () -> Boolean)
    fun reachable(endpoint: String, address: InetAddress, port: Int, allowed: () -> Boolean, open: () -> Socket)
}

/** LAN adapter: numeric private IPv4 on the same Wi-Fi/Ethernet subnet, no VPN, mobile data, DNS or
 * public endpoint. Three ways to meet, because routers and Android versions differ in what they let
 * through: DNS-SD, one small subnet broadcast, and the address where a paired device answered before.
 * All of them only give an unauthenticated hint; the pinned TLS session decides. */
internal class LanSyncTransport(private val context: Context) : SyncTransport {
    private val lan = LocalLan(context)
    private val main = Handler(Looper.getMainLooper())
    private class Listener(val server: SSLServerSocket, val advertisement: LanAdvertisement)
    private val listeners = mutableMapOf<LanInterface, Listener>()
    private var sink: SyncSink? = null
    private var discovery: LanDiscovery? = null
    private var beacon: LanBeacon? = null
    /** Without it many phones and tablets drop multicast and broadcast packets while on Wi-Fi. With it every such packet in
     * the home wakes the processor, so with a dark screen it is only held while something waits. A paired device still gets
     * through: it calls the address where this one answered before, and this one tells it when that changes. */
    private val multicast = (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager)
        ?.createMulticastLock("streamcore-mesh")?.apply { setReferenceCounted(false) }

    private val power = context.getSystemService(android.os.PowerManager::class.java)
    private var started = false

    override fun available() = runCatching { lan.interfaces().isNotEmpty() }.getOrDefault(false)
    @Synchronized override fun start(sink: SyncSink) { this.sink = sink; refresh() }
    @Synchronized override fun refresh() {
        val target = sink ?: return
        val current = runCatching { lan.interfaces() }.getOrDefault(emptyList())
        val listen = current.isNotEmpty() && (power?.isInteractive != false || target.waiting())
        runCatching { if (!listen) { if (multicast?.isHeld == true) multicast.release() } else if (multicast?.isHeld == false) multicast.acquire() }
        if (beacon == null) beacon = runCatching { LanBeacon({ address -> interfaceFor(address) }, ::port, ::found).also { it.start() } }.getOrNull()
        (listeners.keys - current.toSet()).forEach(::close)
        val before = listeners.keys.toSet()
        for (iface in current) if (listeners[iface]?.server?.isClosed != false) runCatching {
            val server = target.server()
            try {
                // A fixed port keeps a remembered address usable; any free port works as well.
                if (runCatching { server.bind(InetSocketAddress(iface.address, LanBeacon.PORT), 4) }.isFailure)
                    server.bind(InetSocketAddress(iface.address, 0), 4)
                listeners[iface] = Listener(server, LanAdvertisement(context, server.localPort) {})
            } catch (e: Exception) { server.close(); throw e }
            thread(name = "mesh-listen", isDaemon = true) {
                while (!server.isClosed) {
                    val socket = try { server.accept() as SSLSocket } catch (_: Exception) { if (server.isClosed) break else continue }
                    if (iface.allows(socket.inetAddress)) target.accepted(socket) { lan.current(iface) && iface.allows(socket.inetAddress) }
                    else runCatching { socket.close() }
                }
            }
        }
        // Another network or address: the paired devices only know the former one.
        if (started && listeners.keys.any { it !in before }) discover()
        if (listeners.isNotEmpty()) started = true
    }
    private fun interfaceFor(address: InetAddress) = runCatching { lan.interfaces() }.getOrDefault(emptyList()).firstOrNull { it.allows(address) }
    @Synchronized private fun port(iface: LanInterface): Int? = listeners[iface]?.server?.takeIf { !it.isClosed }?.localPort
    private fun found(address: InetAddress, port: Int) {
        val target = sink ?: return
        val iface = interfaceFor(address) ?: return
        target.reachable(address.hostAddress + ":" + port, address, port, { lan.current(iface) && iface.allows(address) }) {
            iface.network.socketFactory.createSocket().apply {
                try { bind(InetSocketAddress(iface.address, 0)) } catch (e: Exception) { close(); throw e }
            }
        }
    }
    private fun close(iface: LanInterface) { listeners.remove(iface)?.let { runCatching { it.advertisement.close() }; runCatching { it.server.close() } } }

    override fun discover() { thread(name = "mesh-seek", isDaemon = true) {
        for ((host, port) in sink?.remembered().orEmpty()) LanAddresses.parse(host)?.let { found(it, port) }
        beacon?.ask(runCatching { lan.interfaces() }.getOrDefault(emptyList()))
    }; main.post {
        synchronized(this) {
            if (sink == null) return@synchronized
            if (discovery != null) return@synchronized
            val interfaces = runCatching { lan.interfaces() }.getOrDefault(emptyList())
            if (interfaces.isEmpty()) return@synchronized
            val own = listeners.values.map { it.advertisement.name }.toSet()
            discovery = LanDiscovery(context, { address -> interfaces.any { it.allows(address) } }, { hints ->
                hints.filter { it.name !in own }.forEach { hint ->
                    LanAddresses.parse(hint.address)?.let { found(it, hint.port) }
                }
            }, { synchronized(this) { discovery = null } }).also { it.start() }
        }
    } }
    @Synchronized override fun stop() {
        sink = null; started = false
        listeners.keys.toList().forEach(::close)
        beacon?.close(); beacon = null
        runCatching { multicast?.release() }
        main.post { synchronized(this) { discovery?.close(); discovery = null } }
    }
}
