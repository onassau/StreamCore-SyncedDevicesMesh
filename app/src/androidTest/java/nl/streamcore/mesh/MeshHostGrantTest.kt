package nl.streamcore.mesh

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Process
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** The caller must be the one allowed package, with its own user id and the certificate the user accepted. */
class MeshHostGrantTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext
    private val name = "test-host-grant-" + UUID.randomUUID()
    /** Never touches the real grant of the installed app. */
    private val context = object : ContextWrapper(target) {
        override fun getSharedPreferences(ignored: String, mode: Int): SharedPreferences = target.getSharedPreferences(name, mode)
    }
    private val prefs = target.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val grant = MeshHostGrant(context)
    /** The test APK is a separate app with its own package and user id. */
    private val host = requireNotNull(grant.inspect(instrumentation.context.packageName))
    @After fun clean() { target.deleteSharedPreferences(name) }

    @Test fun onlyTheAcceptedHostIsAuthorized() {
        assertFalse(grant.authorized(host.uid))
        assertTrue(grant.grant(host))
        assertEquals(host, grant.current())
        assertTrue(grant.authorized(host.uid) && grant.bundleAllowed() && grant.liveAllowed())
        for (uid in listOf(Process.myUid(), Process.SYSTEM_UID, 0, -1, host.uid + 1)) assertFalse("uid $uid", grant.authorized(uid))
        assertTrue(grant.revoke())
        assertFalse(grant.authorized(host.uid))
    }
    @Test fun samePackageWithAnotherCertificateIsRefused() {
        assertTrue(grant.grant(host))
        assertTrue(prefs.edit().putString("fingerprint", "0".repeat(64)).commit())
        assertNull(grant.current())
        assertFalse(grant.authorized(host.uid) || grant.bundleAllowed() || grant.liveAllowed())
    }
    @Test fun aClaimThatDiffersFromTheInstalledAppIsNeverStored() {
        assertFalse(grant.grant(host.copy(fingerprint = "0".repeat(64))))
        assertFalse(grant.grant(host.copy(uid = host.uid + 1)))
        assertFalse(grant.grant(host.copy(packageName = "nl.streamcore.not.installed")))
        assertNull(grant.current())
    }
    @Test fun unidentifiableCallersAreRefused() {
        assertNull(grant.inspect(target.packageName))
        assertNull(grant.inspect("nl.streamcore.not.installed"))
        assertNull(grant.inspect("x".repeat(201)))
        // Shares its user id with other system packages, so a message cannot be traced to one app.
        assertNull(grant.inspect("android"))
    }
}
