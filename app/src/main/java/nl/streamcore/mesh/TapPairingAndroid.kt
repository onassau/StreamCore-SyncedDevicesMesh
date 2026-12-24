package nl.streamcore.mesh

import android.app.Activity
import android.content.ComponentName
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.cardemulation.CardEmulation
import android.nfc.cardemulation.HostApduService
import android.nfc.tech.IsoDep
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.random.Random

/** Answers only while the pairing app is open on screen; otherwise every request is refused. */
class MeshTapService : HostApduService() {
    override fun processCommandApdu(apdu: ByteArray, extras: Bundle?): ByteArray = TapController.answer(apdu)
    override fun onDeactivated(reason: Int) = TapController.released()
}

internal enum class TapSupport { READY, OFF, NONE }

/** Two phones that both only read, or both only answer, never meet. Each device therefore changes role
 * at random short intervals while this app is on screen; holding them together for a moment is enough. */
internal class TapController(private val activity: Activity, private val membership: DeviceMembership, private val paired: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter: NfcAdapter? = if (activity.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION))
        NfcAdapter.getDefaultAdapter(activity) else null
    private var active = false
    private var reading = false
    @Volatile private var lastExchange = 0L
    private fun invitation() = membership.invitation(System.currentTimeMillis())
    private fun trust(value: String) = membership.acceptInPerson(value, System.currentTimeMillis())
    private val card = TapCard(::invitation) { value -> val id = trust(value); main.post { paired(id) }; true }
    private val turn = object : Runnable {
        override fun run() {
            if (!active) return
            if (SystemClock.elapsedRealtime() - lastExchange > 1_500) role(!reading)
            main.postDelayed(this, Random.nextLong(500, 1_100))
        }
    }
    fun support() = when { adapter == null -> TapSupport.NONE; runCatching { adapter?.isEnabled == true }.getOrDefault(false) -> TapSupport.READY; else -> TapSupport.OFF }

    fun resume() {
        if (active || support() != TapSupport.READY) return
        active = true; current = this
        runCatching { CardEmulation.getInstance(adapter).setPreferredService(activity, ComponentName(activity, MeshTapService::class.java)) }
        reading = Random.nextBoolean()
        main.post(turn)
    }
    fun pause() {
        if (!active) return
        active = false; if (current === this) current = null
        main.removeCallbacks(turn); card.reset()
        runCatching { adapter?.disableReaderMode(activity) }
        runCatching { CardEmulation.getInstance(adapter).unsetPreferredService(activity) }
    }
    private fun role(read: Boolean) {
        reading = read
        runCatching {
            if (read) adapter?.enableReaderMode(activity, ::touched, NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS, null)
            else adapter?.disableReaderMode(activity)
        }
    }
    /** Called on an NFC thread. Any other card or phone fails at the first command and is ignored. */
    private fun touched(tag: Tag) {
        val link = IsoDep.get(tag) ?: return
        lastExchange = SystemClock.elapsedRealtime()
        runCatching {
            link.use {
                it.connect(); it.timeout = 3_000
                val theirs = TapProtocol.read(invitation()) { command -> lastExchange = SystemClock.elapsedRealtime(); it.transceive(command) }
                val id = trust(theirs)
                main.post { paired(id) }
            }
        }
    }
    companion object {
        @Volatile private var current: TapController? = null
        fun answer(apdu: ByteArray): ByteArray = current?.let { it.lastExchange = SystemClock.elapsedRealtime(); it.card.process(apdu) } ?: TapProtocol.NOT_ACTIVE
        fun released() { current?.card?.reset() }
    }
}
