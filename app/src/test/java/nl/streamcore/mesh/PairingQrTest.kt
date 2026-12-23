package nl.streamcore.mesh

import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import org.junit.Assert.*
import org.junit.Test

class PairingQrTest {
    @Test fun randomizedSignedInvitationsRoundTrip() {
        val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val now = 1_000_000L
        repeat(32) {
            val invitation = PairingCodec.create(PairingCodec.newHousehold(), keys, now)
            val matrix = PairingQr.encode(invitation, now)
            val frame = ByteArray(matrix.width * matrix.height) { i ->
                if (matrix[i % matrix.width, i / matrix.width]) 0.toByte() else 255.toByte()
            }
            assertTrue("Generated invitation must scan", invitation == PairingQr.scan(frame, matrix.width, matrix.height, now))
        }
        assertNull(PairingQr.scan(ByteArray(512 * 512) { 255.toByte() }, 512, 512, now))
    }

    @Test fun signedInvitationRoundTripAndInvalidCodes() {
        val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val now = 1_000_000L
        val invitation = PairingCodec.create(PairingCodec.newHousehold(), keys, now)
        val matrix = PairingQr.encode(invitation, now)
        val frame = ByteArray(matrix.width * matrix.height) { i ->
            if (matrix[i % matrix.width, i / matrix.width]) 0.toByte() else 255.toByte()
        }
        assertTrue("Generated invitation must scan", invitation == PairingQr.scan(frame, matrix.width, matrix.height, now))
        assertNull(PairingQr.scan(frame, matrix.width, matrix.height, now + 600_000))
        assertNull(PairingQr.scan(frame, -1, matrix.height, now))
        assertNull(PairingQr.scan(frame, 100000, 100000, now))
        assertNull(PairingQr.scan(frame.copyOf(10), matrix.width, matrix.height, now))
        assertTrue(runCatching { PairingQr.invitation(invitation, now) }.isFailure)
        assertTrue(runCatching { PairingQr.invitation("SCM1:" + "A".repeat(1025), now) }.isFailure)
        assertTrue(runCatching { PairingQr.invitation("SCM1:AAAA", now) }.isFailure)
    }
}
