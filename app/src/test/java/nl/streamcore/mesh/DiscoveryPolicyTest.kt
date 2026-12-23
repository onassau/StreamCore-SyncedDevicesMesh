package nl.streamcore.mesh

import org.junit.Assert.*
import org.junit.Test

class DiscoveryPolicyTest {
    @Test fun onlyAnonymousBoundedPrivateHints() {
        val name = DiscoveryPolicy.newName()
        assertTrue(DiscoveryPolicy.validName(name))
        assertNotEquals(name, DiscoveryPolicy.newName())
        assertFalse(DiscoveryPolicy.validName("Living-Room-TV"))
        assertFalse(DiscoveryPolicy.validName("scm-" + "a".repeat(17)))
        assertFalse(DiscoveryPolicy.validType("_http._tcp."))
        val local = LanAddresses.parse("192.168.10.5")!!
        val allowed: (java.net.InetAddress) -> Boolean = { LanAddresses.sameSubnet(local, 24, it) }
        fun candidate(ip: String, port: Int = 12345, service: String = name, type: String = DiscoveryPolicy.TYPE) =
            DiscoveryPolicy.hint(service, type, LanAddresses.parse(ip), port, allowed)
        assertEquals(DiscoveryHint(name, "192.168.10.42", 12345), candidate("192.168.10.42"))
        assertNull(candidate("192.168.11.42"))
        assertNull(candidate("8.8.8.8"))
        assertNull(candidate("127.0.0.1"))
        assertNull(candidate("192.168.10.255"))
        assertNull(candidate("192.168.10.42", 0))
        assertNull(candidate("192.168.10.42", 65536))
        assertNull(candidate("192.168.10.42", service = "my-device"))
        assertNull(candidate("192.168.10.42", type = "_http._tcp."))
    }
}
