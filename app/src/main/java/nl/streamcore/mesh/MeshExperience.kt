package nl.streamcore.mesh

import androidx.compose.ui.platform.LocalContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.os.Build
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// Same palette and layout primitives as the separately maintained Metadata Companion.
private val darkColors=darkColorScheme(
    primary=Color(0xFFA6D8B5), onPrimary=Color(0xFF173B25), secondaryContainer=Color(0xFF304E39),
    primaryContainer=Color(0xFF254838), onPrimaryContainer=Color(0xFFC6F2D5),
    background=Color(0xFF101714), surface=Color(0xFF101714), surfaceVariant=Color(0xFF26362C), surfaceContainer=Color(0xFF1D2621),
    onSurface=Color(0xFFE7EEE9), onBackground=Color(0xFFE7EEE9), onSurfaceVariant=Color(0xFFB8C6BE)
)
private val lightColors=lightColorScheme(
    primary=Color(0xFF306743), onPrimary=Color.White, secondaryContainer=Color(0xFFD4EADB),
    primaryContainer=Color(0xFFD8EDE0), onPrimaryContainer=Color(0xFF153922),
    background=Color(0xFFF6FAF6), surface=Color(0xFFF6FAF6), surfaceVariant=Color(0xFFE9EFEA), surfaceContainer=Color(0xFFFFFFFF),
    onSurface=Color(0xFF17271D), onBackground=Color(0xFF17271D), onSurfaceVariant=Color(0xFF43564A)
)
internal class MeshCopy(private val nl:Boolean){
    operator fun invoke(n:String,e:String)=if(nl)n else e
}


