package nl.streamcore.mesh

import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import org.junit.Assert.*
import org.junit.Test

class ProviderScopedProtocolTest {
    private val scope = ProviderItemScope("a".repeat(64), "b".repeat(64))
    private val otherProvider = ProviderItemScope("c".repeat(64), scope.itemToken)
    private val otherItem = ProviderItemScope(scope.providerToken, "d".repeat(64))
    private val lookup = LookupKey("catalog", MediaType.MOVIE, "Example Film", 2025, "en")
    private val wanted = ScopedLookup(scope, lookup)
    private val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val house = "e".repeat(64)
    private val claim = Attestation(house, ObservationCrypto.peerId(key.public), MetadataFact(lookup, "17"),
        Provenance.EXTERNAL_METADATA, 1, 1000)
    @Test fun scopeBoundTaskAndSignature() {
        assertNotEquals(wanted.taskId, ScopedLookup(otherProvider, lookup).taskId)
        assertNotEquals(wanted.taskId, ScopedLookup(otherItem, lookup).taskId)
        assertNotEquals(wanted.taskId, wanted.copy(key = lookup.copy(year = 2024)).taskId)
        val signed = ScopedObservationCrypto.sign(ScopedAttestation(scope, claim), key.private)
        assertTrue(ScopedObservationCrypto.verify(signed, key.public, wanted, house, 10))
        assertFalse(ScopedObservationCrypto.verify(signed, key.public, wanted.copy(scope = otherProvider), house, 10))
        assertFalse(ScopedObservationCrypto.verify(signed, key.public, wanted.copy(scope = otherItem), house, 10))
        assertFalse(ScopedObservationCrypto.verify(signed, key.public, wanted, house, 1000))
        assertFalse(ScopedObservationCrypto.verify(signed, key.public, wanted, "f".repeat(64), 10))
        val moved = SignedScopedObservation(signed.attestation.copy(scope = otherProvider), signed.signature())
        assertFalse(ScopedObservationCrypto.verify(moved, key.public, wanted.copy(scope = otherProvider), house, 10))
        assertNotEquals(signed.attestation.contentId, moved.attestation.contentId)
        assertTrue(runCatching { ProviderItemScope("provider.example", scope.itemToken) }.isFailure)
    }
    @Test fun isolatedClaims() {
        val coordinator = TaskCoordinator()
        val owner = ObservationCrypto.peerId(key.public)
        val first = coordinator.claim(wanted.taskId, owner, 0, 100)!!
        assertNull(coordinator.claim(wanted.taskId, owner, 1, 100))
        val other = coordinator.claim(ScopedLookup(otherProvider, lookup).taskId, owner, 1, 100)
        assertNotNull(other)
        assertTrue(coordinator.release(first))
    }
}
