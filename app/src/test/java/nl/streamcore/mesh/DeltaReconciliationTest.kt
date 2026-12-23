package nl.streamcore.mesh

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class DeltaReconciliationTest {
    private val scope = ProviderItemScope("a".repeat(64), "b".repeat(64))

    private fun records(): List<SignedScopedObservation> {
        val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        return (1..4).map { n ->
            val lookup = LookupKey("mesh-lab", MediaType.MOVIE, "Synthetic fixture common", 2020, "en")
            val claim = Attestation("c".repeat(64), ObservationCrypto.peerId(key.public),
                MetadataFact(lookup, "fixture-$n"), Provenance.LOCAL_ANALYSIS, 1, 1000)
            ScopedObservationCrypto.sign(ScopedAttestation(scope, claim), key.private)
        }
    }

    @Test fun canonicalMerkleRootAndBounds() {
        val a = "00".repeat(32)
        val b = "ff".repeat(32)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", LabDeltaProtocol.hex(DeltaMerkle.root(emptyList())))
        assertEquals("7f9c9e31ac8256ca2f258583df262dbc7d6f68f2a03043d5c99a4ae5a7396ce9", LabDeltaProtocol.hex(DeltaMerkle.root(listOf(a))))
        assertArrayEquals(DeltaMerkle.root(listOf(a,b)), DeltaMerkle.root(listOf(b,a)))
        assertFalse(DeltaMerkle.root(listOf(a)).contentEquals(DeltaMerkle.root(listOf(a,b))))
        assertTrue(runCatching { DeltaMerkle.root(listOf(a,a)) }.isFailure)
        assertTrue(runCatching { DeltaMerkle.root(List(17) { "%064x".format(it) }) }.isFailure)
    }

    private fun page(records: List<SignedScopedObservation>, committed: MutableSet<String>, interruptAfter: Int? = null):
        Pair<Result<Int>, Result<ReceivedPage>> {
        val aIn = PipedInputStream(8192)
        val bIn = PipedInputStream(8192)
        val aOut = PipedOutputStream(bIn)
        val bOut = PipedOutputStream(aIn)
        val workers = Executors.newFixedThreadPool(2)
        try {
            val a = workers.submit<Result<Int>> {
                runCatching { DeltaReconciliation.send(DataInputStream(aIn), DataOutputStream(aOut), scope, records) {} }
            }
            val b = workers.submit<Result<ReceivedPage>> {
                runCatching {
                    DeltaReconciliation.receive(DataInputStream(bIn), DataOutputStream(bOut), scope, {},
                        { committed.toSet() }, { it in committed }) { record ->
                        committed.add(ScopedDeltaWire.eventId(record))
                        if (committed.size == interruptAfter) error("Connection lost after local commit")
                        IngestResult.ACCEPTED
                    }
                }.also { bOut.close(); bIn.close() }
            }
            return a.get(5, TimeUnit.SECONDS) to b.get(5, TimeUnit.SECONDS)
        } finally {
            aIn.close(); bIn.close(); aOut.close(); bOut.close(); workers.shutdownNow()
        }
    }

    @Test fun interruptedCommitResumesOnlyMissingThenRootFastPath() {
        val records = records()
        val receipts = mutableSetOf<String>()
        val failed = page(records, receipts, interruptAfter = 2)
        assertTrue(failed.first.isFailure && failed.second.isFailure)
        assertEquals(2, receipts.size)
        val resumed = page(records, receipts)
        assertEquals(2, resumed.first.getOrThrow())
        assertEquals(ReceivedPage(2, 2, false), resumed.second.getOrThrow())
        val same = page(records, receipts)
        assertEquals(0, same.first.getOrThrow())
        assertEquals(ReceivedPage(0, 4, true), same.second.getOrThrow())
    }

    @Test fun invalidRequestMaskRejectedBeforeSendingRecord() {
        val response = ByteArrayOutputStream().also {
            DataOutputStream(it).apply { writeByte(1); writeShort(16) } // index four is outside four records
        }
        val output = ByteArrayOutputStream()
        assertTrue(runCatching {
            DeltaReconciliation.send(DataInputStream(ByteArrayInputStream(response.toByteArray())),
                DataOutputStream(output), scope, records()) {}
        }.isFailure)
        assertEquals(33 + 4 * 32, output.size())
    }

    @Test fun malformedRootAndOversizedCountRejected() {
        fun rejected(count: Int, extra: ByteArray) {
            val input = byteArrayOf(count.toByte()) + ByteArray(32) + extra
            assertTrue(runCatching {
                DeltaReconciliation.receive(DataInputStream(ByteArrayInputStream(input)),
                    DataOutputStream(ByteArrayOutputStream()), scope, {}, { emptySet() }, { false }) {
                    error("Must not admit")
                }
            }.isFailure)
        }
        rejected(17, byteArrayOf())
        rejected(1, ByteArray(32))
    }
}
