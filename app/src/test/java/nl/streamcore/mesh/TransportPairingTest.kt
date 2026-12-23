package nl.streamcore.mesh

import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class TransportPairingTest {
    private fun keys() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    @Test fun signedBindingAndLegacyCompatibility() {
        val root = keys()
        val transport = keys()
        val now = 1_000_000L
        val household = PairingCodec.newHousehold()
        val legacy = PairingCodec.decode(PairingCodec.create(household, root, now), now)
        assertNull(legacy.transportKey)
        val token = PairingCodec.create(household, root, now, transport.public)
        val current = PairingCodec.decode(token, now)
        assertEquals(legacy.fingerprint, current.fingerprint)
        assertArrayEquals(transport.public.encoded, current.transportKey!!.encoded)
        val bytes = Base64.getUrlDecoder().decode(token)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertTrue(runCatching { PairingCodec.decode(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), now) }.isFailure)
        assertTrue(runCatching { PairingCodec.create(household, root, now, root.public) }.isFailure)
    }
}
