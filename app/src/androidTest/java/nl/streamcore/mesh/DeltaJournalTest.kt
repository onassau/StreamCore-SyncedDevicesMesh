package nl.streamcore.mesh

import androidx.test.platform.app.InstrumentationRegistry
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.ECGenParameterSpec
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class DeltaJournalTest {
    @Test fun encryptedQueueReopenAckReplayScopeCapacityAndRevocation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = UUID.randomUUID().toString()
        val name = "test-delta-" + suffix
        val alias = "test-delta-key-" + suffix
        val aPrefs = "test-delta-a-" + suffix
        val bPrefs = "test-delta-b-" + suffix
        fun keys() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val senderKeys = keys()
        val sender = DeviceMembership(context, senderKeys, aPrefs)
        val receiver = DeviceMembership(context, keys(), bPrefs)
        val now = System.currentTimeMillis()
        val lookup = LookupKey("catalog", MediaType.MOVIE, "Synthetic Delta Film", 2025, "en")
        val scope = ProviderItemScope("a".repeat(64), "b".repeat(64))
        val expected = ScopedLookup(scope, lookup)
        val foreign = expected.copy(scope = ProviderItemScope("c".repeat(64), scope.itemToken))
        fun record(at: Long = now, id: String = "17", sc: ProviderItemScope = scope) =
            ScopedObservationCrypto.sign(ScopedAttestation(sc, Attestation(sender.household, sender.fingerprint,
                MetadataFact(lookup, id), Provenance.EXTERNAL_METADATA, at, now + 100_000)), senderKeys.private)
        val initial = record()
        val event = ScopedDeltaWire.eventId(initial)
        var eligible = true
        val allowed = { eligible }
        try {
            receiver.accept(sender.invitation(now), sender.fingerprint, true, now)
            val crypt = DeltaPayloadCipher.device(alias)
            val sealed = crypt.seal(event, ScopedDeltaWire.encode(initial))
            assertEquals(ScopedDeltaWire.encode(initial).toList(), crypt.open(event, sealed).toList())
            assertTrue(runCatching { crypt.open("f".repeat(64), sealed) }.isFailure)
            val damaged = sealed.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() }
            assertTrue(runCatching { crypt.open(event, damaged) }.isFailure)
            val first = DeltaJournal(context, receiver, crypt, name, 1, 1000)
            try {
                assertEquals(IngestResult.REJECTED, first.enqueue(initial, foreign, now, allowed))
                eligible = false
                assertEquals(IngestResult.REJECTED, first.enqueue(initial, expected, now, allowed))
                eligible = true
                assertEquals(IngestResult.ACCEPTED, first.enqueue(initial, expected, now, allowed))
                assertEquals(IngestResult.FULL, first.enqueue(record(id = "99"), expected, now, allowed))
                assertEquals(1, first.pendingCount())
                first.readableDatabase.rawQuery("SELECT payload FROM deltas", null).use {
                    assertTrue(it.moveToFirst())
                    assertFalse(String(it.getBlob(0), Charsets.UTF_8).contains("Synthetic Delta Film"))
                }
            } finally { first.close() }
            val restored = DeltaJournal(context, receiver, DeltaPayloadCipher.device(alias), name, 1, 1000)
            try {
                assertEquals(event, restored.pending(expected, now, allowed).single().eventId)
                assertTrue(restored.pending(foreign, now, allowed).isEmpty())
                eligible = false
                assertTrue(restored.pending(expected, now, allowed).isEmpty())
                assertFalse(restored.acknowledge(expected, event, now, allowed))
                eligible = true
                val newer = record(now + 1)
                val newEvent = ScopedDeltaWire.eventId(newer)
                assertEquals(IngestResult.ACCEPTED, restored.enqueue(newer, expected, now + 1, allowed))
                assertFalse(restored.acknowledge(expected, event, now + 1, allowed))
                assertTrue(restored.acknowledge(expected, newEvent, now + 1, allowed))
                assertTrue(restored.acknowledge(expected, newEvent, now + 1, allowed))
                assertEquals(0, restored.pendingCount())
                assertEquals(IngestResult.DUPLICATE, restored.enqueue(newer, expected, now + 1, allowed))
                assertEquals(IngestResult.REJECTED, restored.enqueue(initial, expected, now + 1, allowed))
                val later = record(now + 2)
                assertEquals(IngestResult.ACCEPTED, restored.enqueue(later, expected, now + 2, allowed))
                assertEquals(1, restored.cleanup(now + 1002))
                assertEquals(0, restored.pendingCount())
                assertFalse(restored.acknowledge(expected, ScopedDeltaWire.eventId(later), now + 1002, allowed))
                assertEquals(IngestResult.DUPLICATE, restored.enqueue(later, expected, now + 1002, allowed))
                val last = record(now + 1003)
                assertEquals(IngestResult.ACCEPTED, restored.enqueue(last, expected, now + 1003, allowed))
                receiver.revoke(sender.fingerprint)
                assertTrue(restored.pending(expected, now + 1003, allowed).isEmpty())
                assertEquals(1, restored.discardSigner(sender.fingerprint))
                assertEquals(0, restored.pendingCount())
                assertEquals(IngestResult.REJECTED, restored.enqueue(last, expected, now + 1003, allowed))
            } finally { restored.close() }
        } finally {
            context.deleteDatabase(name)
            context.deleteSharedPreferences(aPrefs); context.deleteSharedPreferences(bPrefs)
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
        }
    }
}
