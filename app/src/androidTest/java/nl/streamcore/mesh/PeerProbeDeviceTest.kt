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
                scope: Boolean = false, different: Boolean = false, noOverlap: Boolean = false) {
                ProbeCancellation(15_000).use { serverCancel ->
                    ProbeCancellation(15_000).use { clientCancel ->
                        val ready = CompletableFuture<Int>()
                        val serverResult = CompletableFuture<ScopeProbeResult>()
                        var clientResult: ScopeProbeResult? = null
                        val server = worker.submit<Boolean> {
                            runCatching {
                                PeerProbe.listen(aTls, a, b.fingerprint, loopback, serverCancel,
                                    { it == loopback }, { ready.complete(it) },
                                    if (scope) ScopeLabOffer.fixture(true) else null, { serverResult.complete(it) })
                            }.also { if (success) it.getOrThrow() }.isSuccess
                        }
                        val port = ready.get(5, TimeUnit.SECONDS)
                        val result = runCatching {
                            PeerProbe.connect(identity, client, a.fingerprint, loopback, port, clientCancel,
                                if (scope) ScopeLabOffer.fixture(false, different, noOverlap) else null,
                                { clientResult = it }) { Socket() }
                        }.also { if (success) it.getOrThrow() }.isSuccess
                        assertEquals(success, result)
                        assertEquals(success, server.get(10, TimeUnit.SECONDS))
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
            probe(c, cTls, false)
            probe(c, cTls, false, scope = true)
            a.revoke(b.fingerprint)
            assertTrue(runCatching { aTls.context(a, b.fingerprint) }.isFailure)
            assertTrue(runCatching { bTls.context(a, b.fingerprint) }.isFailure)
        } finally {
            worker.shutdownNow()
            aliases.forEach { context.deleteSharedPreferences(it) }
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); (aliases + transport).forEach { deleteEntry(it) } }
        }
    }
}
