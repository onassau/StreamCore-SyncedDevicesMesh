package nl.streamcore.mesh

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class TapPairingTest {
    private fun keys() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val now = 1_000_000L
    private fun invitation() = PairingCodec.create(PairingCodec.newHousehold(), keys(), now, keys().public)

    @Test fun oneTouchGivesBothDevicesTheOtherInvitation() {
        val reader = invitation(); val card = invitation(); var got: String? = null; var frames = 0
        val answer = TapCard({ card }) { PairingCodec.decode(it, now); got = it; true }
        assertEquals(card, TapProtocol.read(reader) { frames++; assertTrue(it.size <= 261); answer.process(it).also { r -> assertTrue(r.size <= 258) } })
        assertEquals(reader, got); assertTrue(frames < 20)
        // Touching again is harmless and needs no reset by the user.
        assertEquals(card, TapProtocol.read(reader, answer::process))
    }
    @Test fun readerTrustsNobodyWhenTheOtherSideRefusesOrIsLost() {
        val card = invitation()
        assertTrue(runCatching { TapProtocol.read(invitation(), TapCard({ card }) { false }::process) }.exceptionOrNull() is IOException)
        assertTrue(runCatching { TapProtocol.read(invitation(), TapCard({ card }) { error("expired") }::process) }.isFailure)
        for (lost in 1..6) {
            val answer = TapCard({ card }) { true }; var n = 0
            assertTrue(runCatching { TapProtocol.read(invitation()) { if (++n == lost) throw IOException("lost") else answer.process(it) } }.isFailure)
        }
    }
    @Test fun cardIsStrictAboutOrderSizeAndUnknownCommands() {
        var accepted = 0; val card = TapCard({ invitation() }) { accepted++; true }
        fun refused(apdu: ByteArray) = assertFalse(card.process(apdu).let { it.copyOfRange(it.size - 2, it.size).contentEquals(TapProtocol.OK) })
        refused(TapProtocol.command(TapProtocol.READ, 0)); refused(TapProtocol.command(TapProtocol.COMMIT, 0)); refused(ByteArray(0)); refused(ByteArray(3))
        card.process(TapProtocol.select())
        refused(TapProtocol.command(TapProtocol.COMMIT, 0)); card.process(TapProtocol.select())
        refused(TapProtocol.command(TapProtocol.WRITE, 5, ByteArray(10))); refused(TapProtocol.command(0x77, 0)); refused(TapProtocol.command(TapProtocol.READ, 5000))
        for (at in 0 until 1000 step 200) card.process(TapProtocol.command(TapProtocol.WRITE, at, ByteArray(200)))
        refused(TapProtocol.command(TapProtocol.WRITE, 1000, ByteArray(200))); assertEquals(0, accepted)
        card.process(TapProtocol.select()); card.process(TapProtocol.command(TapProtocol.WRITE, 0, ByteArray(20)))
        refused(TapProtocol.command(TapProtocol.COMMIT, 19)); assertEquals(0, accepted)
    }

    private fun link(secretA: ByteArray, secretB: ByteArray, shownToScanner: String, shown: String, own: String): Pair<Boolean, String?> {
        val toShow = PipedInputStream(4096); val toScan = PipedInputStream(4096); val a = PipedOutputStream(toShow); val b = PipedOutputStream(toScan)
        var got: String? = null; val pool = Executors.newSingleThreadExecutor()
        val other = pool.submit { runCatching { PairingLinkProtocol.show(toShow, b, secretA, shown) { got = it } }; b.close() }
        val ok = runCatching { PairingLinkProtocol.scan(toScan, a, secretB, own, shownToScanner) }.isSuccess
        other.get(10, TimeUnit.SECONDS); pool.shutdownNow(); return ok to got
    }
    @Test fun oneScanPairsBothAndNeedsTheSecretFromTheScreen() {
        val secret = PairingLinkProtocol.secret(); val shown = invitation(); val own = invitation()
        assertEquals(true to own, link(secret, secret, shown, shown, own))
        assertEquals(false to null, link(secret, PairingLinkProtocol.secret(), shown, shown, own))
        assertEquals(false to null, link(secret, secret, invitation(), shown, own))
    }
    @Test fun codeWithAddressRoundTripsThroughTheScreen() {
        val offer = PairingOffer(invitation(), PairingLinkProtocol.secret(), "192.168.10.42", 40123)
        val matrix = PairingQr.encode(offer, now)
        val frame = ByteArray(matrix.width * matrix.height) { i -> if (matrix[i % matrix.width, i / matrix.width]) 0.toByte() else 255.toByte() }
        val read = PairingQr.scanOffer(frame, matrix.width, matrix.height, now)!!
        assertEquals(offer.invitation, read.invitation); assertArrayEquals(offer.secret, read.secret); assertEquals("192.168.10.42" to 40123, read.host to read.port)
        val text = PairingLink.text(offer)
        for (bad in listOf(text.replace("192.168.10.42", "8.8.8.8"), text.replace(":40123", ":0"), text.replace("~", ""), text + "~x"))
            assertTrue(runCatching { PairingLink.parse(bad, now) }.isFailure)
        assertTrue(runCatching { PairingLink.parse(text, now + 600_000) }.isFailure)
        assertFalse(offer.toString().contains("192"))
    }
}

class LanReachabilityTest {
    @Test fun anIpv6FirstAnswerStillGivesTheUsableAddress() {
        val name = DiscoveryPolicy.newName(); val local = LanAddresses.parse("192.168.1.5")!!
        val six = InetAddress.getByName("fe80::1"); val four = LanAddresses.parse("192.168.1.9")!!
        val allowed: (InetAddress) -> Boolean = { LanAddresses.sameSubnet(local, 24, it) }
        assertEquals(DiscoveryHint(name, "192.168.1.9", 47811), DiscoveryPolicy.firstHint(name, DiscoveryPolicy.TYPE, listOf(six, four), 47811, allowed))
        assertNull(DiscoveryPolicy.firstHint(name, DiscoveryPolicy.TYPE, listOf(six), 47811, allowed))
    }
    @Test fun beaconIsAnonymousStrictAndStaysInTheSubnet() {
        val sender = ByteArray(8) { it.toByte() }; val bytes = LanBeacon.encode(true, sender, 47811)
        val m = LanBeacon.decode(bytes)!!; assertTrue(m.question); assertEquals(47811, m.port); assertArrayEquals(sender, m.sender)
        for (bad in listOf(ByteArray(0), bytes + 0, bytes.copyOf(bytes.size - 1), bytes.copyOf().also { it[0] = 0 }, bytes.copyOf().also { it[5] = 9 })) assertNull(LanBeacon.decode(bad))
        assertEquals("192.168.1.255", LanAddresses.broadcast(LanAddresses.parse("192.168.1.5")!!, 24).hostAddress)
        assertEquals("10.1.7.255", LanAddresses.broadcast(LanAddresses.parse("10.1.4.9")!!, 22).hostAddress)
    }
}
