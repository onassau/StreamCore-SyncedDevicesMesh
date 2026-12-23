package nl.streamcore.mesh

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.security.KeyStore
import java.util.UUID

class MeshHostLabTest {
    @Test fun onlyVerifiedSyntheticFixturesCanBeDeliveredAndNoImplicitAck() {
        // Unique instrumentation database, never the owner's lab DB.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = UUID.randomUUID().toString()
        val name = "test-host-lab-db-" + suffix
        val alias = "test-host-lab-" + suffix
        val senderName = "test-host-sender-" + suffix
        val receiverName = "test-host-receiver-" + suffix
        fun keys() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val sender = DeviceMembership(context, keys(), senderName, keys())
        val receiver = DeviceMembership(context, keys(), receiverName)
        val now = System.currentTimeMillis()
        val scope = ProviderItemScope("a".repeat(64), "b".repeat(64))
        val fixture = MetadataFact(LookupKey("mesh-lab", MediaType.MOVIE, "Synthetic fixture common", 2020, "nl"), "fixture-001")
        val unrelated = MetadataFact(fixture.lookup.copy(title = "Other fictional fixture"), "fixture-001")
        context.deleteDatabase(name)
        try {
            receiver.accept(sender.invitation(now), sender.fingerprint, true, now)
            val observation = sender.signLabDelta(scope, fixture, now, now + 60_000)
            val other = sender.signLabDelta(scope, unrelated, now, now + 60_000)
            DeltaJournal(context, receiver, DeltaPayloadCipher.device(alias), name).use { journal ->
                assertEquals(IngestResult.ACCEPTED, journal.enqueue(observation, ScopedLookup(scope, fixture.lookup), now) { true })
                assertEquals(IngestResult.ACCEPTED, journal.enqueue(other, ScopedLookup(scope, unrelated.lookup), now) { true })
                val expected = MeshHostWire.record(ScopedDeltaWire.eventId(observation), "nl")
                assertEquals(listOf(expected), journal.syntheticHostRecords(now))
                assertEquals(2, journal.pendingCount())
                receiver.revoke(sender.fingerprint)
                assertTrue(journal.syntheticHostRecords(now).isEmpty())
            }
        } finally {
            context.deleteDatabase(name)
            context.deleteSharedPreferences(senderName)
            context.deleteSharedPreferences(receiverName)
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
        }
    }
}
