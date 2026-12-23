package nl.streamcore.mesh

import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class KnowledgeWireTest {
    private val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val lookup = LookupKey("catalog", MediaType.MOVIE, "Example Film", 2025, "en")
    private val fact = MetadataFact(lookup, "17")
    private val claim = Attestation("a".repeat(64), ObservationCrypto.peerId(key.public), fact,
        Provenance.EXTERNAL_METADATA, 1, 1000)
    @Test fun packRoundTripAndBounds() {
        val record = ObservationCrypto.sign(claim, key.private)
        val pack = KnowledgeWire.pack(listOf(record))
        val decoded = KnowledgeWire.unpack(pack).single()
        assertEquals(claim, decoded.claim)
        assertTrue(ObservationCrypto.verify(decoded, key.public))
        assertTrue(runCatching { KnowledgeWire.unpack(pack + 0.toByte()) }.isFailure)
        assertTrue(runCatching { KnowledgeWire.unpack(pack.copyOf(pack.size - 1)) }.isFailure)
        assertTrue(runCatching { KnowledgeWire.pack(List(129) { record }) }.isFailure)
        assertTrue(runCatching { KnowledgeWire.unpack(ByteArray(KnowledgeWire.MAX_PACK_BYTES + 1)) }.isFailure)
        val changed = SignedObservation(claim.copy(fact = MetadataFact(lookup, "99")), record.signature())
        assertFalse(ObservationCrypto.verify(KnowledgeWire.unpack(KnowledgeWire.pack(listOf(changed))).single(), key.public))
    }
    @Test fun ipcRequestStrictOperationVersionAndLeaseBounds() {
        val id = UUID.randomUUID().toString()
        val lease = UUID.randomUUID().toString()
        val operation = MeshIpcContract.Operation.RESERVE
        val scope = ProviderItemScope("a".repeat(64), "b".repeat(64))
        val scoped = ScopedLookup(scope, lookup)
        MeshIpcContract.Request(1, id, operation, MeshIpcContract.Payload.Reserve(scoped, 100))
        MeshIpcContract.Request(1, id, MeshIpcContract.Operation.COMPLETE, MeshIpcContract.Payload.Complete(scoped, lease, "17", Provenance.HUMAN_CONFIRMATION))
        assertTrue(runCatching { MeshIpcContract.Request(1, id, MeshIpcContract.Operation.COMPLETE, MeshIpcContract.Payload.Complete(scoped, lease, "", Provenance.HUMAN_CONFIRMATION)) }.isFailure)
        assertTrue(runCatching { MeshIpcContract.Request(2, id, operation, MeshIpcContract.Payload.Reserve(scoped, 100)) }.isFailure)
        assertTrue(runCatching { MeshIpcContract.Request(1, id, operation, MeshIpcContract.Payload.Reserve(scoped, 60001)) }.isFailure)
        assertTrue(runCatching { MeshIpcContract.Request(1, id, operation, MeshIpcContract.Payload.Release(scope, lease)) }.isFailure)
        assertTrue(runCatching { MeshIpcContract.Request(1, id, MeshIpcContract.Operation.CANCEL, MeshIpcContract.Payload.Cancel(scope, id)) }.isFailure)
    }
}
