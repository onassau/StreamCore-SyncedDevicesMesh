package nl.streamcore.mesh

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.*

/** Use a separate Keystore transport key bound to the stable signing identity by
 * a reviewed, signed pairing invitation; never a CA-trusted anonymous identity. The private key remains non-exportable. */
internal class MeshTlsIdentity private constructor(
    private val key: PrivateKey, private val certificate: X509Certificate
) {
    val fingerprint = ObservationCrypto.peerId(certificate.publicKey)

    private val manager = object : X509ExtendedKeyManager() {
        private fun supports(type: String?) = type == "EC" || type == "ECDSA" || type?.startsWith("EC_") == true
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? =
            if (supports(keyType)) arrayOf("mesh") else null
        override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?): String? =
            if (keyType?.any(::supports) == true) "mesh" else null
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? =
            getClientAliases(keyType, issuers)
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? =
            if (supports(keyType)) "mesh" else null
        override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?): String? =
            chooseClientAlias(keyType, issuers, null)
        override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?): String? =
            chooseServerAlias(keyType, issuers, null)
        override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
            if (alias == "mesh") arrayOf(certificate) else null
        override fun getPrivateKey(alias: String?): PrivateKey? = if (alias == "mesh") key else null
    }

    /** New context on every one-shot probe; no shared session cache or default CA fallback. */
    fun context(membership: DeviceMembership, expectedPeer: String): SSLContext {
        require(membership.localTransportKey?.encoded?.contentEquals(certificate.publicKey.encoded) == true && expectedPeer != membership.fingerprint)
        require(membership.trustedTransportKey(expectedPeer) != null)
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            private fun verify(chain: Array<out X509Certificate>?) {
                if (chain == null || chain.size != 1) throw CertificateException("Peer identity rejected")
                val presented = chain[0]
                presented.checkValidity()
                val expected = membership.trustedTransportKey(expectedPeer) ?: throw CertificateException("Peer revoked")
                if (!presented.publicKey.encoded.contentEquals(expected.encoded) ||
                    runCatching { ObservationCrypto.peerId(presented.publicKey) }.getOrNull() != ObservationCrypto.peerId(expected))
                    throw CertificateException("Peer identity rejected")
            }
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = verify(chain)
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = verify(chain)
        }
        return SSLContext.getInstance("TLS").apply { init(arrayOf(manager), arrayOf(trust), null) }
    }

    /** Same pinning against the complete current paired set, for sessions where the device behind an
     * unauthenticated endpoint hint is only known after the handshake. Nobody else can complete it. */
    fun pairedContext(membership: DeviceMembership): SSLContext {
        require(membership.localTransportKey?.encoded?.contentEquals(certificate.publicKey.encoded) == true)
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            private fun verify(chain: Array<out X509Certificate>?) {
                if (chain == null || chain.size != 1) throw CertificateException("Peer identity rejected")
                chain[0].checkValidity()
                if (runCatching { membership.peerForTransport(chain[0].publicKey) }.getOrNull() == null) throw CertificateException("Peer identity rejected")
            }
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = verify(chain)
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = verify(chain)
        }
        return SSLContext.getInstance("TLS").apply { init(arrayOf(manager), arrayOf(trust), null) }
    }

    companion object {
        fun load(alias: String = "streamcore.mesh.transport.v1"): MeshTlsIdentity {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val entry = store.getEntry(alias, null) as? KeyStore.PrivateKeyEntry ?: error("No paired identity")
            return MeshTlsIdentity(entry.privateKey, entry.certificate as X509Certificate)
        }
    }
}

/** All registered sockets close on cancellation, deadline, or lifecycle stop. */
internal class ProbeCancellation(timeoutMillis: Long = 60_000L) : Closeable {
    init { require(timeoutMillis in 1..180_000L) }
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val sockets = mutableListOf<Closeable>()
    private var stopped = false
    private val deadline = scheduler.schedule({ close() }, timeoutMillis, TimeUnit.MILLISECONDS)
    /** A live channel ends by its own signs of life, by revocation or by its room, not after a fixed time. */
    fun keep() { deadline.cancel(false) }

    @Synchronized fun <T : Closeable> track(socket: T): T {
        if (stopped) {
            runCatching { socket.close() }
            throw IOException("Probe stopped")
        }
        sockets.add(socket)
        return socket
    }

    @Synchronized fun requireActive() { check(!stopped) }

    @Synchronized override fun close() {
        if (stopped) return
        stopped = true
        sockets.asReversed().forEach { runCatching { it.close() } }
        sockets.clear()
        scheduler.shutdownNow()
    }
}

/** Fixed ping/pong or explicitly selected synthetic scope test on the pinned TLS connection.
 * No real provider tokens, files, stream access, or remotely invokable tasks. */
internal object PeerProbe {
    private const val PING = 0x53434d31
    private const val PONG = 0x53434d32
    private const val IO_TIMEOUT = 8000

    private fun authenticate(socket: SSLSocket, membership: DeviceMembership, expected: String) {
        socket.enabledProtocols = arrayOf("TLSv1.3")
        socket.soTimeout = IO_TIMEOUT
        socket.startHandshake()
        require(socket.session.protocol == "TLSv1.3")
        requireCurrentPeer(socket, membership, expected)
    }

