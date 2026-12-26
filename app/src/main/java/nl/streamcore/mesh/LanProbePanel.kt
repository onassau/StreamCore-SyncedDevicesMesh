package nl.streamcore.mesh

import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.concurrent.Executors
import kotlinx.coroutines.delay

@Composable
internal fun LanProbePanel(activity: ComponentActivity, membership: DeviceMembership, peers: List<String>) {
    var interfaces by remember { mutableStateOf(emptyList<LanInterface>()) }
    var selected by remember { mutableStateOf<LanInterface?>(null) }
    var peer by remember { mutableStateOf<String?>(null) }
    var remote by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var active by remember { mutableStateOf<ProbeCancellation?>(null) }
    var discovery by remember { mutableStateOf<java.io.Closeable?>(null) }
    var hints by remember { mutableStateOf(emptyList<DiscoveryHint>()) }
    var announce by remember { mutableStateOf(false) }
    var announceBle by remember { mutableStateOf(false) }
    val blePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        status = if (it.values.all { granted -> granted }) mt("Bluetooth is toegestaan. Kies zoeken via BLE of start luisteren opnieuw.", "Bluetooth permission granted. Select BLE discovery or start listener again.")
            else mt("Bluetooth is niet toegestaan. mDNS en zelf invullen blijven mogelijk.", "Bluetooth permission denied. mDNS and manual entry remain available.")
    }
    var scopeLab by remember { mutableStateOf(false) }
    var deltaLab by remember { mutableStateOf(false) }
    var taskLab by remember { mutableStateOf(false) }
    var realMode by remember { mutableStateOf(false) }
    var realReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { realReady = RealHostBridge.current() != null; delay(500) } }
    var taskAvailable by remember { mutableStateOf(true) }
    var resetting by remember { mutableStateOf(false) }
    var resetConfirm by remember { mutableStateOf(false) }
    var differentProvider by remember { mutableStateOf(false) }
    var noOverlap by remember { mutableStateOf(false) }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val lan = remember { LocalLan(activity) }

    fun stopDiscovery() {
        discovery?.close()
        discovery = null
        hints = emptyList()
    }

    LaunchedEffect(discovery, hints) {
        if (discovery == null && hints.isNotEmpty()) {
            delay(20_000)
            hints = emptyList()
        }
    }

    fun stop() {
        stopDiscovery()
        active?.close()
        active = null
    }

    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (active != null || discovery != null) status = mt("Test gestopt.", "Probe stopped.")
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
            status = mt("Wissel op beide apparaten nieuwe ondertekende uitnodigingen uit om verbinding te maken.", "Exchange and review new signed invitations on both devices to enable transport.")
            return
        }
        val destination = LanAddresses.parse(remote)
        val destinationPort = port.toIntOrNull()
        if (!listen && (destination == null || destinationPort == null || destinationPort !in 1..65535 || !local.allows(destination))) {
            status = mt("Vul een privé-IPv4-adres in hetzelfde netwerk en een geldige poort in.", "Enter a private IPv4 address on the same subnet and a valid port.")
            return
        }
        val advertise = listen && announce
        val advertiseBle = listen && announceBle
        if (advertiseBle && !BlePermissions.granted(activity, true)) {
            blePermission.launch(BlePermissions.required(true))
            return
        }
        val real = if (realMode) RealHostBridge.current()?.takeIf { it.claim() } else null
        if (realMode && real == null) { status = mt("Start eerst een sessie voor een echte titel in StreamCore.", "Start a current real-item session in Core first."); return }
        val doDelta = !realMode && scopeLab && deltaLab
        val doTask = doDelta && taskLab
        val available = taskAvailable
        val offer = if (!realMode && scopeLab) ScopeLabOffer.fixture(listen, differentProvider, noOverlap) else null
        stop()
        val token = ProbeCancellation()
        active = token
        status = if (listen) mt("Luisteren starten…", "Starting listener…") else mt("Verbinden…", "Connecting…")
        worker.execute {
            fun update(message: String, done: Boolean = false) {
                activity.runOnUiThread {
                    if (active === token) {
                        status = message
                        if (done) active = null
                    }
                }
            }
            var advertisement: LanAdvertisement? = null
            var bleAdvertisement: BleAdvertisement? = null
            var scopeResult: ScopeProbeResult? = null
            var deltaResult: LabDeltaResult? = null
            try {
                val identity = MeshTlsIdentity.load()
                val delta = if (doDelta) LabDeltaAdapter(activity.applicationContext, membership, expected, checkNotNull(offer), taskMode = doTask, taskAvailable = available) else null
                if (listen) lan.listen(local, identity, membership, expected, token, offer, { scopeResult = it }, delta, { deltaResult = it }, real) { number ->
                    val waiting = mt("Wacht maximaal 45 seconden. Adres: ${local.address.hostAddress}  Poort: $number", "Waiting up to 45 seconds. Address: ${local.address.hostAddress}  Port: $number")
                    update(waiting)
                    if (advertiseBle) {
                        bleAdvertisement = runCatching {
                            BleAdvertisement(activity.applicationContext, local.address, number) { advertised ->
                                update(waiting + if (advertised) " · BLE discoverable" else " · BLE unavailable; use mDNS/manual")
                            }
                        }.getOrNull()
                        if (bleAdvertisement == null) update("$waiting · " + mt("BLE niet beschikbaar; gebruik mDNS of vul zelf in", "BLE unavailable; use mDNS/manual"))
                    }
                    if (advertise) {
                        advertisement = runCatching {
                            LanAdvertisement(activity.applicationContext, number) { advertised ->
                                update(waiting + if (advertised) " · Discoverable locally" else " · Use manual address")
                            }
                        }.getOrNull()
                        if (advertisement == null) update("$waiting · " + mt("Vul het adres zelf in", "Use manual address"))
                    }
                } else lan.connect(local, checkNotNull(destination), checkNotNull(destinationPort), identity, membership, expected, token, offer, { scopeResult = it }, delta, { deltaResult = it }, real)
                val result = scopeResult
                val delivered = deltaResult
                update(if (real != null) mt("Echte sessie voltooid. Bekijk het resultaat in StreamCore.", "Real scoped session completed. Review the result in Core.") else if (delivered != null) mt("Testsynchronisatie · ", "Synthetic sync · ") +
                    (if (delivered.reusedEpoch) "epoch reused" else "new epoch") + " · " +
                    "Sent ${delivered.sent} · received ${delivered.received} · skipped ${delivered.skipped}" +
                    (if (delivered.equalRoot) " · equal Merkle root" else " · journal receipt only") +
                    (when (delivered.task) {
                        LabTaskOutcome.LOCAL -> " · synthetic task reserved locally (released)"
                        LabTaskOutcome.PEER -> " · synthetic task reserved by peer (released)"
                        LabTaskOutcome.DEFERRED -> " · synthetic task deferred"
                        null -> ""
                    })
                    else if (result == null) mt("Vertrouwd apparaat bevestigd · TLS 1.3 · ping geslaagd.", "Verified trusted peer · TLS 1.3 · ping successful.")
                    else if (!result.sameProvider) mt("Overlaptest · andere aanbieder · geblokkeerd.", "Synthetic scope test · different provider · blocked.")
                    else mt("Overlaptest · zelfde aanbieder · ${result.commonItems} gedeelde titels.", "Synthetic scope test · same provider · ${result.commonItems} common items."), true)
            } catch (_: Exception) {
                update(mt("Test mislukt of verlopen. Controleer koppeling, lokaal netwerk, testmodus en testperiode.", "Probe failed or expired. Check pairing, local network, test mode and epoch state."), true)
            } finally { if (real != null) RealHostBridge.finish(real, null); advertisement?.close(); bleAdvertisement?.close(); token.close() }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(mt("Versleutelde netwerktest", "Encrypted LAN test"), style = MaterialTheme.typography.titleLarge)
        Text(mt("Kies op elk apparaat het andere als vertrouwd apparaat. Start luisteren op het ene en zoek of vul adres en poort in op het andere. Er gaan geen catalogusgegevens mee.", "On each device, select the other device as the trusted peer. Start listening on one, discover or enter its address and port on the other. No catalog data is sent."))
        OutlinedButton(enabled = active == null, onClick = {
            stopDiscovery()
            interfaces = runCatching { lan.interfaces() }.getOrDefault(emptyList())
            selected = interfaces.singleOrNull()
            status = if (interfaces.isEmpty()) mt("Geen geschikt wifi- of ethernetnetwerk met IPv4.", "No eligible Wi-Fi or Ethernet IPv4 network.") else ""
        }) { Text(mt("Lokaal netwerk zoeken", "Find local network")) }
        interfaces.forEach { iface ->
            Row {
                RadioButton(selected = selected == iface, onClick = { stopDiscovery(); selected = iface }, enabled = active == null)
                Text("${iface.address.hostAddress}/${iface.prefix}")
            }
        }
        Text(mt("Vertrouwd apparaat", "Trusted peer"))
        if (peers.isEmpty()) Text(mt("Koppel eerst beide apparaten.", "Pair both devices first."))
        peers.forEach { id ->
            Row {
                RadioButton(selected = peer == id, onClick = { stopDiscovery(); peer = id }, enabled = active == null)
                Text(id.chunked(8).joinToString(" "))
            }
        }
        val canStart = !resetting && active == null && selected != null && peers.any { it == peer }
        Row {
            Checkbox(checked = realMode, onCheckedChange = { realMode = it }, enabled = canStart && realReady)
            Text(if (realReady) mt("Echte kennis (één gekozen titel uit StreamCore)", "Real scoped knowledge (one selected Core item)") else mt("Echte kennis · start de sessie in StreamCore", "Real scoped knowledge · start session in Core"))
        }
        Row {
            Checkbox(checked = scopeLab, onCheckedChange = { scopeLab = it }, enabled = canStart && !realMode)
            Text(mt("Overlaptest met testgegevens (op beide apparaten aanzetten)", "Synthetic provider overlap test (enable on both devices)"))
        }
        if (scopeLab) {
            Row {
                Checkbox(checked = deltaLab, onCheckedChange = { deltaLab = it }, enabled = canStart)
                Text(mt("Ondertekende testwijzigingen uitwisselen (op beide apparaten aanzetten)", "Reconcile signed synthetic deltas (enable on both devices)"))
            }
            if (deltaLab) {
                Row {
                    Checkbox(checked = taskLab, onCheckedChange = { taskLab = it }, enabled = canStart)
                    Text(mt("Taakreservering testen (op beide apparaten aanzetten)", "Test task reservation (enable on both devices)"))
                }
                if (taskLab) Row {
                    Checkbox(checked = taskAvailable, onCheckedChange = { taskAvailable = it }, enabled = canStart)
                    Text(mt("Beschikbaar voor testtaak", "Available for synthetic task"))
                }
                TextButton(enabled = canStart, onClick = { resetConfirm = true }) { Text(mt("Testperiode van dit apparaat wissen", "Reset selected peer's lab epoch")) }
                if (resetConfirm) AlertDialog(onDismissRequest = { resetConfirm = false },
                    title = { Text(mt("Testgegevens wissen?", "Reset synthetic scope?")) },
                    text = { Text(mt("Wis op beide apparaten voordat je een nieuwe testperiode begint. Wachtende testgegevens van dit apparaat vervallen.", "Reset on both devices before creating a new epoch. Pending synthetic records from this peer are discarded.")) },
                    confirmButton = { TextButton(onClick = {
                        resetConfirm = false
                        stopDiscovery()
                        val resetPeer = checkNotNull(peer)
                        resetting = true
                        worker.execute {
                            val message = runCatching {
                                LabDeltaAdapter.reset(activity.applicationContext, membership, resetPeer)
                                mt("Testperiode hier gewist. Wis ook het andere apparaat voordat je opnieuw verbindt.", "Local lab epoch reset. Reset the other device before reconnecting.")
                            }.getOrDefault(mt("Wissen mislukt.", "Lab reset failed."))
                            activity.runOnUiThread { status = message; resetting = false }
                        }
                    }) { Text(mt("Wissen", "Reset")) } },
                    dismissButton = { TextButton(onClick = { resetConfirm = false }) { Text(mt("Annuleren", "Cancel")) } })
            }
            Row {
                Checkbox(checked = differentProvider, onCheckedChange = { differentProvider = it }, enabled = canStart)
                Text(mt("Andere testaanbieder gebruiken", "Use different synthetic provider"))
            }
            Row {
                Checkbox(checked = noOverlap, onCheckedChange = { noOverlap = it }, enabled = canStart)
                Text(mt("Testtitel zonder overlap gebruiken", "Use non-overlapping synthetic item"))
            }
        }
        Row {
            Checkbox(checked = announce, onCheckedChange = { announce = it }, enabled = canStart)
            Text(mt("Tijdelijk adres bekendmaken op het lokale netwerk", "Advertise temporary endpoint on local network"))
        }
        Row {
            Checkbox(checked = announceBle, onCheckedChange = { announceBle = it }, enabled = canStart)
            Text(mt("Tijdelijk adres bekendmaken via Bluetooth LE", "Advertise temporary endpoint over Bluetooth LE"))
        }
        Button(enabled = canStart, onClick = { start(true) }) { Text(mt("Eenmalig luisteren", "Start one-shot listener")) }
        OutlinedButton(enabled = canStart && discovery == null, onClick = {
            val iface = selected ?: return@OutlinedButton
            stopDiscovery()
            if (!lan.current(iface)) {
                status = mt("Kies het huidige lokale netwerk opnieuw.", "Select the current local network again.")
                return@OutlinedButton
            }
            status = mt("Zoeken naar apparaten in de buurt, maximaal 20 seconden…", "Finding nearby endpoints for up to 20 seconds…")
            val scan = runCatching {
                LanDiscovery(activity.applicationContext, { lan.current(iface) && iface.allows(it) },
                    { hints = it }, { message -> status = message; discovery = null })
            }.getOrNull()
            discovery = scan
            if (scan == null) status = mt("Zoeken niet beschikbaar. Een adres invullen kan nog wel.", "Discovery unavailable. Manual address entry still works.")
            else scan.start()
        }) { Text(mt("Apparaten in de buurt zoeken", "Find nearby endpoints")) }
        OutlinedButton(enabled = canStart && discovery == null, onClick = {
            val iface = selected ?: return@OutlinedButton
            if (!BlePermissions.granted(activity, false)) {
                blePermission.launch(BlePermissions.required(false))
                return@OutlinedButton
            }
            stopDiscovery()
            if (!lan.current(iface)) {
                status = mt("Kies het huidige lokale netwerk opnieuw.", "Select the current local network again.")
                return@OutlinedButton
            }
            status = mt("Zoeken via BLE, maximaal 20 seconden…", "Finding BLE endpoints for up to 20 seconds…")
            val scan = runCatching {
                BleDiscovery(activity.applicationContext, { lan.current(iface) && iface.allows(it) },
                    { hints = it }, { message -> status = message; discovery = null })
            }.getOrNull()
            discovery = scan
            if (scan == null) status = mt("BLE niet beschikbaar. Gebruik mDNS of vul zelf in.", "BLE unavailable. Use mDNS or manual entry.")
            else scan.start()
        }) { Text(mt("Apparaten in de buurt zoeken (BLE)", "Find nearby endpoints (BLE)")) }
        if (discovery != null) TextButton(onClick = { stopDiscovery(); status = mt("Zoeken gestopt.", "Discovery stopped.") }) {
            Text(mt("Zoeken stoppen", "Stop discovery"))
        }
        if (hints.isNotEmpty()) Text(mt("Niet-bevestigde adressen", "Unverified local endpoints"))
        hints.forEach { hint ->
            OutlinedButton(onClick = {
                remote = hint.address
                port = hint.port.toString()
                stopDiscovery()
                status = mt("Niet-bevestigd adres gekozen. Maak verbinding om het apparaat te controleren.", "Unverified endpoint selected. Connect to verify the selected peer.")
            }) { Text("${hint.address}:${hint.port}") }
        }
        OutlinedTextField(value = remote, onValueChange = { remote = it.take(15) }, enabled = active == null,
            label = { Text(mt("IPv4 van het andere apparaat", "Other device IPv4")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(value = port, onValueChange = { port = it.take(5) }, enabled = active == null,
            label = { Text(mt("Poort", "Port")) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(enabled = canStart, onClick = { start(false) }) { Text(mt("Verbinden en controleren", "Connect and verify")) }
        if (active != null) TextButton(onClick = { stop(); status = mt("Test gestopt.", "Probe stopped.") }) { Text(mt("Test stoppen", "Stop probe")) }
        if (status.isNotEmpty()) Text(status)
    }
}
