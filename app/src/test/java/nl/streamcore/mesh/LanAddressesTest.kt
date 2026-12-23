package nl.streamcore.mesh

import org.junit.Assert.*
import org.junit.Test

class LanAddressesTest {
    @Test fun onlyNumericPrivateSameSubnet() {
        val local = LanAddresses.parse("192.168.10.5")!!
        fun allows(value: String) = LanAddresses.parse(value)?.let { LanAddresses.sameSubnet(local, 24, it) } ?: false
        assertTrue(allows("192.168.10.42"))
        assertFalse(allows("192.168.10.5"))
        assertFalse(allows("192.168.10.0"))
        assertFalse(allows("192.168.10.255"))
        assertFalse(allows("192.168.11.42"))
        assertFalse(allows("8.8.8.8"))
        assertFalse(allows("127.0.0.1"))
        assertNull(LanAddresses.parse("example.test"))
        assertNull(LanAddresses.parse("192.168.010.5"))
        assertNull(LanAddresses.parse("192.168.0.256"))
        assertNull(LanAddresses.parse("::1"))
        assertFalse(LanAddresses.sameSubnet(local, 0, LanAddresses.parse("192.168.10.42")!!))
        assertTrue(LanAddresses.privateAddress(LanAddresses.parse("172.31.0.1")!!))
        assertFalse(LanAddresses.privateAddress(LanAddresses.parse("172.32.0.1")!!))
    }
}
