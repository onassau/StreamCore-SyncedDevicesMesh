package nl.streamcore.mesh

import java.io.IOException

/** Exchange of both signed invitations in one touch. One device reads, the other answers as a card.
 * Only public invitations travel; each side checks signature and expiry before it trusts anything. */
internal object TapProtocol {
    val AID = byteArrayOf(0xF0.toByte(), 0x53, 0x43, 0x4D, 0x45, 0x53, 0x48, 0x31)
    const val CHUNK = 200
    const val MAX_INVITATION = 1024
    const val CLA = 0x80
    const val READ = 0x10
    const val WRITE = 0x20
    const val COMMIT = 0x30
    val OK = byteArrayOf(0x90.toByte(), 0x00)
    val REFUSED = byteArrayOf(0x69, 0x85.toByte())
    val NOT_ACTIVE = byteArrayOf(0x6A, 0x82.toByte())
    val WRONG = byteArrayOf(0x6A, 0x86.toByte())
    fun select() = byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, AID.size.toByte()) + AID + byteArrayOf(0)
    fun command(ins: Int, offset: Int, data: ByteArray = ByteArray(0)): ByteArray {
        val head = byteArrayOf(CLA.toByte(), ins.toByte(), (offset shr 8).toByte(), offset.toByte())
        return if (data.isEmpty()) head + byteArrayOf(0) else head + byteArrayOf(data.size.toByte()) + data
    }

    /** Reader side. Returns only after the other device has trusted this one. */
    fun read(own: String, transceive: (ByteArray) -> ByteArray): String {
        fun ask(command: ByteArray): ByteArray {
            val r = transceive(command)
            if (r.size < 2 || !r.copyOfRange(r.size - 2, r.size).contentEquals(OK)) throw IOException("Device refused")
            return r.copyOf(r.size - 2)
        }
        val head = ask(select())
        if (head.size != 3 || head[0].toInt() != 1) throw IOException("Unknown pairing version")
        val size = ((head[1].toInt() and 255) shl 8) or (head[2].toInt() and 255)
        if (size !in 1..MAX_INVITATION) throw IOException("Invalid size")
        val theirs = ArrayList<Byte>(size)
        while (theirs.size < size) {
            val part = ask(command(READ, theirs.size))
            if (part.isEmpty() || theirs.size + part.size > size) throw IOException("Invalid part")
            part.forEach(theirs::add)
        }
        val mine = own.toByteArray(Charsets.US_ASCII); require(mine.size in 1..MAX_INVITATION)
        for (at in mine.indices step CHUNK) ask(command(WRITE, at, mine.copyOfRange(at, minOf(at + CHUNK, mine.size))))
        ask(command(COMMIT, mine.size))
        return String(theirs.toByteArray(), Charsets.US_ASCII)
    }
}

/** Card side: strict order, bounded buffer, no state left after the touch. */
internal class TapCard(private val invitation: () -> String, private val accept: (String) -> Boolean) {
    private var own: ByteArray? = null
    private var received = ByteArray(0)
    fun reset() { own = null; received = ByteArray(0) }
    fun process(apdu: ByteArray): ByteArray {
        if (apdu.contentEquals(TapProtocol.select()) || apdu.contentEquals(TapProtocol.select().copyOf(5 + TapProtocol.AID.size))) {
            reset()
            val mine = runCatching { invitation().toByteArray(Charsets.US_ASCII) }.getOrNull()?.takeIf { it.size in 1..TapProtocol.MAX_INVITATION } ?: return TapProtocol.REFUSED
            own = mine
            return byteArrayOf(1, (mine.size shr 8).toByte(), mine.size.toByte()) + TapProtocol.OK
        }
        val mine = own ?: return TapProtocol.NOT_ACTIVE
        if (apdu.size < 5 || (apdu[0].toInt() and 255) != TapProtocol.CLA) return TapProtocol.WRONG
        val offset = ((apdu[2].toInt() and 255) shl 8) or (apdu[3].toInt() and 255)
        return when (apdu[1].toInt()) {
            TapProtocol.READ -> if (offset >= mine.size) TapProtocol.WRONG else mine.copyOfRange(offset, minOf(offset + TapProtocol.CHUNK, mine.size)) + TapProtocol.OK
            TapProtocol.WRITE -> {
                val size = apdu[4].toInt() and 255
                if (offset != received.size || size !in 1..TapProtocol.CHUNK || apdu.size !in 5 + size..6 + size || offset + size > TapProtocol.MAX_INVITATION) TapProtocol.WRONG
                else { received += apdu.copyOfRange(5, 5 + size); TapProtocol.OK }
            }
            TapProtocol.COMMIT -> {
                val value = String(received, Charsets.US_ASCII); val complete = offset == received.size && received.isNotEmpty()
                reset()
                if (complete && runCatching { accept(value) }.getOrDefault(false)) TapProtocol.OK else TapProtocol.REFUSED
            }
            else -> TapProtocol.WRONG
        }
    }
}
