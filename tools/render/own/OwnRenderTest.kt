package nl.streamcore.mesh

import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import androidx.activity.ComponentActivity
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec

/** The real screens with throwaway keys and two invented devices. Nothing is sent and no key of a device is used. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rGB-w411dp-h891dp-night-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OwnRenderTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val out = File(System.getProperty("render.out")!!).also { it.mkdirs() }
    private fun keys() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private fun shot(name: String) {
        ui.waitForIdle(); val v = ui.activity.window.decorView; val image = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(image))
        File(out, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun screens() {
        for (feature in listOf(PackageManager.FEATURE_NFC, PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)) shadowOf(ui.activity.packageManager).setSystemFeature(feature, true)
        shadowOf(NfcAdapter.getDefaultAdapter(ui.activity)).setEnabled(true)
        val host = Robolectric.buildActivity(MeshActivity::class.java).get()
        val now = System.currentTimeMillis()
        val own = DeviceMembership(host, keys(), "own", keys())
        for (name in listOf("Tablet Kelly", "Phone Sam")) {
            val peer = own.acceptInPerson(DeviceMembership(host, keys(), name, keys()).invitation(now), now)
            own.rename(peer, name)
        }
        // What onCreate does with the real keys, so that the page knows about touch pairing.
        MeshActivity::class.java.getDeclaredField("tap").apply { isAccessible = true }.set(host, TapController(host, own) {})
        val prefs = host.getSharedPreferences("mesh_experience_v1", 0)
        val shown = mutableStateOf(0)
        ui.setContent { key(shown.value) { MeshExperience(host, own, false) { true } } }
        for ((step, name) in listOf(0 to "own-welcome", 1 to "own-pairing", 2 to "own-sharing", 5 to "own-dashboard")) {
            prefs.edit().putInt("step", step).commit(); ui.runOnUiThread { shown.value = step + 10 }; shot(name)
        }
    }
}
