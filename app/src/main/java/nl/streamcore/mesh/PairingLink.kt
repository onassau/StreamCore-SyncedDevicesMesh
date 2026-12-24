package nl.streamcore.mesh

import android.content.Context
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.concurrent.thread

/** What a scanned code contains. The secret and address exist only while the code is on screen. */
internal class PairingOffer(val invitation: String, val secret: ByteArray? = null, val host: String = "", val port: Int = 0) {
    override fun toString() = "PairingOffer(redacted)"
}

/** Returns the scanner's own invitation to the device that shows the code, so one scan pairs both.
 * Someone who cannot see the screen does not have the secret and gets nothing accepted. */
internal object PairingLinkProtocol {
    private const val MAGIC = 0x53434C31
    fun secret() = ByteArray(16).also { SecureRandom().nextBytes(it) }
    private fun proof(secret: ByteArray, side: String, value: String) = ScopeProbe.hmac(secret, "SC-MESH-LINK-1:$side:$value".toByteArray(Charsets.US_ASCII))
    fun scan(input: InputStream, output: OutputStream, secret: ByteArray, own: String, theirs: String) {
        DataOutputStream(output).apply { writeInt(MAGIC); writeUTF(own); write(proof(secret, "scan:$theirs", own)); flush() }
        val answer = ByteArray(32).also { DataInputStream(input).readFully(it) }
        if (!MessageDigest.isEqual(answer, proof(secret, "show", own))) throw IOException("Not confirmed")
    }
    fun show(input: InputStream, output: OutputStream, secret: ByteArray, shown: String, accept: (String) -> Unit) {
        val data = DataInputStream(input)
        if (data.readInt() != MAGIC) throw IOException("Unknown request")
        val size = data.readUnsignedShort(); if (size !in 1..1024) throw IOException("Invalid size")
        val value = String(ByteArray(size).also { data.readFully(it) }, Charsets.US_ASCII)
        val given = ByteArray(32).also { data.readFully(it) }
        if (!MessageDigest.isEqual(given, proof(secret, "scan:$shown", value))) throw IOException("Not proven")
        accept(value)
        output.write(proof(secret, "show", value)); output.flush()
    }
}

/** Open only while the code is shown, on the local network, for a few attempts. */
internal class PairingLink(context: Context, private val invitation: String, private val accept: (String) -> Unit) : Closeable {
    private val lan = LocalLan(context)
    private val secret = PairingLinkProtocol.secret()
    private val iface = runCatching { lan.interfaces().firstOrNull() }.getOrNull()
    private val server = iface?.let { i -> runCatching { ServerSocket().apply { bind(InetSocketAddress(i.address, 0), 2) } }.getOrNull() }
    val offer = PairingOffer(invitation, secret.takeIf { server != null }, iface?.address?.hostAddress.orEmpty(), server?.localPort ?: 0)
    init {
        val listener = server; val network = iface
        if (listener != null && network != null) thread(name = "mesh-pair", isDaemon = true) {
            var attempts = 0
            while (!listener.isClosed && attempts++ < 10) runCatching {
                listener.accept().use { s ->
                    if (!network.allows(s.inetAddress)) return@use
                    s.soTimeout = 5_000
                    PairingLinkProtocol.show(s.getInputStream(), s.getOutputStream(), secret, invitation, accept)
                    listener.close()
                }
            }
            runCatching { listener.close() }
        }
    }
    override fun close() { runCatching { server?.close() } }

    companion object {
        /** True when the other device confirmed that it trusts this one too. */
        fun answer(context: Context, offer: PairingOffer, own: String): Boolean {
            val secret = offer.secret ?: return false
            val address = LanAddresses.parse(offer.host) ?: return false
            val lan = LocalLan(context); val iface = lan.interfaces().firstOrNull { it.allows(address) } ?: return false
            return runCatching {
                iface.network.socketFactory.createSocket().use { s ->
                    s.bind(InetSocketAddress(iface.address, 0)); s.connect(InetSocketAddress(address, offer.port), 5_000); s.soTimeout = 5_000
                    PairingLinkProtocol.scan(s.getInputStream(), s.getOutputStream(), secret, own, offer.invitation)
                }
            }.isSuccess
        }
        fun text(offer: PairingOffer) = if (offer.secret == null) "SCM1:" + offer.invitation else
            "SCM2:" + listOf(offer.invitation, Base64.getUrlEncoder().withoutPadding().encodeToString(offer.secret), offer.host + ":" + offer.port).joinToString("~")
        fun parse(text: String, now: Long): PairingOffer {
            if (!text.startsWith("SCM2:")) return PairingOffer(PairingQr.invitation(text, now))
            require(text.length <= 1200)
            val p = text.removePrefix("SCM2:").split('~'); require(p.size == 3)
            PairingCodec.decode(p[0], now)
            val secret = Base64.getUrlDecoder().decode(p[1]); require(secret.size == 16)
            val host = p[2].substringBefore(':'); val port = p[2].substringAfter(':').toInt()
            require(LanAddresses.parse(host)?.let(LanAddresses::privateAddress) == true && port in 1..65535)
            return PairingOffer(p[0], secret, host, port)
        }
    }
}
