package nl.streamcore.mesh

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun KnowledgePanel(membership: DeviceMembership) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(membership) { KnowledgeStore(context, membership) }
    DisposableEffect(store) { onDispose { store.close() } }
    var namespace by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var locale by remember { mutableStateOf("en") }
    var externalId by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(MediaType.MOVIE) }
    var status by remember { mutableStateOf("") }
    var candidates by remember { mutableStateOf<List<MetadataFact>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var cursor by remember { mutableStateOf<String?>(null) }
    val lookup = runCatching { LookupKey(namespace.trim(), type, title.trim(), year.toInt(), locale.trim()) }.getOrNull()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                status = try {
                    val page = withContext(Dispatchers.IO) {
                        val page = store.page(cursor, System.currentTimeMillis())
                        val bytes = KnowledgeWire.pack(page.records)
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        page
                    }
                    cursor = page.nextCursor
                    "Exported ${page.records.size} signed records. " +
                        if (page.nextCursor != null) mt("Er zijn meer pagina's.", "More pages available.") else mt("Einde van deze momentopname.", "End of current snapshot.")
                } catch (_: Exception) { mt("Exporteren mislukt.", "Export failed.") } finally { busy = false }
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                status = try {
                    val result = withContext(Dispatchers.IO) {
                        val bytes = checkNotNull(context.contentResolver.openInputStream(uri)).use { KnowledgeWire.readBounded(it) }
                        store.importPack(bytes, System.currentTimeMillis())
                    }
                    "${result.accepted} imported · ${result.duplicates} already known · ${result.rejected} rejected"
                } catch (_: Exception) { mt("Ongeldig pakket of importeren mislukt.", "Invalid pack or import failed.") } finally { busy = false }
            }
        }
    }
    HorizontalDivider()
    Text(mt("Kennis uitwisselen", "Knowledge exchange"), style = MaterialTheme.typography.titleLarge)
    Text(mt("Offline proefversie. Alleen ondertekende herkenning; de catalogus verandert niet vanzelf.", "Offline preview. Only signed metadata identities; no automatic catalog updates."))
    OutlinedTextField(namespace, { namespace = it.take(64); candidates = emptyList() }, label = { Text(mt("Metadatabron", "Metadata namespace")) }, modifier = Modifier.fillMaxWidth())
    Row {
        FilterChip(selected = type == MediaType.MOVIE, onClick = { type = MediaType.MOVIE; candidates = emptyList() }, label = { Text(mt("Film", "Movie")) })
        FilterChip(selected = type == MediaType.SERIES, onClick = { type = MediaType.SERIES; candidates = emptyList() }, label = { Text("Series") })
    }
    OutlinedTextField(title, { title = it.take(256); candidates = emptyList() }, label = { Text(mt("Titel", "Title")) }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(year, { year = it.take(4); candidates = emptyList() }, label = { Text(mt("Jaar", "Year")) }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(locale, { locale = it.take(6); candidates = emptyList() }, label = { Text(mt("Taal", "Locale")) }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(externalId, { externalId = it.take(64) }, label = { Text(mt("Metadata-ID", "Metadata ID")) }, modifier = Modifier.fillMaxWidth())
    Button(enabled = lookup != null && !busy, onClick = {
        val key = lookup ?: return@Button
        busy = true
        scope.launch {
            status = try {
                candidates = withContext(Dispatchers.IO) { store.candidates(key, System.currentTimeMillis()) }
                when (candidates.size) { 0 -> mt("Geen recente waarnemingen.", "No fresh observations."); 1 -> mt("Eén kandidaat; controleer zelf.", "One candidate; verify locally."); else -> mt("Tegenstrijdige waarnemingen; controle nodig.", "Conflicting observations; review required.") }
            } catch (_: Exception) { mt("Zoeken mislukt.", "Lookup failed.") } finally { busy = false }
        }
    }) { Text(mt("Zoeken in lokale kennis", "Search local knowledge")) }
    candidates.forEach { Text(mt("Kandidaat: ${it.externalId}", "Candidate: ${it.externalId}")) }
    OutlinedButton(enabled = lookup != null && externalId.isNotBlank() && !busy, onClick = {
        val key = lookup ?: return@OutlinedButton
        val id = externalId.trim()
        busy = true
        scope.launch {
            status = try {
                val result = withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    store.ingest(membership.sign(MetadataFact(key, id), Provenance.HUMAN_CONFIRMATION,
                        now, now + 30L * 24 * 60 * 60 * 1000), now)
                }
                mt("Lokale waarneming: ${result.name.lowercase()}", "Local observation: ${result.name.lowercase()}")
            } catch (_: Exception) { mt("Ongeldige waarneming of opslaan mislukt.", "Invalid observation or storage failure.") } finally { busy = false }
        }
    }) { Text(mt("Zelf bevestigde herkenning vastleggen", "Record manually confirmed identity")) }
    HorizontalDivider()
    Text(mt("Zelf een pakket overzetten", "Manual pack transfer"), style = MaterialTheme.typography.titleMedium)
    Text(mt("Bestanden bevatten titels en ondertekende waarnemingen in leesbare vorm, niet versleuteld. Deel ze alleen met vertrouwde huisgenoten en kies lokale opslag.", "Files contain titles and signed observations in readable form, not encrypted. Share only with trusted household members. Choose local storage."))
    OutlinedButton(enabled = !busy, onClick = { save.launch("streamcore-mesh.pack") }) {
        Text(if (cursor == null) mt("Kennispagina exporteren", "Export knowledge page") else mt("Volgende kennispagina exporteren", "Export next knowledge page"))
    }
    if (cursor != null) TextButton(enabled = !busy, onClick = { cursor = null }) { Text(mt("Export opnieuw beginnen", "Restart export")) }
    OutlinedButton(enabled = !busy, onClick = { open.launch(arrayOf("application/octet-stream", "application/*")) }) { Text(mt("Ondertekend kennispakket importeren", "Import signed knowledge pack")) }
    if (status.isNotEmpty()) Text(status)
}
