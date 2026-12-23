package nl.streamcore.mesh

import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class PairingInvitationTest {
    private val now = 1_000_000L
    private val keys = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()
    private val house = PairingCodec.newHousehold()

    @Test fun signedInvitationRoundTrip() {
        val value = PairingCodec.create(house, keys, now)
        val decoded = PairingCodec.decode(value, now)
        assertEquals(house, decoded.household)
        assertEquals(ObservationCrypto.peerId(keys.public), decoded.fingerprint)
        assertEquals(now, decoded.issuedAt)
    }

    @Test fun rejectsTamperingExpiryAndOversize() {
        val value = PairingCodec.create(house, keys, now)
        val bytes = Base64.getUrlDecoder().decode(value)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        val modified = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        assertTrue(runCatching { PairingCodec.decode(modified, now) }.isFailure)
        assertTrue(runCatching { PairingCodec.decode(value, now + 600_000) }.isFailure)
        assertTrue(runCatching { PairingCodec.decode(value, now - 60_001) }.isFailure)
        assertTrue(runCatching { PairingCodec.decode("A".repeat(1025), now) }.isFailure)
        assertTrue(runCatching { PairingCodec.decode("AAAA", now) }.isFailure)
    }
}
