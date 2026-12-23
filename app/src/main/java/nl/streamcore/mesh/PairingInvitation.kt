package nl.streamcore.mesh

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyFactory
import java.security.KeyPair
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

private const val INVITE_TTL = 10 * 60 * 1000L
private const val INVITE_CLOCK_SKEW = 60 * 1000L
private val hexId = Regex("[0-9a-f]{64}")

/** Public, short-lived, self-signed pairing invitation. Not a bearer credential. */
class PairingInvitation internal constructor(val household: String, val publicKey: PublicKey, val issuedAt: Long, val transportKey: PublicKey? = null) {
    val fingerprint: String get() = ObservationCrypto.peerId(publicKey)
}
object PairingCodec {
    fun newHousehold(): String = ByteArray(32).also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    fun create(household: String, keys: KeyPair, now: Long, transportKey: PublicKey? = null): String {
        require(hexId.matches(household) && now >= 0)
        ObservationCrypto.peerId(keys.public)
        if (transportKey != null) require(ObservationCrypto.peerId(transportKey) != ObservationCrypto.peerId(keys.public))
        val payload = ByteArrayOutputStream().let { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeUTF(if (transportKey == null) "SC-MESH-PAIR-1" else "SC-MESH-PAIR-2")
                out.writeUTF(household)
                out.writeLong(now)
                out.writeInt(keys.public.encoded.size)
                out.write(keys.public.encoded)
                if (transportKey != null) {
                    out.writeInt(transportKey.encoded.size); out.write(transportKey.encoded)
                }
            }
            bytes.toByteArray()
        }
        val proof = Signature.getInstance("SHA256withECDSA").run {
            initSign(keys.private); update(payload); sign()
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArrayOutputStream().let { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(payload.size); out.write(payload)
                out.writeInt(proof.size); out.write(proof)
            }
            bytes.toByteArray()
        })
    }

    /** Reject malformed, oversized, expired or changed inputs before user review. */
    fun decode(value: String, now: Long): PairingInvitation {
        require(value.length in 1..1024 && value.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' })
        require(now >= 0 && now <= Long.MAX_VALUE - INVITE_CLOCK_SKEW)
        val bytes = DataInputStream(ByteArrayInputStream(Base64.getUrlDecoder().decode(value)))
        val length = bytes.readInt()
        require(length in 1..512 && length <= bytes.available())
        val payload = ByteArray(length).also { bytes.readFully(it) }
        val size = bytes.readInt()
        require(size in 8..80 && size == bytes.available())
        val proof = ByteArray(size).also { bytes.readFully(it) }
        val source = DataInputStream(ByteArrayInputStream(payload))
        val version = source.readUTF()
        require(version == "SC-MESH-PAIR-1" || version == "SC-MESH-PAIR-2")
        val household = source.readUTF()
        require(hexId.matches(household))
        val time = source.readLong()
        require(time >= 0 && time <= now + INVITE_CLOCK_SKEW && time > now - INVITE_TTL)
        val keyLength = source.readInt()
        require(keyLength in 1..256 && keyLength <= source.available())
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(ByteArray(keyLength).also { source.readFully(it) }))
        ObservationCrypto.peerId(key)
        val transport = if (version == "SC-MESH-PAIR-2") {
            val size = source.readInt()
            require(size in 1..256 && size == source.available())
            KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(ByteArray(size).also { source.readFully(it) })).also {
                require(ObservationCrypto.peerId(it) != ObservationCrypto.peerId(key))
            }
        } else null
        require(source.available() == 0)
        require(Signature.getInstance("SHA256withECDSA").run {
            initVerify(key); update(payload); verify(proof)
        })
        return PairingInvitation(household, key, time, transport)
    }
}