@Composable
internal fun MeshExperience(activity: MeshActivity, membership: DeviceMembership?, nl: Boolean, discard: (List<String>) -> Boolean) {
    val t = MeshCopy(nl)
    val prefs = remember { activity.getSharedPreferences("mesh_experience_v1", Context.MODE_PRIVATE) }
    var step by rememberSaveable { mutableIntStateOf(prefs.getInt("step", 0).coerceIn(0, 5)) }
    var theme by rememberSaveable { mutableStateOf(prefs.getString("theme", "system") ?: "system") }
    var peers by remember { mutableStateOf(membership?.peers().orEmpty()) }
    var status by remember { mutableStateOf("") }
    fun go(value: Int) { step = value.coerceIn(0, 5); prefs.edit().putInt("step", step).apply(); status = "" }
    fun openCore() { if (!activity.openCore()) status = t("StreamCore is niet geïnstalleerd.","StreamCore is not installed.") }
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    BackHandler(enabled = step in 1..4) { go(step - 1) }
    MaterialTheme(colorScheme = if (dark) darkColors else lightColors) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.mesh_logo), contentDescription = null, modifier = Modifier.size(42.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("StreamCore", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Synced Devices Mesh", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = activity::finish) { Icon(Icons.Default.Close, t("Sluiten","Close")) }
                }
                if (step < 5) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(5) { i -> Box(Modifier.weight(1f).height(4.dp).background(
                        if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, CircleShape)) }
                }
                if (status.isNotBlank()) Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth()) {
                    Text(status, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                }
                key(step) {
                    Column(Modifier.weight(1f).widthIn(max = 620.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (membership == null) MeshPanel { Text(t("Apparaatidentiteit niet beschikbaar. Koppelen is uitgeschakeld.","Device identity unavailable. Pairing is disabled.")) }
                        when (step) {
                            0 -> {
                                MeshHeading(t("Samen sneller verrijken","Enrich faster together"), t("Laat je apparaten kennis delen en dubbel werk voorkomen.","Let your devices share knowledge and avoid duplicate work."))
                                MeshPanel {
                                    MeshLine(t("Gedeelde kennis","Shared knowledge"),t("Herbruik metadata-observaties","Reuse metadata observations"))
                                    HorizontalDivider()
                                    MeshLine(t("Slim synchroniseren","Smart synchronization"),t("Verzend alleen ontbrekende delta’s","Transfer only missing deltas"))
                                    HorizontalDivider()
                                    MeshLine(t("Samen taken uitvoeren","Coordinate tasks"),t("Taakreservering in ontwikkeling","Task reservation in development"))
                                }
                                MeshPanel { Text(t("Lokaal en privé","Local and private"),fontWeight=FontWeight.SemiBold)
                                    Text(t("Geen centraal account, advertenties of tracking. Je start synchronisatie vanuit een film in StreamCore.","No central account, ads or tracking. Start synchronization from a movie in StreamCore.")) }
                            }
                            1 -> {
                                MeshHeading(t("Vertrouwde apparaten","Trusted devices"),t("Koppel apparaten binnen je huishouden. Vergelijk de volledige vingerafdruk op beide apparaten.","Pair household devices. Compare the complete fingerprint on both devices."))
                                if (membership != null) MeshPanel { MeshPairing(activity, membership, peers, { peers = it }, discard, t) }
                            }
                            2 -> {
                                MeshHeading(t("Welke gegevens delen we?","What can be shared?"),t("Alleen dezelfde IPTV-provider én lokaal beschikbare, overeenkomende items komen in aanmerking.","Only the same IPTV provider and locally available overlapping items are eligible."))
                                MeshPanel {
                                    MeshLine(t("Provider- en itemoverlap","Provider and item overlap"),t("Exact domein plus lokale toegang","Exact domain plus local access"))
                                    HorizontalDivider()
                                    MeshLine(t("Geen tweede bibliotheek","No second library"),t("Core blijft eigenaar van catalogus en metadata","Core owns catalog and metadata"))
                                    HorizontalDivider()
                                    MeshLine(t("Versleutelde verbinding","Encrypted connection"),t("Ondertekende observaties, geen wachtwoorden of stream-URL’s","Signed observations, no passwords or stream URLs"))
                                }
                                MeshPanel { Text(t("Alleen bevestigde filmherkenning wordt gedeeld. Je catalogus, profielen en kijkgeschiedenis blijven op dit apparaat.","Only confirmed movie recognition is shared. Your catalog, profiles and watch history stay on this device.")) }
                            }
                            3 -> {
                                MeshHeading(t("Verbinding met StreamCore","Connect to StreamCore"),t("StreamCore blijft volledig zelfstandig werken. Bevestig daar één keer de toegang bij Instellingen, Add-ons, Synchronisatie tussen apparaten.","StreamCore remains fully standalone. Confirm access there once under Settings (Instellingen), Add-ons, Synchronisatie tussen apparaten."))
                                MeshReadiness(peers.size, t)
                                MeshAction(t("Open StreamCore","Open StreamCore"), onClick = ::openCore)
                            }
                            4 -> {
                                MeshHeading(t("Klaar voor gebruik","Ready to use"),t("Bekijk de beschikbare functies. Je kunt alles later aanpassen.","Review available features. Change your settings later."))
                                MeshReadiness(peers.size, t)
                                MeshAction(t("Open StreamCore","Open StreamCore"), onClick = ::openCore)
                            }
                            else -> {
                                MeshHeading(t("Overzicht","Overview"),t("Beheer apparaten, synchronisatie en mogelijkheden.","Manage devices, synchronization and capabilities."))
                                ElevatedCard(colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(if (peers.isEmpty()) t("Niet gekoppeld","Not paired") else t("Vertrouwde apparaten: ","Trusted devices: ") + peers.size,
                                            style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                        Text(t("Synchroniseer vanuit een film in StreamCore","Synchronize from a movie in StreamCore"), color = MaterialTheme.colorScheme.onPrimaryContainer)
                                        Button(onClick = ::openCore) { Text(t("Open StreamCore","Open StreamCore")) }
                                    }
                                }
                                MeshReadiness(peers.size, t)
                                if (membership != null) {
                                    MeshSection(t("Apparaten & koppelen","Devices & pairing"), initiallyOpen = peers.isEmpty()) {
                                        MeshPairing(activity, membership, peers, { peers = it }, discard, t)
                                    }
                                    MeshPanel {
                                        var background by remember { mutableStateOf(MeshPresenceService.enabled(activity)) }
                                        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                                        Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) {
                                            background = !background; MeshPresenceService.set(activity, background)
                                            if (background && Build.VERSION.SDK_INT >= 33) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                        }, verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(t("Altijd beschikbaar","Always available"), style = MaterialTheme.typography.titleSmall)
                                                Text(t("Ontvang ook kennis als StreamCore gesloten is. Toont een vaste melding.","Also receive knowledge while StreamCore is closed. Shows a permanent notification."), style = MaterialTheme.typography.bodySmall)
                                            }
                                            Switch(checked = background, onCheckedChange = null)
                                        }
                                    }
                                    MeshSection(t("Verbindingstest (diagnose)","Connection test (diagnostics)")) {
                                        LanProbePanel(activity, membership, peers)
                                    }
                                    MeshSection(t("Kennisuitwisseling (test)","Knowledge exchange (lab)"), Icons.Default.Info) {
                                        KnowledgePanel(membership)
                                    }
                                }
                                MeshSection(t("Voorkeuren","Preferences")) {
                                    Text(t("Weergave","Appearance"), fontWeight = FontWeight.SemiBold)
                                    listOf("system" to t("Systeem","System"), "light" to t("Licht","Light"), "dark" to t("Donker","Dark")).forEach { (id,label) ->
                                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.RadioButton) {
                                            theme = id; prefs.edit().putString("theme", id).apply()
                                        }, verticalAlignment = Alignment.CenterVertically) {
                                            RadioButton(selected = theme == id, onClick = null, modifier = Modifier.padding(horizontal = 12.dp)); Text(label)
                                        }
                                    }
                                    val hostGrant = remember { MeshHostGrant(activity) }
                                    var host by remember { mutableStateOf(hostGrant.current()) }
                                    Text(if (host != null) t("Core-host gekoppeld","Core host paired") else t("Geen Core-host gekoppeld","No Core host paired"))
                                    if (host != null) OutlinedButton(onClick = { if (hostGrant.revoke()) host = null }) { Text(t("Trek hosttoegang in","Revoke host access")) }
                                    MeshAction(t("Onboarding opnieuw bekijken","Review onboarding")) { go(0) }
                                }
                                MeshSection(t("Over & diagnostiek","About & diagnostics"), Icons.Default.Info) {
                                    Text("Synced Devices Mesh · 0.5.0-alpha", style = MaterialTheme.typography.labelMedium)
                                    Text(t("Bevestigde kennis van filmbundels synchroniseert via het lokale netwerk.","Confirmed movie bundle knowledge synchronizes over the local network."))
                                    Text("IPTV, the way it should be. Powerful. No ads. No nonsense.")
                                }
                            }
                        }
                    }
                }
                if (step < 5) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (step > 0) OutlinedButton(onClick = { go(step - 1) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Default.ArrowBack, t("Terug","Back"), Modifier.size(18.dp))
                    }
                    if (step in 1..3) TextButton(onClick = { go(step + 1) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(t("Overslaan","Skip")) }
                    Button(onClick = { go(step + 1) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("onboarding-next")) {
                        Text(if (step == 4) t("Naar dashboard","Go to dashboard") else t("Verder","Continue"))
                    }
                }
            }
        }
    }
}

