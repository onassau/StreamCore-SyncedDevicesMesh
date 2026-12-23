package nl.streamcore.mesh

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Android callingPackage is supplied by the platform, never by an Intent extra. */
class MeshHostSetupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val grant = MeshHostGrant(this)
        val caller = callingPackage?.let(grant::inspect)
        if (caller == null) { setResult(Activity.RESULT_CANCELED); finish(); return }
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.systemBarsPadding().padding(20.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Connect local host", style = MaterialTheme.typography.headlineSmall)
                        Text("Allow this installed app to request Mesh status and synthetic test delivery only. No real catalog data is enabled.")
                        Text(caller.packageName)
                        SelectionContainer { Text(caller.fingerprint.chunked(8).joinToString(" ")) }
                        var confirm by remember { mutableStateOf(false) }
                        Row { Checkbox(checked = confirm, onCheckedChange = { confirm = it }); Text("I reviewed the current APK signer fingerprint.") }
                        Button(enabled = confirm, onClick = {
                            setResult(if (grant.grant(caller)) Activity.RESULT_OK else Activity.RESULT_CANCELED)
                            finish()
                        }) { Text("Trust this host") }
                        TextButton(onClick = { setResult(Activity.RESULT_CANCELED); finish() }) { Text("Cancel") }
                    }
                }
            }
        }
    }
}
