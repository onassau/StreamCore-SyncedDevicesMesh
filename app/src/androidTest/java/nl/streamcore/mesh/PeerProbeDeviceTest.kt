package nl.streamcore.mesh

import androidx.test.platform.app.InstrumentationRegistry
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class PeerProbeDeviceTest {
    @Test fun mutualTlsWithPairedKeystoreKeysAndRejectsWrongPeer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = UUID.randomUUID().toString()
        val aliases = listOf("probe-a-$suffix", "probe-b-$suffix", "probe-c-$suffix")
        val transport = aliases.map { "$it-transport" }
        val epochAlias = "epoch-$suffix"
        val stores = listOf("epoch-a-$suffix", "epoch-b-$suffix")
        val databases = listOf("lab-a-$suffix", "lab-b-$suffix")
        val worker = Executors.newSingleThreadExecutor()
        try {
            val a = DeviceMembership(context, DeviceIdentity.open(aliases[0]), aliases[0], DeviceIdentity.openTransport(transport[0]))
            val b = DeviceMembership(context, DeviceIdentity.open(aliases[1]), aliases[1], DeviceIdentity.openTransport(transport[1]))
            val c = DeviceMembership(context, DeviceIdentity.open(aliases[2]), aliases[2], DeviceIdentity.openTransport(transport[2]))
            val now = System.currentTimeMillis()
            b.accept(a.invitation(now), a.fingerprint, true, now)
            a.accept(b.invitation(now), b.fingerprint, false, now)
            c.accept(a.invitation(now), a.fingerprint, true, now)
            val aTls = MeshTlsIdentity.load(transport[0])
            val bTls = MeshTlsIdentity.load(transport[1])
            val cTls = MeshTlsIdentity.load(transport[2])
            val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
            // Loopback only in the isolated TLS test. The production LocalLan rejects loopback.
            fun probe(client: DeviceMembership, identity: MeshTlsIdentity, success: Boolean,
                scope: Boolean = false, different: Boolean = false, noOverlap: Boolean = false,
                deltaMode: Boolean = false, expectedDelta: LabDeltaResult? = null,
                taskMode: Boolean = false, aAvailable: Boolean = true, bAvailable: Boolean = true) {
                ProbeCancellation(15_000).use { serverCancel ->
                    ProbeCancellation(15_000).use { clientCancel ->
                        val ready = CompletableFuture<Int>()
                        val aOffer = if (scope) ScopeLabOffer.fixture(true) else null
                        val bOffer = if (scope) ScopeLabOffer.fixture(false, different, noOverlap) else null
                        val aDelta = if (deltaMode) LabDeltaAdapter(context, a, b.fingerprint, checkNotNull(aOffer),
                            LabEpochStore(context, DeltaPayloadCipher.device(epochAlias), stores[0]), databases[0], { now }, taskMode, aAvailable, TaskCoordinator()) else null
                        val bDelta = if (deltaMode) LabDeltaAdapter(context, client, a.fingerprint, checkNotNull(bOffer),
                            LabEpochStore(context, DeltaPayloadCipher.device(epochAlias), stores[1]), databases[1], { now }, taskMode, bAvailable, TaskCoordinator()) else null
                        val serverDelta = CompletableFuture<LabDeltaResult?>()
                        var clientDelta: LabDeltaResult? = null
                        val serverResult = CompletableFuture<ScopeProbeResult>()
                        var clientResult: ScopeProbeResult? = null
                        val server = worker.submit<Boolean> {
                            runCatching {
                                PeerProbe.listen(aTls, a, b.fingerprint, loopback, serverCancel,
                                    { it == loopback }, { ready.complete(it) },
                                    aOffer, { serverResult.complete(it) }, aDelta, { serverDelta.complete(it) })
                            }.also { if (success) it.getOrThrow() }.isSuccess
                        }
                        val port = ready.get(5, TimeUnit.SECONDS)
                        val result = runCatching {
                            PeerProbe.connect(identity, client, a.fingerprint, loopback, port, clientCancel,
                                bOffer, { clientResult = it }, bDelta, { clientDelta = it }) { Socket() }
                        }.also { if (success) it.getOrThrow() }.isSuccess
                        assertEquals(success, result)
                        assertEquals(success, server.get(10, TimeUnit.SECONDS))
                        if (deltaMode && success) {
                            val owner = if (taskMode && expectedDelta != null)
                                TaskReservationLab.choose(a.fingerprint, client.fingerprint, aAvailable, bAvailable) else null
                            fun expected(local: String): LabDeltaResult? = if (!taskMode || expectedDelta == null) expectedDelta
                                else expectedDelta.copy(task = if (owner == null) LabTaskOutcome.DEFERRED
                                    else if (owner == local) LabTaskOutcome.LOCAL else LabTaskOutcome.PEER)
                            assertEquals(expected(client.fingerprint), clientDelta)
                            assertEquals(expected(a.fingerprint), serverDelta.get(1, TimeUnit.SECONDS))
                        }
                        if (scope && success) {
                            val expected = ScopeProbeResult(!different, if (different || noOverlap) 0 else 1)
                            assertEquals(expected, clientResult)
                            assertEquals(expected, serverResult.get(1, TimeUnit.SECONDS))
                        }
                    }
                }
            }
            probe(b, bTls, true)
            probe(b, bTls, true, scope = true)
            probe(b, bTls, true, scope = true, different = true)
            probe(b, bTls, true, scope = true, noOverlap = true)
            probe(b, bTls, true, scope = true, deltaMode = true, different = true)
            probe(b, bTls, true, scope = true, deltaMode = true, noOverlap = true)
            probe(b, bTls, true, scope = true, deltaMode = true, expectedDelta = LabDeltaResult(false, 8, 8, 0, false))
            probe(b, bTls, true, scope = true, deltaMode = true, expectedDelta = LabDeltaResult(true, 0, 0, 8, true))
            probe(b, bTls, true, scope = true, deltaMode = true, taskMode = true,
                expectedDelta = LabDeltaResult(true, 0, 0, 8, true))
            probe(b, bTls, true, scope = true, deltaMode = true, taskMode = true, aAvailable = false,
                expectedDelta = LabDeltaResult(true, 0, 0, 8, true))
            probe(b, bTls, true, scope = true, deltaMode = true, taskMode = true, aAvailable = false, bAvailable = false,
                expectedDelta = LabDeltaResult(true, 0, 0, 8, true))
            probe(b, bTls, true, scope = true, deltaMode = true, taskMode = true, different = true)
            LabEpochStore(context, DeltaPayloadCipher.device(epochAlias), stores[0]).resetPeer(b.fingerprint)
            probe(b, bTls, false, scope = true, deltaMode = true)
            probe(c, cTls, false)
            probe(c, cTls, false, scope = true)
            a.revoke(b.fingerprint)
            assertTrue(runCatching { aTls.context(a, b.fingerprint) }.isFailure)
            assertTrue(runCatching { bTls.context(a, b.fingerprint) }.isFailure)
        } finally {
            worker.shutdownNow()
            (aliases + stores).forEach { context.deleteSharedPreferences(it) }
            databases.forEach { context.deleteDatabase(it) }
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); (aliases + transport + epochAlias).forEach { deleteEntry(it) } }
        }
    }
}
