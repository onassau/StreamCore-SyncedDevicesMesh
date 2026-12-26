package nl.streamcore.mesh

import android.content.Context
import android.content.pm.PackageManager
import java.security.MessageDigest

/** Only an explicitly reviewed calling APK and its CURRENT signer set is trusted. */
internal class MeshHostGrant(private val context: Context) {
    private val prefs = context.getSharedPreferences("mesh_host_grant_v1", Context.MODE_PRIVATE)
    data class Host(val packageName: String, val fingerprint: String, val uid: Int)
    fun inspect(packageName: String): Host? = runCatching {
        if (packageName == context.packageName || packageName.length > 200) return null
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val uid = info.applicationInfo?.uid ?: return null
        if (pm.getPackagesForUid(uid)?.toSet() != setOf(packageName)) return null
        val signers = info.signingInfo?.apkContentsSigners ?: return null
        if (signers.isEmpty() || signers.size > 8) return null
        val fingerprint = signers.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
        }.sorted().joinToString(":")
        Host(packageName, fingerprint, uid)
    }.getOrNull()
    fun grant(host: Host): Boolean = inspect(host.packageName) == host &&
        prefs.edit().putString("package", host.packageName).putString("fingerprint", host.fingerprint).putInt("consent", LIVE_CONSENT).commit()
    fun current(): Host? {
        val name = prefs.getString("package", null) ?: return null
        return inspect(name)?.takeIf { it.fingerprint == prefs.getString("fingerprint", null) }
    }
    fun authorized(uid: Int): Boolean = uid >= 0 && current()?.uid == uid
    /** Grants from versions that promised synthetic data only need one new explicit confirmation. */
    fun bundleAllowed(): Boolean = prefs.getInt("consent", 0) >= CONSENT && current() != null
    /** Taking part in something live is a separate, later promise and needs its own confirmation. */
    fun liveAllowed(): Boolean = prefs.getInt("consent", 0) >= LIVE_CONSENT && current() != null
    fun revoke(): Boolean = prefs.edit().clear().commit()
    private companion object { const val CONSENT = 2; const val LIVE_CONSENT = 3 }
}
