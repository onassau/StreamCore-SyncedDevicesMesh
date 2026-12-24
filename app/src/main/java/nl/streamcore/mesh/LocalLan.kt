package nl.streamcore.mesh

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress

/** Numeric IPv4 only: never resolve DNS, use public endpoints, VPN or mobile data. */
internal object LanAddresses {
    fun parse(value: String): Inet4Address? {
        val parts = value.split('.')
        if (parts.size != 4 || parts.any { it.length !in 1..3 || it.any { c -> c !in '0'..'9' } ||
                (it.length > 1 && it.startsWith("0")) }) return null
        val numbers = parts.map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } ?: return null }
        return InetAddress.getByAddress(numbers.map { it.toByte() }.toByteArray()) as? Inet4Address
    }
    fun privateAddress(address: InetAddress): Boolean {
        if (address !is Inet4Address) return false
        val a = address.address.map { it.toInt() and 255 }
        return a[0] == 10 || (a[0] == 172 && a[1] in 16..31) || (a[0] == 192 && a[1] == 168)
    }
    private fun number(address: Inet4Address): Long =
        address.address.fold(0L) { acc, byte -> (acc shl 8) or (byte.toLong() and 255L) }
    fun sameSubnet(local: Inet4Address, prefix: Int, remote: InetAddress): Boolean {
        if (remote !is Inet4Address || !privateAddress(local) || !privateAddress(remote) || prefix !in 8..30 ||
            remote == local) return false
        val mask = (0xffffffffL shl (32 - prefix)) and 0xffffffffL
        val network = number(local) and mask
        val target = number(remote)
        return (target and mask) == network && target != network && target != (network or (mask xor 0xffffffffL))
    }
}
internal fun LanAddresses.broadcast(address: Inet4Address, prefix: Int): InetAddress {
    val bytes = address.address; val host = 32 - prefix
    for (bit in 0 until host) { val i = 3 - bit / 8; bytes[i] = (bytes[i].toInt() or (1 shl (bit % 8))).toByte() }
    return InetAddress.getByAddress(bytes)
}
internal data class LanInterface(val network: Network, val address: Inet4Address, val prefix: Int) {
    fun allows(remote: InetAddress) = LanAddresses.sameSubnet(address, prefix, remote)
}

/** Called only when the user explicitly requests the probe. No scanning other devices. */
internal class LocalLan(private val context: Context) {
    private val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    @Suppress("DEPRECATION")
    fun interfaces(): List<LanInterface> = manager.allNetworks.flatMap { network ->
        val capabilities = manager.getNetworkCapabilities(network) ?: return@flatMap emptyList()
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) ||
            !(capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) return@flatMap emptyList()
        manager.getLinkProperties(network)?.linkAddresses.orEmpty().mapNotNull { link ->
            val address = link.address as? Inet4Address ?: return@mapNotNull null
            if (LanAddresses.privateAddress(address) && link.prefixLength in 8..30)
                LanInterface(network, address, link.prefixLength) else null
        }
    }.distinct()
    fun current(iface: LanInterface) = iface in interfaces()
    fun connect(iface: LanInterface, remote: InetAddress, port: Int, identity: MeshTlsIdentity,
        membership: DeviceMembership, peer: String, cancel: ProbeCancellation,
        scopeOffer: ScopeLabOffer? = null, onScope: (ScopeProbeResult) -> Unit = {},
        delta: LabDeltaAdapter? = null, onDelta: (LabDeltaResult?) -> Unit = {}, real: RealHostBridge.Session? = null) {
        require(current(iface) && iface.allows(remote))
        PeerProbe.connect(identity, membership, peer, remote, port, cancel, scopeOffer, onScope, delta, onDelta, real) {
            iface.network.socketFactory.createSocket().apply {
                try { bind(InetSocketAddress(iface.address, 0)) } catch (e: Exception) { close(); throw e }
            }
        }
    }
    fun listen(iface: LanInterface, identity: MeshTlsIdentity, membership: DeviceMembership, peer: String,
        cancel: ProbeCancellation, scopeOffer: ScopeLabOffer? = null, onScope: (ScopeProbeResult) -> Unit = {}, delta: LabDeltaAdapter? = null,
        onDelta: (LabDeltaResult?) -> Unit = {}, real: RealHostBridge.Session? = null, ready: (Int) -> Unit) {
        require(current(iface))
        PeerProbe.listen(identity, membership, peer, iface.address, cancel,
            { current(iface) && iface.allows(it) }, ready, scopeOffer, onScope, delta, onDelta, real)
    }
}
