package nl.streamcore.mesh

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MeshActivity : ComponentActivity() {
    private fun discardRevokedDeltas(membership: DeviceMembership, peers: List<String>): Boolean = runCatching {
        if (peers.isNotEmpty() && getDatabasePath("mesh_deltas_v1").exists()) {
            val journal = DeltaJournal(this, membership)
            try { peers.forEach { journal.discardSigner(it) } } finally { journal.close() }
        }
        if (peers.isNotEmpty()) peers.forEach { LabDeltaAdapter.reset(this, membership, it) }
        true
    }.getOrDefault(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val membership = runCatching { DeviceMembership(this, transportKeys = runCatching { DeviceIdentity.openTransport() }.getOrNull()) }.getOrNull()
        membership?.let { discardRevokedDeltas(it, it.revokedPeers()) }
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Synced Devices Mesh", style = MaterialTheme.typography.headlineMedium)
                        Text("Shared knowledge and task coordination")
                        if (membership == null) {
                            Text("Device identity unavailable. Pairing is disabled.")
                        } else {
                            var peers by remember { mutableStateOf(membership.peers()) }
                            var code by remember { mutableStateOf("") }
                            var reviewed by remember { mutableStateOf<PairingInvitation?>(null) }
                            var verified by remember { mutableStateOf(false) }
                            var join by remember { mutableStateOf(false) }
                            var status by remember { mutableStateOf("") }
                            var revoking by remember { mutableStateOf<String?>(null) }
                            var qrInvitation by remember { mutableStateOf<String?>(null) }
                            Text("This device", style = MaterialTheme.typography.titleLarge)
                            SelectionContainer { Text(membership.fingerprint.chunked(8).joinToString(" ")) }
                            Button(onClick = {
                                status = runCatching {
                                    val invitation = membership.invitation(System.currentTimeMillis())
                                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Mesh public invitation", invitation))
                                    "Invitation copied. Valid for 10 minutes."
                                }.getOrDefault("Unable to create invitation.")
                            }) { Text("Copy pairing invitation") }
                            Button(onClick = {
                                qrInvitation = runCatching { membership.invitation(System.currentTimeMillis()) }.getOrNull()
                                if (qrInvitation == null) status = "Unable to create invitation."
                            }) { Text("Show pairing QR") }
                            qrInvitation?.let { PairingQrDialog(it) { qrInvitation = null } }
                            HorizontalDivider()
                            Text("Pair a device", style = MaterialTheme.typography.titleLarge)
                            Text("Exchange invitations in both directions. Compare the full fingerprint with the other device in person.")
                            PairingScanButton(this@MeshActivity, onInvitation = { scanned ->
                                code = scanned
                                reviewed = runCatching { membership.review(scanned, System.currentTimeMillis()) }.getOrNull()
                                verified = false; join = false
                                status = if (reviewed == null) "Invalid, expired or revoked invitation." else "Compare fingerprints before trusting."
                            }, onStatus = { status = it })
                            OutlinedTextField(value = code, onValueChange = {
                                code = it.take(1024); reviewed = null; verified = false; join = false
                            }, label = { Text("Paste pairing invitation") }, modifier = Modifier.fillMaxWidth())
                            OutlinedButton(onClick = {
                                reviewed = runCatching { membership.review(code.trim(), System.currentTimeMillis()) }.getOrNull()
                                verified = false; join = false
                                status = if (reviewed == null) "Invalid, expired or revoked invitation." else ""
                            }, enabled = code.isNotBlank()) { Text("Review invitation") }
                            reviewed?.let { invitation ->
                                SelectionContainer { Text(invitation.fingerprint.chunked(8).joinToString(" ")) }
                                Text(if (invitation.transportKey == null) "Legacy invitation · local trust only" else "Signed transport key included")
                                Row { Checkbox(checked = verified, onCheckedChange = { verified = it }); Text("Full fingerprint matches the other device") }
                                val different = invitation.household != membership.household
                                if (different) {
                                    Row { Checkbox(checked = join, onCheckedChange = { join = it }); Text("Join this household (only if not previously paired)") }
                                }
                                Button(enabled = verified && (!different || join), onClick = {
                                    status = runCatching {
                                        membership.accept(code.trim(), invitation.fingerprint, join, System.currentTimeMillis())
                                        peers = membership.peers(); code = ""; reviewed = null
                                        "Device trusted locally. Exchange your invitation with the other device too."
                                    }.getOrDefault("Pairing not accepted.")
                                }) { Text("Trust device") }
                            }
                            if (status.isNotEmpty()) Text(status)
                            HorizontalDivider()
                            Text("Trusted devices", style = MaterialTheme.typography.titleLarge)
                            val revokedCount = remember(peers) { membership.revokedPeers().size }
                            if (revokedCount > 0) Text("Revoked identities: $revokedCount")
                            if (peers.isEmpty()) Text("No devices paired")
                            peers.forEach { peer ->
                                SelectionContainer { Text(peer.chunked(8).joinToString(" ")) }
                                TextButton(onClick = { revoking = peer }) { Text("Revoke device") }
                            }
                            revoking?.let { peer ->
                                AlertDialog(onDismissRequest = { revoking = null }, title = { Text("Revoke device?") },
                                    text = { Text("This device will no longer trust that identity. Revocation is local.") },
                                    confirmButton = { TextButton(onClick = {
                                        status = runCatching { membership.revoke(peer); peers = membership.peers()
                                            if (discardRevokedDeltas(membership, listOf(peer))) "Device revoked." else "Device revoked. Local queue cleanup will retry on next launch." }
                                            .getOrDefault("Revocation failed.")
                                        revoking = null
                                    }) { Text("Revoke") } },
                                    dismissButton = { TextButton(onClick = { revoking = null }) { Text("Cancel") } })
                            }
                            var showLan by remember { mutableStateOf(false) }
                            OutlinedButton(onClick = { showLan = !showLan }) {
                                Text(if (showLan) "Hide LAN test" else "Open encrypted LAN test")
                            }
                            if (showLan) LanProbePanel(this@MeshActivity, membership, peers)
                            var showKnowledge by remember { mutableStateOf(false) }
                            OutlinedButton(onClick = { showKnowledge = !showKnowledge }) {
                                Text(if (showKnowledge) "Hide knowledge exchange" else "Open knowledge exchange")
                            }
                            if (showKnowledge) KnowledgePanel(membership)
                            Text("No account required. Camera is optional. LAN tests are manual. Automatic synchronization is not yet available.")
                        }
                    }
                }
            }
        }
    }
}
