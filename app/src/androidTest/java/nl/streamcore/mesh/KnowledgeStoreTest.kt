package nl.streamcore.mesh

import androidx.test.platform.app.InstrumentationRegistry
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class KnowledgeStoreTest {
    @Test fun durableTransferConflictAndRevocation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = UUID.randomUUID().toString()
        val prefsA = "test-a-" + suffix
        val prefsB = "test-b-" + suffix
        val dbA = "test-knowledge-a-" + suffix
        val dbB = "test-knowledge-b-" + suffix
        fun keys() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val a = DeviceMembership(context, keys(), prefsA)
        val b = DeviceMembership(context, keys(), prefsB)
        val now = System.currentTimeMillis()
        val key = LookupKey("catalog", MediaType.MOVIE, "Example Film", 2025, "en")
        val fact = MetadataFact(key, "17")
        try {
            b.accept(a.invitation(now), a.fingerprint, true, now)
            a.accept(b.invitation(now), b.fingerprint, false, now)
            val signed = a.sign(fact, Provenance.HUMAN_CONFIRMATION, now, now + 100_000)
            val first = KnowledgeStore(context, a, dbA)
            assertEquals(IngestResult.ACCEPTED, first.ingest(signed, now))
            first.close()
            val restored = KnowledgeStore(context, a, dbA)
            val pack = try {
                assertEquals(fact, restored.candidates(key, now).single())
                assertEquals(IngestResult.DUPLICATE, restored.ingest(signed, now))
                KnowledgeWire.pack(restored.page(null, now).records)
            } finally { restored.close() }
            val two = KnowledgeStore(context, b, dbB)
            try {
                assertEquals(ImportSummary(1, 0, 0), two.importPack(pack, now))
                assertEquals(ImportSummary(0, 1, 0), two.importPack(pack, now))
                assertEquals(fact, two.candidates(key, now).single())
                assertTrue(two.candidates(key, now, true).isEmpty())
                assertEquals(IngestResult.ACCEPTED, two.ingest(b.sign(MetadataFact(key, "99"), Provenance.HUMAN_CONFIRMATION,
                    now, now + 100_000), now))
                assertEquals(2, two.candidates(key, now).size)
                b.revoke(a.fingerprint)
                assertEquals("99", two.candidates(key, now).single().externalId)
                assertEquals(ImportSummary(0, 0, 1), two.importPack(pack, now))
                assertEquals(b.fingerprint, two.page(null, now).records.single().claim.signer)
            } finally { two.close() }
        } finally {
            context.deleteDatabase(dbA); context.deleteDatabase(dbB)
            context.deleteSharedPreferences(prefsA); context.deleteSharedPreferences(prefsB)
        }
    }
}
