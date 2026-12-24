package nl.streamcore.mesh

import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.SecureRandom
import kotlin.concurrent.thread

/** Fallback for networks that block DNS-SD: "is anyone here, I listen on this port". It carries no
 * name, device identity or household, stays inside the subnet and gives an unauthenticated hint only. */
internal class LanBeacon(private val lookup: (InetAddress) -> LanInterface?, private val port: (LanInterface) -> Int?,
    private val found: (InetAddress, Int) -> Unit) : Closeable {
    private val own = ByteArray(8).also { SecureRandom().nextBytes(it) }
    private val socket = DatagramSocket(null).apply { reuseAddress = true; bind(InetSocketAddress(PORT)) }

    fun start() = thread(name = "mesh-beacon", isDaemon = true) {
        val buffer = ByteArray(64)
        while (!socket.isClosed) {
            val packet = DatagramPacket(buffer, buffer.size)
            try { socket.receive(packet) } catch (_: Exception) { if (socket.isClosed) break else { Thread.sleep(500); continue } }
            runCatching {
                val message = decode(buffer.copyOf(packet.length)) ?: return@runCatching
                if (message.sender.contentEquals(own)) return@runCatching
                val iface = lookup(packet.address) ?: return@runCatching
                if (message.question) port(iface)?.let { send(iface, encode(false, own, it), packet.address, PORT) }
                found(packet.address, message.port)
            }
        }
    }
    fun ask(interfaces: List<LanInterface>) = interfaces.forEach { iface ->
        port(iface)?.let { p -> runCatching { send(iface, encode(true, own, p), LanAddresses.broadcast(iface.address, iface.prefix), PORT) } }
    }
    /** Bound to the Wi-Fi network itself, so an active VPN does not carry it away. */
    private fun send(iface: LanInterface, bytes: ByteArray, to: InetAddress, port: Int) = DatagramSocket(null).use {
        it.bind(InetSocketAddress(iface.address, 0)); iface.network.bindSocket(it); it.broadcast = true
        it.send(DatagramPacket(bytes, bytes.size, to, port))
    }
    override fun close() = socket.close()

    class Message(val question: Boolean, val sender: ByteArray, val port: Int)
    companion object {
        const val PORT = 47811
        private val MAGIC = "SCMB1".toByteArray(Charsets.US_ASCII)
        private val SIZE = MAGIC.size + 1 + 8 + 2
        fun encode(question: Boolean, sender: ByteArray, port: Int): ByteArray {
            require(sender.size == 8 && port in 1..65535)
            return MAGIC + byteArrayOf(if (question) 1 else 2) + sender + byteArrayOf((port shr 8).toByte(), port.toByte())
        }
        fun decode(bytes: ByteArray): Message? {
            if (bytes.size != SIZE || !bytes.copyOf(MAGIC.size).contentEquals(MAGIC)) return null
            val type = bytes[MAGIC.size].toInt(); val at = SIZE - 2
            val port = ((bytes[at].toInt() and 255) shl 8) or (bytes[at + 1].toInt() and 255)
            return if (type !in 1..2 || port == 0) null else Message(type == 1, bytes.copyOfRange(MAGIC.size + 1, at), port)
        }
    }
}
