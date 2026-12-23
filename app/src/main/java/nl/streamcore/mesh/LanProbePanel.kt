package nl.streamcore.mesh

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.concurrent.Executors

@Composable
internal fun LanProbePanel(activity: ComponentActivity, membership: DeviceMembership, peers: List<String>) {
    var interfaces by remember { mutableStateOf(emptyList<LanInterface>()) }
    var selected by remember { mutableStateOf<LanInterface?>(null) }
    var peer by remember { mutableStateOf<String?>(null) }
    var remote by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var active by remember { mutableStateOf<ProbeCancellation?>(null) }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val lan = remember { LocalLan(activity) }

    fun stop() {
        active?.close()
        active = null
    }

    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (active != null) status = "Probe stopped."
                stop()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose {
            activity.lifecycle.removeObserver(observer)
            stop()
            worker.shutdownNow()
        }
    }
    LaunchedEffect(peers) {
        if (peers.none { it == peer }) {
            stop()
            peer = null
        }
    }

    fun start(listen: Boolean) {
        val local = selected ?: return
        val expected = peer?.takeIf { it in peers } ?: return
        if (membership.trustedTransportKey(expected) == null) {
            status = "Exchange and review new signed invitations on both devices to enable transport."
            return
        }
        val destination = LanAddresses.parse(remote)
        val destinationPort = port.toIntOrNull()
        if (!listen && (destination == null || destinationPort == null || destinationPort !in 1..65535 || !local.allows(destination))) {
            status = "Enter a private IPv4 address on the same subnet and a valid port."
            return
        }
        stop()
        val token = ProbeCancellation()
        active = token
        status = if (listen) "Starting listener…" else "Connecting…"
        worker.execute {
            fun update(message: String, done: Boolean = false) {
                activity.runOnUiThread {
                    if (active === token) {
                        status = message
                        if (done) active = null
                    }
                }
            }
            try {
                val identity = MeshTlsIdentity.load()
                if (listen) lan.listen(local, identity, membership, expected, token) { number ->
                    update("Waiting up to 45 seconds. Address: ${local.address.hostAddress}  Port: $number")
                } else lan.connect(local, checkNotNull(destination), checkNotNull(destinationPort), identity, membership, expected, token)
                update("Verified trusted peer · TLS 1.3 · ping successful.", true)
            } catch (_: Exception) {
                update("Probe failed or expired. Check pairing, local network and address.", true)
            } finally { token.close() }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Encrypted LAN test", style = MaterialTheme.typography.titleLarge)
        Text("On each device, select the other device as the trusted peer. Start listening on one, enter its address and port on the other. No catalog data is sent.")
        OutlinedButton(enabled = active == null, onClick = {
            interfaces = runCatching { lan.interfaces() }.getOrDefault(emptyList())
            selected = interfaces.singleOrNull()
            status = if (interfaces.isEmpty()) "No eligible Wi-Fi or Ethernet IPv4 network." else ""
        }) { Text("Find local network") }
        interfaces.forEach { iface ->
            Row {
                RadioButton(selected = selected == iface, onClick = { selected = iface }, enabled = active == null)
                Text("${iface.address.hostAddress}/${iface.prefix}")
            }
        }
        Text("Trusted peer")
        if (peers.isEmpty()) Text("Pair both devices first.")
        peers.forEach { id ->
            Row {
                RadioButton(selected = peer == id, onClick = { peer = id }, enabled = active == null)
                Text(id.chunked(8).joinToString(" "))
            }
        }
        val canStart = active == null && selected != null && peers.any { it == peer }
        Button(enabled = canStart, onClick = { start(true) }) { Text("Start one-shot listener") }
        OutlinedTextField(value = remote, onValueChange = { remote = it.take(15) }, enabled = active == null,
            label = { Text("Other device IPv4") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(value = port, onValueChange = { port = it.take(5) }, enabled = active == null,
            label = { Text("Port") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(enabled = canStart, onClick = { start(false) }) { Text("Connect and verify") }
        if (active != null) TextButton(onClick = { stop(); status = "Probe stopped." }) { Text("Stop probe") }
        if (status.isNotEmpty()) Text(status)
    }
}
