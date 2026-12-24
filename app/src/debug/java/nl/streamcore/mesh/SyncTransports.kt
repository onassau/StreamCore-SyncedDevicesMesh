package nl.streamcore.mesh

import android.content.Context
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

/** Debug source set only. Two isolated emulators cannot see each other's multicast, so an
 * instrumentation may replace reachability with a forwarded loopback port. Pairing, mutual TLS,
 * scope, signatures and Core IPC are the unchanged production paths. Not a proof of Wi-Fi or BLE. */
internal fun syncTransports(context: Context): List<SyncTransport> {
    val prefs = context.getSharedPreferences(TestTransport.PREFS, Context.MODE_PRIVATE)
    val listen = prefs.getInt("listen", 0); val remote = prefs.getInt("remote", 0)
    return if (listen in 1024..65535 && remote in 1024..65535) listOf(TestTransport(listen, remote)) else listOf(LanSyncTransport(context))
}
internal class TestTransport(private val listen: Int, private val remote: Int) : SyncTransport {
    private var sink: SyncSink? = null
    private var server: javax.net.ssl.SSLServerSocket? = null
    @Synchronized override fun start(sink: SyncSink) { this.sink = sink; refresh() }
    @Synchronized override fun refresh() {
        val target = sink ?: return
        if (server?.isClosed == false) return
        val s = target.server()
        s.reuseAddress = true
        s.bind(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), listen), 4)
        server = s
        thread(name = "mesh-test-listen", isDaemon = true) {
            while (!s.isClosed) { val c = try { s.accept() as SSLSocket } catch (_: Exception) { if (s.isClosed) break else continue }; target.accepted(c) { true } }
        }
    }
    override fun discover() {
        val address = InetAddress.getByAddress(byteArrayOf(10, 0, 2, 2)) // emulator host alias
        sink?.reachable("test:$remote", address, remote, { true }) { Socket() }
    }
    @Synchronized override fun stop() { sink = null; runCatching { server?.close() }; server = null }
    companion object { const val PREFS = "mesh_test_transport" }
}
