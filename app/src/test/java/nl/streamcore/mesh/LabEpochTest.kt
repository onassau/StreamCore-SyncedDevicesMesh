package nl.streamcore.mesh

import org.junit.Assert.*
import org.junit.Test

class LabEpochTest {
    @Test fun stableAcrossSessionsAndBoundToPairDomainAndEpoch() {
        val secret = ByteArray(32) { 7 }
        val a = LabDeltaProtocol.scope(secret, "house:peerA:peerB:provider.example.invalid")
        assertEquals(a, LabDeltaProtocol.scope(secret.copyOf(), "house:peerA:peerB:provider.example.invalid"))
        assertNotEquals(a, LabDeltaProtocol.scope(secret, "house:peerA:peerC:provider.example.invalid"))
        assertNotEquals(a, LabDeltaProtocol.scope(secret, "house:peerA:peerB:other.example.invalid"))
        assertNotEquals(a, LabDeltaProtocol.scope(ByteArray(32) { 8 }, "house:peerA:peerB:provider.example.invalid"))
        assertNotEquals(a.providerToken, a.itemToken)
    }
}
