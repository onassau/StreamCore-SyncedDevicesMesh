package nl.streamcore.mesh

import androidx.compose.ui.platform.LocalContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.os.Build
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
@Composable internal fun MeshTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = MaterialTheme(colorScheme = if (dark) darkColors else lightColors, content = content)
internal class MeshCopy(private val nl:Boolean){
    operator fun invoke(n:String,e:String)=if(nl)n else e
}


@Composable
internal fun MeshExperience(activity: MeshActivity, membership: DeviceMembership?, nl: Boolean, discard: (List<String>) -> Boolean) {
    val t = MeshCopy(nl)
    val prefs = remember { activity.getSharedPreferences("mesh_experience_v1", Context.MODE_PRIVATE) }
    val version = remember { activity.packageManager.getPackageInfo(activity.packageName, 0).let { it.versionName + " · build " + it.longVersionCode } }
    var step by rememberSaveable { mutableIntStateOf(prefs.getInt("step", 0).coerceIn(0, 5)) }
    var theme by rememberSaveable { mutableStateOf(prefs.getString("theme", "system") ?: "system") }
    var peers by remember { mutableStateOf(membership?.peers().orEmpty()) }
    var status by remember { mutableStateOf("") }
    fun go(value: Int) { step = value.coerceIn(0, 5); prefs.edit().putInt("step", step).apply(); status = "" }
    fun openCore() { if (!activity.openCore()) status = t("StreamCore is niet geïnstalleerd.","StreamCore is not installed.") }
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    BackHandler(enabled = step in 1..4) { go(step - 1) }
    MeshTheme(dark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.mesh_logo), contentDescription = null, modifier = Modifier.size(42.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("StreamCore", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Synced Devices Mesh", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(t("Versie ","Version ") + version, Modifier.testTag("app-version"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                MeshHeading(t("Vertrouwde apparaten","Trusted devices"),t("Koppel je eigen apparaten. Daarna vertrouwen ze elkaar.","Pair your own devices. They trust each other from then on."))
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
                                MeshPanel { Text(t("Herkenning, beschrijving en afbeeldingen van films worden gedeeld. Je catalogus, profielen en kijkgeschiedenis blijven op dit apparaat.","Recognition, descriptions and artwork of movies are shared. Your catalog, profiles and watch history stay on this device.")) }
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
                                    Text(t("Taal van de app","App language"), fontWeight = FontWeight.SemiBold)
                                    listOf("nl" to "🇳🇱 Nederlands", "en" to "🇬🇧 English").forEach { (id,label) ->
                                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.RadioButton) { MeshLanguage.choose(activity, id) }.testTag("language-" + id),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            RadioButton(selected = MeshLanguage.nl == (id == "nl"), onClick = null, modifier = Modifier.padding(horizontal = 12.dp)); Text(label)
                                        }
                                    }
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
                                    Text("Synced Devices Mesh · " + version, style = MaterialTheme.typography.labelMedium)
                                    Text(t("Metadata van films synchroniseert via het lokale netwerk.","Movie metadata synchronizes over the local network."))
                                    Text("IPTV, the way it should be. Powerful. No ads. No nonsense.")
                                }
                                MeshSupportNote(t)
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

