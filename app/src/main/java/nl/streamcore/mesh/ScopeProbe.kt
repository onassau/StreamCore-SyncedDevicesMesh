package nl.streamcore.mesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Synthetic-only session intersection. No persistent ProviderItemScope may be derived from this.
 * All application bytes must travel on the already authenticated TLS connection.
 * The paired peer knows the session key; this is not malicious-secure private set intersection. */
internal class ScopeLabOffer private constructor(val domain: String, val items: Set<String>) {
    companion object {
        fun fixture(listener: Boolean, differentProvider: Boolean = false, noOverlap: Boolean = false): ScopeLabOffer {
            val domain = if (differentProvider) "other.example.invalid" else "provider.example.invalid"
            val items = if (noOverlap) setOf(if (listener) "fixture-unrelated-listener" else "fixture-unrelated-client") else
                if (listener) setOf("fixture-common", "fixture-listener-only") else setOf("fixture-common", "fixture-client-only")
            return ScopeLabOffer(domain, items)
        }
    }
    override fun toString() = "ScopeLabOffer(redacted)"
}

internal data class ScopeProbeResult(val sameProvider: Boolean, val commonItems: Int)

internal object ScopeProbe {
    const val MAGIC = 0x53435331 // SCS1; independent of APK version
    const val DELTA_MAGIC = 0x53435333 // SCS3, explicitly selected delta lab
    const val TASK_MAGIC = 0x53435334 // SCS4, explicit task reservation lab
    const val MAX_ITEMS = 128
    private const val SIZE = 32
    private val random = SecureRandom()

    internal fun hmac(key: ByteArray, bytes: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(bytes)
        }

    // RFC 5869 HKDF-SHA256, 32-byte output (one expand block).
    internal fun hkdf(salt: ByteArray, ikm: ByteArray, info: ByteArray): ByteArray {
        val prk = hmac(salt, ikm)
        return try { hmac(prk, info + byteArrayOf(1)) } finally { prk.fill(0) }
    }
    private fun tag(key: ByteArray, label: String, value: String): ByteArray =
        hmac(key, (label + "\u0000" + value).toByteArray(Charsets.UTF_8))

    private fun DataInputStream.bytes(): ByteArray = ByteArray(SIZE).also { readFully(it) }
    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }

    internal fun readItems(input: DataInputStream): Set<String> {
        val count = input.readUnsignedShort()
        require(count in 0..MAX_ITEMS) { "Invalid scope item count" }
        val tags = mutableSetOf<String>()
        repeat(count) { require(tags.add(hex(input.bytes()))) { "Duplicate scope item" } }
        return tags
    }

    private fun writeItems(output: DataOutputStream, items: List<ByteArray>) {
        require(items.size <= MAX_ITEMS)
        output.writeShort(items.size)
        items.forEach { output.write(it) }
        output.flush()
    }

    /** Caller enforces the socket deadline and current pin before each phase.
     * Client sends first, listener receives first; no negotiation fallback. */
    fun exchange(inputStream: InputStream, outputStream: OutputStream, listener: Boolean, offer: ScopeLabOffer,
        deltaMode: Boolean = false, taskMode: Boolean = false, requireAuthorized: () -> Unit): ScopeProbeResult {
        require(!taskMode || deltaMode)
        val magic = if (taskMode) TASK_MAGIC else if (deltaMode) DELTA_MAGIC else MAGIC
        requireAuthorized()
        val input = DataInputStream(inputStream)
        val output = DataOutputStream(outputStream)
        val local = ByteArray(SIZE).also(random::nextBytes)
        val remote = if (listener) {
            require(input.readInt() == magic)
            input.bytes().also { output.writeInt(magic); output.write(local); output.flush() }
        } else {
            output.writeInt(magic); output.write(local); output.flush()
            require(input.readInt() == magic)
            input.bytes()
        }
        val ikm = if (listener) remote + local else local + remote
        val key = hkdf(ByteArray(SIZE), ikm, "SC-MESH-SCOPE-LAB-1".toByteArray(Charsets.US_ASCII))
        ikm.fill(0); local.fill(0); remote.fill(0)
        try {
            requireAuthorized()
            val provider = tag(key, "SC-MESH-PROVIDER-1", offer.domain)
            val other = if (listener) {
                input.bytes().also { requireAuthorized(); output.write(provider); output.flush() }
            } else {
                output.write(provider); output.flush(); input.bytes()
            }
            requireAuthorized()
            if (!MessageDigest.isEqual(provider, other)) return ScopeProbeResult(false, 0)
            val itemKey = hmac(key, "SC-MESH-ITEM-KEY-1".toByteArray(Charsets.US_ASCII) + provider)
            try {
                val own = offer.items.map { tag(itemKey, "SC-MESH-ITEM-1", it) }.sortedBy(::hex)
                val theirs = if (listener) {
                    readItems(input).also { requireAuthorized(); writeItems(output, own) }
                } else {
                    writeItems(output, own); readItems(input)
                }
                requireAuthorized()
                return ScopeProbeResult(true, own.count { hex(it) in theirs })
            } finally { itemKey.fill(0) }
        } finally { key.fill(0) }
    }
}
