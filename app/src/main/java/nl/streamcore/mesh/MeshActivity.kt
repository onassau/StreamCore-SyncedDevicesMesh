package nl.streamcore.mesh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MeshActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Synced Devices Mesh", style = MaterialTheme.typography.headlineMedium)
                        Text("v0.1.0-alpha • Protocol foundation")
                        Text("Shared knowledge and task coordination")
                        HorizontalDivider()
                        Text("No devices paired")
                        Text("Network discovery, secure device pairing and Core integration are not available in this foundation build.")
                        Text("No account required. No network permission.")
                    }
                }
            }
        }
    }
}
