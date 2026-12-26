package nl.streamcore.mesh

import android.content.Context
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** One-time setup steps for the cross-app, two-device workflow. Runs only when the orchestrator
 * asks for it; uses the production pairing, trust and grant code with synthetic devices. */
@RunWith(AndroidJUnit4::class)
class MeshE2eFixture {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private fun step(name: String) = assumeTrue(args.getString("e2eStep") == name)
    private fun membership() = DeviceMembership(context, transportKeys = DeviceIdentity.openTransport())
    @Test fun prepare() {
        step("prepare")
        val grant = MeshHostGrant(context)
        assertTrue(grant.grant(requireNotNull(grant.inspect("nl.streamcore.uat"))))
        check(context.getSharedPreferences(TestTransport.PREFS, Context.MODE_PRIVATE).edit()
            .putInt("listen", requireNotNull(args.getString("listen")).toInt()).putInt("remote", requireNotNull(args.getString("remote")).toInt()).commit())
        MeshPresenceService.set(context, true)
        instrumentation.sendStatus(0, Bundle().apply { putString("e2eInvitation", membership().invitation(System.currentTimeMillis())) })
    }
    @Test fun accept() {
        step("accept")
        val m = membership(); val now = System.currentTimeMillis(); val code = requireNotNull(args.getString("invitation"))
        val review = m.review(code, now)
        m.accept(code, review.fingerprint, args.getString("join") == "true", now)
        m.rename(review.fingerprint, requireNotNull(args.getString("label")))
        assertEquals(1, m.peers().size)
        // Joining changes the household; hand over the invitation that reflects it.
        instrumentation.sendStatus(0, Bundle().apply { putString("e2eInvitation", m.invitation(now)) })
    }
    @Test fun revoke() {
        step("revoke")
        val m = membership(); m.peers().forEach { m.revoke(it) }; assertTrue(m.peers().isEmpty())
    }
    /** An app with the package name of StreamCore but another certificate has replaced the accepted one. */
    @Test fun strangerCore() {
        step("strangerCore")
        val grant = MeshHostGrant(context); val name = "nl.streamcore.uat"
        val prefs = context.getSharedPreferences("mesh_host_grant_v1", Context.MODE_PRIVATE)
        val seen = requireNotNull(grant.inspect(name))
        assertEquals(name, prefs.getString("package", null))
        assertNotEquals(requireNotNull(prefs.getString("fingerprint", null)), seen.fingerprint)
        assertNull(grant.current())
        assertFalse(grant.authorized(seen.uid) || grant.bundleAllowed() || grant.liveAllowed())
        CoreHostClient(context, grant).use { client ->
            assertThrows(HostUnavailable::class.java) { client.providers(ByteArray(32), setOf("a".repeat(64))) }
        }
    }
}