    private fun requireCurrentPeer(socket: SSLSocket, membership: DeviceMembership, expected: String) {
        val key = socket.session.peerCertificates.single().publicKey
        require(membership.trustedTransportKey(expected)?.encoded?.contentEquals(key.encoded) == true)
    }

    fun listen(identity: MeshTlsIdentity, membership: DeviceMembership, expectedPeer: String, bind: InetAddress,
        cancel: ProbeCancellation, addressAllowed: (InetAddress) -> Boolean, ready: (Int) -> Unit,
        scopeOffer: ScopeLabOffer? = null, onScope: (ScopeProbeResult) -> Unit = {},
        delta: LabDeltaAdapter? = null, onDelta: (LabDeltaResult?) -> Unit = {}, real: RealHostBridge.Session? = null) {
        val ctx = identity.context(membership, expectedPeer)
        val server = cancel.track(ctx.serverSocketFactory.createServerSocket() as SSLServerSocket)
        server.use {
            server.enabledProtocols = arrayOf("TLSv1.3")
            server.needClientAuth = true
            server.soTimeout = 45_000
            server.bind(InetSocketAddress(bind, 0), 1)
            ready(server.localPort)
            val client = cancel.track(server.accept() as SSLSocket)
            client.use {
                require(addressAllowed(client.inetAddress))
                client.useClientMode = false
                client.needClientAuth = true
                authenticate(client, membership, expectedPeer)
                if (real != null) {
                    fun authorized() {
                        cancel.requireActive()
                        check(real.live())
                        requireCurrentPeer(client, membership, expectedPeer)
                        require(addressAllowed(client.inetAddress))
                    }
                    val result = RealKnowledgeProtocol.exchange(client.inputStream, client.outputStream, true, real::offer, ::authorized,
                        { membership.signRealDelta(it, System.currentTimeMillis()) },
                        { observation, lookup ->
                            val key = membership.trustedKey(expectedPeer)
                            key != null && observation.attestation.claim.signer == expectedPeer &&
                                ScopedObservationCrypto.verify(observation, key, lookup, membership.household, System.currentTimeMillis())
                        })
                    RealHostBridge.finish(real, result)
                    return
                }
                if (scopeOffer != null) {
                    fun authorized() {
                        cancel.requireActive()
                        require(addressAllowed(client.inetAddress))
                        requireCurrentPeer(client, membership, expectedPeer)
                    }
                    val result = ScopeProbe.exchange(client.inputStream, client.outputStream, true, scopeOffer, delta != null, delta?.taskMode == true, ::authorized)
                    onScope(result)
                    if (delta != null) onDelta(delta.exchange(client.inputStream, client.outputStream, true, result, ::authorized))
                    return
                }
                require(DataInputStream(client.inputStream).readInt() == PING)
                requireCurrentPeer(client, membership, expectedPeer)
                DataOutputStream(client.outputStream).apply { writeInt(PONG); flush() }
            }
        }
    }

    fun connect(identity: MeshTlsIdentity, membership: DeviceMembership, expectedPeer: String,
        remote: InetAddress, port: Int, cancel: ProbeCancellation, scopeOffer: ScopeLabOffer? = null,
        onScope: (ScopeProbeResult) -> Unit = {}, delta: LabDeltaAdapter? = null,
        onDelta: (LabDeltaResult?) -> Unit = {}, real: RealHostBridge.Session? = null, socketFactory: () -> Socket) {
        require(port in 1..65535)
        val context = identity.context(membership, expectedPeer)
        val raw = cancel.track(socketFactory())
        raw.use {
            raw.connect(InetSocketAddress(remote, port), IO_TIMEOUT)
            val socket = cancel.track(context.socketFactory.createSocket(raw, remote.hostAddress, port, true) as SSLSocket)
            socket.use {
                socket.useClientMode = true
                authenticate(socket, membership, expectedPeer)
                requireCurrentPeer(socket, membership, expectedPeer)
                if (real != null) {
                    fun authorized() {
                        cancel.requireActive()
                        check(real.live())
                        requireCurrentPeer(socket, membership, expectedPeer)
                        
                    }
                    val result = RealKnowledgeProtocol.exchange(socket.inputStream, socket.outputStream, false, real::offer, ::authorized,
                        { membership.signRealDelta(it, System.currentTimeMillis()) },
                        { observation, lookup ->
                            val key = membership.trustedKey(expectedPeer)
                            key != null && observation.attestation.claim.signer == expectedPeer &&
                                ScopedObservationCrypto.verify(observation, key, lookup, membership.household, System.currentTimeMillis())
                        })
                    RealHostBridge.finish(real, result)
                    return
                }
                if (scopeOffer != null) {
                    fun authorized() {
                        cancel.requireActive()
                        requireCurrentPeer(socket, membership, expectedPeer)
                    }
                    val result = ScopeProbe.exchange(socket.inputStream, socket.outputStream, false, scopeOffer, delta != null, delta?.taskMode == true, ::authorized)
                    onScope(result)
                    if (delta != null) onDelta(delta.exchange(socket.inputStream, socket.outputStream, false, result, ::authorized))
                    return
                }
                DataOutputStream(socket.outputStream).apply { writeInt(PING); flush() }
                require(DataInputStream(socket.inputStream).readInt() == PONG)
                requireCurrentPeer(socket, membership, expectedPeer)
            }
        }
    }
}
