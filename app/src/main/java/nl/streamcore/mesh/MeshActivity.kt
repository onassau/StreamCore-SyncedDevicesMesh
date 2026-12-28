package nl.streamcore.mesh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class MeshActivity : ComponentActivity() {
    private var tap: TapController? = null
    /** The device that was paired last by touch; the screen shows it once. */
    internal val tapped = androidx.compose.runtime.mutableStateOf<String?>(null)
    private var resumed = false
    /** Also starts touch pairing when NFC was switched on while this screen was already open. */
    internal fun tapSupport(): TapSupport { if (resumed) tap?.resume(); return tap?.support() ?: TapSupport.NONE }
    override fun onResume() { super.onResume(); resumed = true; tap?.resume() }
    override fun onPause() { resumed = false; tap?.pause(); super.onPause() }
    /** This device is reachable while the app is on screen, also without background availability. */
    override fun onStart() { super.onStart(); runCatching { MeshSyncEngine.get(this).acquire(OWNER) } }
    override fun onStop() { runCatching { MeshSyncEngine.get(this).release(OWNER) }; super.onStop() }
    private companion object { const val OWNER = "screen" }
    /** From now on both devices should find each other without any further step. */
    internal fun afterPairing() { MeshPresenceService.enableByDefault(this); MeshPresenceService.apply(this); runCatching { MeshSyncEngine.get(this).nudge() } }
    private fun vibrate() = runCatching {
        @Suppress("DEPRECATION")
        (getSystemService(VIBRATOR_SERVICE) as android.os.Vibrator).vibrate(android.os.VibrationEffect.createOneShot(80, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun discardRevokedDeltas(membership: DeviceMembership, peers: List<String>): Boolean = runCatching {
        if (peers.isNotEmpty() && getDatabasePath("mesh_deltas_v1").exists()) {
            val journal = DeltaJournal(this, membership)
            try { peers.forEach { journal.discardSigner(it) } } finally { journal.close() }
        }
        if (peers.isNotEmpty()) MeshSyncEngine.get(this).let { engine -> peers.forEach(engine::revoked) }
        if (peers.isNotEmpty()) peers.forEach { LabDeltaAdapter.reset(this, membership, it) }
        true
    }.getOrDefault(false)

    internal fun openCore(): Boolean = runCatching {
        // A test build belongs to StreamCore Test first, the release to StreamCore.
        val hosts = listOf("nl.streamcore", "nl.streamcore.uat").let { if (packageName.endsWith(".uat")) it.reversed() else it }
        val intent = hosts.firstNotNullOfOrNull(packageManager::getLaunchIntentForPackage) ?: return@runCatching false
        startActivity(intent)
        true
    }.getOrDefault(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MeshLanguage.attach(this)
        val membership = runCatching { DeviceMembership(this, transportKeys = runCatching { DeviceIdentity.openTransport() }.getOrNull()) }.getOrNull()
        membership?.let { discardRevokedDeltas(it, it.revokedPeers()) }
        if (membership != null) tap = TapController(this, membership) { peer -> vibrate(); afterPairing(); tapped.value = peer }
        if (membership?.peers()?.isNotEmpty() == true) MeshPresenceService.enableByDefault(this)
        MeshPresenceService.apply(this)
        setContent {
            MeshExperience(this, membership, MeshLanguage.nl) { peers ->
                membership != null && discardRevokedDeltas(membership, peers)
            }
        }
    }
}
