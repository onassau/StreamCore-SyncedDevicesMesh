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
    /** Look for devices once; called only while deliveries are waiting. */
    fun discover()
    fun stop()
}
internal interface SyncSink {
    fun server(): SSLServerSocket
    fun accepted(socket: SSLSocket, allowed: () -> Boolean)
    fun reachable(endpoint: String, address: InetAddress, port: Int, allowed: () -> Boolean, open: () -> Socket)
}

/** Existing NSD/LAN adapter: numeric private IPv4 on the same Wi-Fi/Ethernet subnet, no VPN,
 * mobile data, DNS or public endpoint. The advertised name is random for every listener. */
internal class LanSyncTransport(private val context: Context) : SyncTransport {
    private val lan = LocalLan(context)
    private val main = Handler(Looper.getMainLooper())
    private class Listener(val server: SSLServerSocket, val advertisement: LanAdvertisement)
    private val listeners = mutableMapOf<LanInterface, Listener>()
    private var sink: SyncSink? = null
    private var discovery: LanDiscovery? = null

    @Synchronized override fun start(sink: SyncSink) { this.sink = sink; refresh() }
    @Synchronized override fun refresh() {
        val target = sink ?: return
        val current = runCatching { lan.interfaces() }.getOrDefault(emptyList())
        (listeners.keys - current.toSet()).forEach(::close)
        for (iface in current) if (listeners[iface]?.server?.isClosed != false) runCatching {
            val server = target.server()
            try {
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
    }
    private fun close(iface: LanInterface) { listeners.remove(iface)?.let { runCatching { it.advertisement.close() }; runCatching { it.server.close() } } }

    override fun discover() { main.post {
        synchronized(this) {
            val target = sink ?: return@synchronized
            if (discovery != null) return@synchronized
            val interfaces = runCatching { lan.interfaces() }.getOrDefault(emptyList())
            if (interfaces.isEmpty()) return@synchronized
            val own = listeners.values.map { it.advertisement.name }.toSet()
            discovery = LanDiscovery(context, { address -> interfaces.any { it.allows(address) } }, { hints ->
                hints.filter { it.name !in own }.forEach { hint ->
                    val address = LanAddresses.parse(hint.address) ?: return@forEach
                    val iface = interfaces.firstOrNull { it.allows(address) } ?: return@forEach
                    target.reachable(hint.address + ":" + hint.port, address, hint.port, { lan.current(iface) && iface.allows(address) }) {
                        iface.network.socketFactory.createSocket().apply {
                            try { bind(InetSocketAddress(iface.address, 0)) } catch (e: Exception) { close(); throw e }
                        }
                    }
                }
            }, { synchronized(this) { discovery = null } }).also { it.start() }
        }
    } }
    @Synchronized override fun stop() {
        sink = null
        listeners.keys.toList().forEach(::close)
        main.post { synchronized(this) { discovery?.close(); discovery = null } }
    }
}
