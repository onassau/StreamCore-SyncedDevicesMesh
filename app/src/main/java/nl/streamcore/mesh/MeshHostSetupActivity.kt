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
        MeshLanguage.attach(this)
        MeshLanguage.choose(this, intent.getStringExtra(MeshLanguage.EXTRA))
        val nl = MeshLanguage.nl
        // During the first start of StreamCore the button is the one confirmation; it still names app and signature.
        val short = intent.getBooleanExtra(MeshLanguage.ONBOARDING, false)
        setContent {
            MeshTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.systemBarsPadding().padding(20.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(if (nl) "StreamCore verbinden" else "Connect StreamCore", style = MaterialTheme.typography.headlineSmall)
                        Text(if (nl) "Sta deze app toe om filmherkenning, beschrijvingen en afbeeldingen te delen met je gekoppelde apparaten en te ontvangen. Alleen voor films die beide apparaten al via dezelfde aanbieder hebben. Als jij of een ander gekoppeld apparaat een gezamenlijke activiteit start, zoals samen swipen, wisselen de apparaten ook jullie keuzes daarin rechtstreeks en versleuteld uit. Nooit wachtwoorden, stream-URL\u2019s, profielen of kijkgeschiedenis." else "Allow this app to share movie recognition, descriptions and artwork with your paired devices and to receive it. Only for movies both devices already have from the same provider. When you or another paired device starts something together, such as swiping, the devices also exchange your choices in it directly and encrypted. Never passwords, stream URLs, profiles or watch history.")
                        Text(caller.packageName)
                        SelectionContainer { Text(caller.fingerprint.chunked(8).joinToString(" ")) }
                        var confirm by remember { mutableStateOf(short) }
                        if (!short) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Checkbox(checked = confirm, onCheckedChange = { confirm = it }); Text(if (nl) "Dit is mijn StreamCore-app en ik sta dit toe." else "This is my StreamCore app and I allow this.") }
                        Button(enabled = confirm, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), onClick = {
                            setResult(if (grant.grant(caller)) Activity.RESULT_OK else Activity.RESULT_CANCELED)
                            finish()
                        }) { Text(if (nl) "Toestaan en terug" else "Allow and return") }
                        TextButton(onClick = { setResult(Activity.RESULT_CANCELED); finish() }) { Text(if (nl) "Annuleren" else "Cancel") }
                    }
                }
            }
        }
    }
}
