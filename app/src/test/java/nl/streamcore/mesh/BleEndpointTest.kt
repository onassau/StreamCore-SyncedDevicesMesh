package nl.streamcore.mesh

import org.junit.Assert.*
import org.junit.Test

class BleEndpointTest {
    @Test fun boundedNumericEndpointOnly() {
        val local = requireNotNull(LanAddresses.parse("192.168.10.2"))
        val remote = requireNotNull(LanAddresses.parse("192.168.10.3"))
        val allowed = { address: java.net.InetAddress -> LanAddresses.sameSubnet(local, 24, address) }
        val payload = BleEndpoint.encode(remote, 65535)
        assertEquals(6, payload.size)
        assertEquals(DiscoveryHint("BLE", "192.168.10.3", 65535), BleEndpoint.decode(payload, allowed))
        assertNull(BleEndpoint.decode(payload.copyOf(7), allowed))
        assertNull(BleEndpoint.decode(payload.copyOf(5), allowed))
        assertNull(BleEndpoint.decode(payload.copyOf().apply { this[4] = 0; this[5] = 0 }, allowed))
        assertNull(BleEndpoint.decode(BleEndpoint.encode(local, 1), allowed))
        assertNull(BleEndpoint.decode(BleEndpoint.encode(requireNotNull(LanAddresses.parse("192.168.11.3")), 1), allowed))
        assertNull(BleEndpoint.decode(byteArrayOf(8, 8, 8, 8, 0, 1), allowed))
        assertTrue(runCatching { BleEndpoint.encode(remote, 0) }.isFailure)
    }
}
