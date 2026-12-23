package nl.streamcore.mesh

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec

class MeshSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MeshActivity>()
    @Test fun foundationAndPlatformCrypto() {
        compose.onNodeWithText("No devices paired").assertExists()
        val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val house = "a".repeat(64)
        val index = ObservationIndex(house)
        val signer = index.trust(key.public)
        val lookup = LookupKey("catalog", MediaType.MOVIE, "Example Film", 2025, "en")
        val claim = Attestation(house, signer, MetadataFact(lookup, "17"), Provenance.LOCAL_ANALYSIS, 1, 100)
        assertTrue(index.ingest(ObservationCrypto.sign(claim, key.private), 1))
        assertEquals("17", index.candidate(lookup, 1, false)?.externalId)
    }
}
