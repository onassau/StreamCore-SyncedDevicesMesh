package nl.streamcore.mesh

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import java.util.Locale
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec

class MeshSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MeshActivity>()
    @Test fun foundationAndPlatformCrypto() {
        val nl = Locale.getDefault().language == "nl"
        compose.onNodeWithText(if (nl) "Samen sneller verrijken" else "Enrich faster together").assertExists()
        // Version and build stand at the top of every page, the way StreamCore shows them.
        val own = compose.activity.packageManager.getPackageInfo(compose.activity.packageName, 0)
        compose.onNodeWithTag("app-version").assertIsDisplayed().assertTextContains("${own.versionName} · build ${own.longVersionCode}", substring = true)
        repeat(5) { compose.onNodeWithTag("onboarding-next").performClick() }
        compose.onNodeWithText(if (nl) "Overzicht" else "Overview").assertExists()
        compose.onNodeWithText(if (nl) "Geen apparaten gekoppeld" else "No devices paired").assertExists()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText(if (nl) "Overzicht" else "Overview").assertExists()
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