@Composable private fun MeshHeading(title: String, subtitle: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
@Composable private fun MeshPanel(content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}
@Composable private fun MeshAction(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(label) }
}
@Composable private fun MeshLine(title: String, detail: String, ready: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
            Icon(if (ready) Icons.Default.CheckCircle else Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@Composable private fun MeshReadiness(count: Int, t: MeshCopy) {
    MeshPanel {
        MeshLine(t("Apparaten","Devices"), if (count > 0) t("Lokaal vertrouwd: ","Locally trusted: ") + count else t("Koppelen optioneel","Pairing optional"), count > 0)
        HorizontalDivider()
        MeshLine(t("Lokale synchronisatie","Local synchronization"),t("Versleuteld via het lokale netwerk","Encrypted over the local network"))
        HorizontalDivider()
        MeshLine(t("Core-integratie","Core integration"),if (MeshHostGrant(LocalContext.current).bundleAllowed()) t("Toegestaan","Allowed") else t("Eenmalig bevestigen in StreamCore","Confirm once in StreamCore"))
    }
}
@Composable private fun MeshSection(label: String, icon: ImageVector = Icons.Default.Settings, initiallyOpen: Boolean = false,
    content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(initiallyOpen) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { open = !open }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon,null,tint = MaterialTheme.colorScheme.primary)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,null)
        }
        if (open) Column(Modifier.padding(start = 16.dp,end = 16.dp,bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable private fun MeshPairing(activity: MeshActivity, membership: DeviceMembership, peers: List<String>,
    onPeers: (List<String>) -> Unit, discard: (List<String>) -> Boolean, t: MeshCopy) {
    var code by remember { mutableStateOf("") }
    var reviewed by remember { mutableStateOf<PairingInvitation?>(null) }
    var verified by remember { mutableStateOf(false) }
    var join by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var revoking by remember { mutableStateOf<String?>(null) }
    var qrInvitation by remember { mutableStateOf<String?>(null) }
    Text(t("Dit apparaat","This device"), style = MaterialTheme.typography.titleLarge)
    SelectionContainer { Text(membership.fingerprint.chunked(8).joinToString(" ")) }
    Button(onClick = {
        status = runCatching {
            val invitation = membership.invitation(System.currentTimeMillis())
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(t("Mesh-uitnodiging","Mesh public invitation"), invitation))
            t("Uitnodiging gekopieerd. 10 minuten geldig.","Invitation copied. Valid for 10 minutes.")
        }.getOrDefault(t("Uitnodiging maken mislukt.","Unable to create invitation."))
    }) { Text(t("Kopieer uitnodiging","Copy pairing invitation")) }
    Button(onClick = {
        qrInvitation = runCatching { membership.invitation(System.currentTimeMillis()) }.getOrNull()
        if (qrInvitation == null) status = t("Uitnodiging maken mislukt.","Unable to create invitation.")
    }) { Text(t("Toon QR-code","Show pairing QR")) }
    qrInvitation?.let { PairingQrDialog(it) { qrInvitation = null } }
    HorizontalDivider()
    Text(t("Koppel een apparaat","Pair a device"), style = MaterialTheme.typography.titleLarge)
    Text(t("Wissel uitnodigingen in beide richtingen uit. Vergelijk persoonlijk de volledige vingerafdruk.","Exchange invitations in both directions. Compare the full fingerprint with the other device in person."))
    PairingScanButton(activity, onInvitation = { scanned ->
        code = scanned
        reviewed = runCatching { membership.review(scanned, System.currentTimeMillis()) }.getOrNull()
        verified = false; join = false
        status = if (reviewed == null) t("Ongeldige, verlopen of ingetrokken uitnodiging.","Invalid, expired or revoked invitation.") else t("Vergelijk de vingerafdrukken voordat je vertrouwt.","Compare fingerprints before trusting.")
    }, onStatus = { status = it })
    OutlinedTextField(value = code, onValueChange = {
        code = it.take(1024); reviewed = null; verified = false; join = false
    }, label = { Text(t("Plak uitnodiging","Paste pairing invitation")) }, modifier = Modifier.fillMaxWidth())
    OutlinedButton(onClick = {
        reviewed = runCatching { membership.review(code.trim(), System.currentTimeMillis()) }.getOrNull()
        verified = false; join = false
        status = if (reviewed == null) t("Ongeldige, verlopen of ingetrokken uitnodiging.","Invalid, expired or revoked invitation.") else ""
    }, enabled = code.isNotBlank()) { Text(t("Controleer uitnodiging","Review invitation")) }
    reviewed?.let { invitation ->
        SelectionContainer { Text(invitation.fingerprint.chunked(8).joinToString(" ")) }
        Text(if (invitation.transportKey == null) t("Oude uitnodiging · alleen lokaal vertrouwen","Legacy invitation · local trust only") else t("Ondertekende transportsleutel aanwezig","Signed transport key included"))
        Row { Checkbox(checked = verified, onCheckedChange = { verified = it }); Text(t("Volledige vingerafdruk komt overeen","Full fingerprint matches the other device")) }
        val different = invitation.household != membership.household
        if (different) {
            Row { Checkbox(checked = join, onCheckedChange = { join = it }); Text(t("Word onderdeel van dit huishouden (alleen indien nog niet gekoppeld)","Join this household (only if not previously paired)")) }
        }
        Button(enabled = verified && (!different || join), onClick = {
            status = runCatching {
                membership.accept(code.trim(), invitation.fingerprint, join, System.currentTimeMillis())
                onPeers(membership.peers()); code = ""; reviewed = null
                t("Apparaat lokaal vertrouwd. Wissel ook jouw uitnodiging uit.","Device trusted locally. Exchange your invitation with the other device too.")
            }.getOrDefault(t("Koppeling niet geaccepteerd.","Pairing not accepted."))
        }) { Text(t("Vertrouw apparaat","Trust device")) }
    }
    if (status.isNotEmpty()) Text(status)
    HorizontalDivider()
    Text(t("Vertrouwde apparaten","Trusted devices"), style = MaterialTheme.typography.titleLarge)
    val revokedCount = remember(peers) { membership.revokedPeers().size }
    if (revokedCount > 0) Text(t("Ingetrokken identiteiten: ","Revoked identities: ") + revokedCount)
    if (peers.isEmpty()) Text(t("Geen apparaten gekoppeld","No devices paired"))
    peers.forEach { peer ->
        var label by remember(peer) { mutableStateOf(membership.label(peer)) }
        OutlinedTextField(value = label, onValueChange = { label = it.take(40); runCatching { membership.rename(peer, label) } },
            label = { Text(t("Naam op dit apparaat","Name on this device")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        SelectionContainer { Text(peer.chunked(8).joinToString(" "), style = MaterialTheme.typography.bodySmall) }
        TextButton(onClick = { revoking = peer }) { Text(t("Trek vertrouwen in","Revoke device")) }
    }
    revoking?.let { peer ->
        AlertDialog(onDismissRequest = { revoking = null }, title = { Text(t("Vertrouwen intrekken?","Revoke device?")) },
            text = { Text(t("Dit apparaat vertrouwt die identiteit niet meer. Intrekking is lokaal.","This device will no longer trust that identity. Revocation is local.")) },
            confirmButton = { TextButton(onClick = {
                status = runCatching { membership.revoke(peer); onPeers(membership.peers())
                    if (discard(listOf(peer))) t("Vertrouwen ingetrokken.","Device revoked.") else t("Vertrouwen ingetrokken. Opschoning wordt opnieuw geprobeerd bij de volgende start.","Device revoked. Local queue cleanup will retry on next launch.") }
                    .getOrDefault(t("Intrekking mislukt.","Revocation failed."))
                revoking = null
            }) { Text(t("Intrekken","Revoke")) } },
            dismissButton = { TextButton(onClick = { revoking = null }) { Text(t("Annuleren","Cancel")) } })
    }
    
}
