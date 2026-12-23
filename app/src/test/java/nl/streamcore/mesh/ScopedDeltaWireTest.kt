package nl.streamcore.mesh

import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import org.junit.Assert.*
import org.junit.Test

class ScopedDeltaWireTest {
    @Test fun boundedRoundTripStableEventAndNoLabFallback() {
        val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val scope = ProviderItemScope("a".repeat(64), "b".repeat(64))
        val lookup = LookupKey("catalog", MediaType.MOVIE, "Synthetic Film", 2025, "en")
        val claim = Attestation("c".repeat(64), ObservationCrypto.peerId(keys.public), MetadataFact(lookup, "17"),
            Provenance.EXTERNAL_METADATA, 1, 1000)
        val signed = ScopedObservationCrypto.sign(ScopedAttestation(scope, claim), keys.private)
        val bytes = ScopedDeltaWire.encode(signed)
        val decoded = ScopedDeltaWire.decode(bytes)
        assertEquals(signed.attestation, decoded.attestation)
        assertTrue(ScopedObservationCrypto.verify(decoded, keys.public, ScopedLookup(scope, lookup), claim.household, 10))
        assertEquals(ScopedDeltaWire.eventId(signed), ScopedDeltaWire.eventId(ScopedObservationCrypto.sign(signed.attestation, keys.private)))
        assertTrue(runCatching { ScopedDeltaWire.decode(bytes + 0.toByte()) }.isFailure)
        assertTrue(runCatching { ScopedDeltaWire.decode(bytes.copyOf(bytes.size - 1)) }.isFailure)
        assertTrue(runCatching { ScopedDeltaWire.decode(ByteArray(ScopedDeltaWire.MAX_RECORD_BYTES + 1)) }.isFailure)
        assertTrue(runCatching { KnowledgeWire.decodeRecord(bytes) }.isFailure)
        val lab = KnowledgeWire.encodeRecord(ObservationCrypto.sign(claim, keys.private))
        assertTrue(runCatching { ScopedDeltaWire.decode(lab) }.isFailure)
    }
}
