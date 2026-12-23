package nl.streamcore.mesh

import org.junit.Assert.*
import org.junit.Test
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class RealKnowledgeProtocolTest {
    private fun keys() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private fun exchange(domainB: String, itemB: String): Pair<RealResult, RealResult> {
        val a = keys(); val b = keys()
        val household = "a".repeat(64)
        val aIn = PipedInputStream(8192); val bIn = PipedInputStream(8192)
        val aOut = PipedOutputStream(bIn); val bOut = PipedOutputStream(aIn)
        val executor = Executors.newFixedThreadPool(2)
        fun offer(key: ByteArray, domain: String, item: String, has: Boolean): RealOffer {
            val p = LabDeltaProtocol.hex(ScopeProbe.hmac(key, domain.toByteArray()))
            val i = LabDeltaProtocol.hex(ScopeProbe.hmac(key, item.toByteArray()))
            return RealOffer(ProviderItemScope(p, i), MediaType.MOVIE, 2020, "en",
                if (has) "fixture" else null, if (has) "fixture-id" else null)
        }
        try {
            val first = executor.submit<RealResult> {
                RealKnowledgeProtocol.exchange(aIn, aOut, true, { offer(it, "domain-a", "item-a", true) }, {},
                    { ScopedObservationCrypto.sign(ScopedAttestation(it.scope,
                        Attestation(household, ObservationCrypto.peerId(a.public), it.fact, Provenance.HUMAN_CONFIRMATION, 1, 1000)), a.private) },
                    { observation, lookup -> ScopedObservationCrypto.verify(observation, b.public, lookup, household, 10) })
            }
            val second = executor.submit<RealResult> {
                RealKnowledgeProtocol.exchange(bIn, bOut, false, { offer(it, domainB, itemB, false) }, {},
                    { error("No candidate may be signed on B") },
                    { observation, lookup -> ScopedObservationCrypto.verify(observation, a.public, lookup, household, 10) })
            }
            return first.get(10, TimeUnit.SECONDS) to second.get(10, TimeUnit.SECONDS)
        } finally { aIn.close(); bIn.close(); aOut.close(); bOut.close(); executor.shutdownNow() }
    }
    @Test fun onlyExactIntersectionTransfersSignedCandidate() {
        val (a, b) = exchange("domain-a","item-a")
        assertTrue(a.overlap); assertNull(a.candidate)
        assertTrue(b.overlap); assertEquals("fixture-id", b.candidate?.externalId)
        assertEquals(RealResult(false,null) to RealResult(false,null), exchange("different","item-a"))
        assertEquals(RealResult(false,null) to RealResult(false,null), exchange("domain-a","different"))
    }
}
