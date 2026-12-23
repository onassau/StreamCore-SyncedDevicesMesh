package nl.streamcore.mesh

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.Assert.*
import java.security.KeyStore
import java.util.UUID

class DeviceMembershipTest {
    @Test fun bilateralPairingAndPersistentRevocation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = UUID.randomUUID().toString()
        val aAlias = "mesh-test-a-" + suffix
        val bAlias = "mesh-test-b-" + suffix
        val aName = "mesh-test-a-" + suffix
        val bName = "mesh-test-b-" + suffix
        try {
            val aKey = DeviceIdentity.open(aAlias)
            val bKey = DeviceIdentity.open(bAlias)
            assertNull(aKey.private.encoded)
            val a = DeviceMembership(context, aKey, aName)
            val b = DeviceMembership(context, bKey, bName)
            val now = System.currentTimeMillis()
            val invite = a.invitation(now)
            val reviewed = b.review(invite, now)
            assertEquals(a.fingerprint, reviewed.fingerprint)
            assertTrue(runCatching { b.accept(invite, a.fingerprint, false, now) }.isFailure)
            assertTrue(runCatching { b.accept(invite, b.fingerprint, true, now) }.isFailure)
            b.accept(invite, a.fingerprint, true, now)
            assertEquals(a.household, b.household)
            a.accept(b.invitation(now), b.fingerprint, false, now)
            val restored = DeviceMembership(context, DeviceIdentity.open(aAlias), aName)
            assertEquals(a.fingerprint, restored.fingerprint)
            assertEquals(listOf(b.fingerprint), restored.peers())
            assertTrue(runCatching { DeviceMembership(context, bKey, aName) }.isFailure)
            val lookup = LookupKey("catalog", MediaType.MOVIE, "Example Film", 2025, "en")
            val fact = MetadataFact(lookup, "17")
            val observation = ObservationCrypto.sign(Attestation(a.household, b.fingerprint, fact,
                Provenance.LOCAL_ANALYSIS, now, now + 1000), bKey.private)
            assertTrue(restored.newIndex().ingest(observation, now))
            restored.revoke(b.fingerprint)
            val after = DeviceMembership(context, aKey, aName)
            assertTrue(after.peers().isEmpty())
            assertEquals(listOf(b.fingerprint), after.revokedPeers())
            assertFalse(after.newIndex().ingest(observation, now))
            assertTrue(runCatching { after.accept(b.invitation(now), b.fingerprint, false, now) }.isFailure)
        } finally {
            context.deleteSharedPreferences(aName)
            context.deleteSharedPreferences(bName)
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(aAlias); deleteEntry(bAlias) }
        }
    }
}