/** The project's own page; ways to donate stand there, so the app names no payment service. Same address in every app. */
private const val SUPPORT_PAGE = "https://github.com/onassau/StreamCore/blob/develop/SUPPORT.md"
/** A personal note at the end of the overview. It never appears elsewhere, counts nothing and unlocks nothing. */
@Composable private fun MeshSupportNote(t: MeshCopy) {
    val context = LocalContext.current
    MeshPanel {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Image(painterResource(R.drawable.coffee_cup),null,Modifier.size(40.dp))
            Text(t("Met veel plezier gemaakt","Made with joy"),style=MaterialTheme.typography.titleMedium)
        }
        Text(t("Ik heb Synced Devices Mesh met veel plezier ontwikkeld en hoop dat jij er net zoveel plezier van hebt. Geen reclame, geen abonnement, geen gedoe. Heeft het je avond een beetje leuker gemaakt? Dan mag je me trakteren op een koffie.","I had a lot of fun building Synced Devices Mesh and hope you have just as much fun using it. No ads, no subscription, no nonsense. Did it make your evening a little better? Then you are welcome to buy me a coffee."),style=MaterialTheme.typography.bodyMedium)
        Text("— oNassau",style=MaterialTheme.typography.bodyMedium,fontStyle=FontStyle.Italic)
        Button(onClick={
            runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(SUPPORT_PAGE)))}
                .onFailure{Toast.makeText(context,t("Geen browser beschikbaar.","No browser available."),Toast.LENGTH_LONG).show()}
        },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("support-open")){Icon(Icons.Default.Favorite,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text(t("Trakteer op een koffie","Buy me a coffee"))}
        Text(t("Opent de steunpagina in je browser. Helemaal vrijwillig: de app blijft compleet, ook zonder.","Opens the support page in your browser. Entirely voluntary: the app stays complete without it."),style=MaterialTheme.typography.bodySmall)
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

private fun problemText(problem: SyncProblem, t: MeshCopy) = when (problem) {
    SyncProblem.NO_NETWORK -> t("Geen wifi of vast netwerk gevonden op dit apparaat.","No Wi-Fi or wired network found on this device.")
    SyncProblem.NOT_FOUND -> t("Het andere apparaat is niet gevonden. Zet beide op dezelfde wifi en open daar StreamCore of deze app. Een gastnetwerk houdt apparaten vaak gescheiden.","The other device was not found. Put both on the same Wi-Fi and open StreamCore or this app there. A guest network often keeps devices apart.")
    SyncProblem.NOT_TRUSTED -> t("Een apparaat antwoordt, maar vertrouwt dit apparaat niet. Koppel beide apparaten opnieuw.","A device answers but does not trust this device. Pair both devices again.")
    SyncProblem.UPDATE -> t("Het andere apparaat heeft een andere versie van deze app. Werk beide bij.","The other device has a different version of this app. Update both.")
    SyncProblem.CORE -> t("StreamCore kon op een van beide apparaten niet antwoorden. Open StreamCore daar en controleer de toegang.","StreamCore could not answer on one of the devices. Open StreamCore there and check its access.")
}

@Composable private fun MeshPairing(activity: MeshActivity, membership: DeviceMembership, peers: List<String>,
    onPeers: (List<String>) -> Unit, discard: (List<String>) -> Boolean, t: MeshCopy) {
    var status by remember { mutableStateOf("") }
    var revoking by remember { mutableStateOf<String?>(null) }
    var showing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun done(peer: String) { onPeers(membership.peers()); status = t("Gekoppeld met ","Paired with ") + membership.label(peer) + "." }
    LaunchedEffect(activity.tapped.value) { activity.tapped.value?.let { done(it); activity.tapped.value = null } }
    var support by remember { mutableStateOf(activity.tapSupport()) }
    LaunchedEffect(Unit) { while (true) { support = activity.tapSupport(); kotlinx.coroutines.delay(1_000) } }
    Text(when (support) {
        TapSupport.READY -> t("Open deze app op beide apparaten en houd ze met de achterkant tegen elkaar.","Open this app on both devices and hold them back to back.")
        TapSupport.OFF -> t("Zet NFC aan om te koppelen door de apparaten tegen elkaar te houden, of gebruik de koppelcode.","Turn on NFC to pair by holding the devices together, or use the pairing code.")
        TapSupport.NONE -> t("Dit apparaat heeft geen NFC. Toon hier de code en scan die met het andere apparaat, of andersom.","This device has no NFC. Show the code here and scan it with the other device, or the other way round.")
    }, modifier = Modifier.testTag("pairing-help"))
    Button(onClick = { showing = true }, modifier = Modifier.fillMaxWidth()) { Text(t("Toon koppelcode","Show pairing code")) }
    if (showing) PairingQrDialog(activity, membership, t, { showing = false; activity.afterPairing(); done(it) }) { showing = false }
    PairingScanButton(activity, t, onOffer = { offer ->
        status = t("Koppelen…","Pairing…")
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching {
                val now = System.currentTimeMillis()
                val both = PairingLink.answer(activity, offer, membership.invitation(now))
                membership.acceptInPerson(offer.invitation, now) to both
            }.getOrNull() }
            if (result == null) status = t("Code ongeldig of verlopen. Toon een nieuwe code.","Code invalid or expired. Show a new code.")
            else {
                activity.afterPairing(); done(result.first)
                if (!result.second) status = t("Bijna klaar: het andere apparaat was niet bereikbaar. Scan nu met dat apparaat de code van dit apparaat.","Almost done: the other device could not be reached. Now scan the code of this device with it.")
            }
        }
    }, onStatus = { status = it })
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
        var last by remember(peer) { mutableStateOf(0L) }
        LaunchedEffect(peer) { while (true) { last = runCatching { MeshSyncEngine.get(activity).lastContact(peer) }.getOrDefault(0L); kotlinx.coroutines.delay(3_000) } }
        Text(if (last == 0L) t("Nog geen contact gehad","No contact yet") else t("Laatste contact: ","Last contact: ") +
            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(last)), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { revoking = peer }) { Text(t("Trek vertrouwen in","Revoke device")) }
    }
    var problem by remember { mutableStateOf<SyncProblem?>(null) }
    LaunchedEffect(Unit) { while (true) { problem = runCatching { MeshSyncEngine.get(activity).problem }.getOrNull(); kotlinx.coroutines.delay(3_000) } }
    if (peers.isNotEmpty()) problem?.let { Text(problemText(it, t), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("sync-problem")) }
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
