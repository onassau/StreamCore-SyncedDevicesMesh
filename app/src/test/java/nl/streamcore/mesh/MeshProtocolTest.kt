package nl.streamcore.mesh

import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import org.junit.Assert.*
import org.junit.Test

class MeshProtocolTest {
    private val now = 100_000L
    private val house = "a".repeat(64)
    private val lookup = LookupKey("catalog", MediaType.MOVIE, "Example Film", 2025, "en")
    private val a = key()
    private val b = key()
    private fun key() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private fun signed(key: java.security.KeyPair, id: String = "17", household: String = house,
        time: Long = now, expiry: Long = now + 1000, retracted: Boolean = false): SignedObservation =
        ObservationCrypto.sign(Attestation(household, ObservationCrypto.peerId(key.public),
            MetadataFact(lookup, id), Provenance.EXTERNAL_METADATA, time, expiry, retracted), key.private)

    @Test fun signedEvidenceAndDeduplication() {
        val index = ObservationIndex(house)
        index.trust(a.public); index.trust(b.public)
        assertTrue(index.ingest(signed(a), now))
        assertTrue(index.ingest(signed(a), now))
        assertTrue(index.ingest(signed(b), now))
        assertEquals(1, index.candidates(lookup, now).size)
        assertEquals("17", index.candidate(lookup, now, false)?.externalId)
        assertNull(index.candidate(lookup, now, true))
        assertNull(index.candidate(lookup.copy(year = 2024), now, false))
    }
    @Test fun rejectsUnknownWrongHouseholdTamperAndStale() {
        val index = ObservationIndex(house)
        assertFalse(index.ingest(signed(a), now))
        index.trust(a.public)
        assertFalse(index.ingest(signed(a, household = "b".repeat(64)), now))
        val original = signed(a)
        val tampered = SignedObservation(original.claim.copy(fact = MetadataFact(lookup, "99")), original.signature())
        assertFalse(index.ingest(tampered, now))
        assertFalse(index.ingest(signed(a, time = now - 100, expiry = now), now))
    }
    @Test fun conflictRetractionReplayAndRevocation() {
        val index = ObservationIndex(house)
        index.trust(a.public); val peer = index.trust(b.public)
        val first = signed(a)
        assertTrue(index.ingest(first, now)); assertTrue(index.ingest(signed(b, id = "99"), now))
        assertNull(index.candidate(lookup, now, false))
        val revokeFact = signed(a, time = now + 1, expiry = now + 1 + 30L * 24 * 60 * 60 * 1000, retracted = true)
        assertTrue(index.ingest(revokeFact, now + 1))
        assertFalse(index.ingest(first, now + 1))
        assertEquals("99", index.candidate(lookup, now + 1, false)?.externalId)
        index.revoke(peer)
        assertNull(index.candidate(lookup, now + 1, false))
    }
    @Test fun shorterReplacementCannotResurrectEarlierFact() {
        val index = ObservationIndex(house)
        index.trust(a.public)
        val original = signed(a, expiry = now + 10_000)
        assertTrue(index.ingest(original, now))
        assertFalse(index.ingest(signed(a, time = now + 1, expiry = now + 100), now + 1))
        assertEquals("17", index.candidate(lookup, now + 101, false)?.externalId)
    }
    @Test fun boundedClaimsAndPriority() {
        val c = TaskCoordinator(1)
        val id = lookup.id
        val owner = ObservationCrypto.peerId(a.public)
        assertEquals(TaskDecision.REUSE_LOCAL, c.decide(id, 0, true, true, true))
        assertEquals(TaskDecision.REVIEW_MESH, c.decide(id, 0, false, true, true))
        assertEquals(TaskDecision.DEFER, c.decide(id, 0, false, false, false))
        val lease = c.claim(id, owner, 0, 100)!!
        assertNull(c.claim(id, owner, 1, 100))
        assertEquals(TaskDecision.WAIT_FOR_PEER, c.decide(id, 1, false, false, true))
        val next = c.claim(id, owner, 100, 100)!!
        assertFalse(c.release(lease))
        c.disconnected(owner)
        assertFalse(c.release(next))
        assertEquals(TaskDecision.CLAIM_LOCAL, c.decide(id, 101, false, false, true))
    }
    @Test(expected = IllegalArgumentException::class)
    fun noCredentialUrlInTitle() { LookupKey("catalog", MediaType.MOVIE, "https" + "://example.test", 2025, "en") }
}
