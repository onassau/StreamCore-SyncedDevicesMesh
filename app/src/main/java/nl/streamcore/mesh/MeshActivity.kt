package nl.streamcore.mesh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import java.util.Locale

class MeshActivity : ComponentActivity() {
    private var tap: TapController? = null
    /** The device that was paired last by touch; the screen shows it once. */
    internal val tapped = androidx.compose.runtime.mutableStateOf<String?>(null)
    internal fun tapSupport() = tap?.support() ?: TapSupport.NONE
    override fun onResume() { super.onResume(); tap?.resume() }
    override fun onPause() { tap?.pause(); super.onPause() }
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
        val intent = packageManager.getLaunchIntentForPackage("nl.streamcore")
            ?: packageManager.getLaunchIntentForPackage("nl.streamcore.uat") ?: return@runCatching false
        startActivity(intent)
        true
    }.getOrDefault(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val membership = runCatching { DeviceMembership(this, transportKeys = runCatching { DeviceIdentity.openTransport() }.getOrNull()) }.getOrNull()
        membership?.let { discardRevokedDeltas(it, it.revokedPeers()) }
        if (membership != null) tap = TapController(this, membership) { peer -> vibrate(); afterPairing(); tapped.value = peer }
        if (membership?.peers()?.isNotEmpty() == true) MeshPresenceService.enableByDefault(this)
        MeshPresenceService.apply(this)
        setContent {
            MeshExperience(this, membership, Locale.getDefault().language == "nl") { peers ->
                membership != null && discardRevokedDeltas(membership, peers)
            }
        }
    }
}
