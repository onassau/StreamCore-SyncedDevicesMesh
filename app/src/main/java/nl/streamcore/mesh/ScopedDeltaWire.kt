package nl.streamcore.mesh

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest

/** Scoped record format, distinct from the synthetic unscoped pack. Not a network API. */
internal object ScopedDeltaWire {
    const val MAX_RECORD_BYTES = 2048

    fun eventId(observation: SignedScopedObservation): String =
        MessageDigest.getInstance("SHA-256").digest(observation.attestation.bytes())
            .joinToString("") { "%02x".format(it.toInt() and 255) }

    fun encode(observation: SignedScopedObservation): ByteArray = ByteArrayOutputStream().let { bytes ->
        val a = observation.attestation
        val c = a.claim
        val k = c.fact.lookup
        DataOutputStream(bytes).use { out ->
            out.writeUTF("SC-MESH-DELTA-1")
            out.writeUTF(a.scope.providerToken); out.writeUTF(a.scope.itemToken)
            out.writeUTF(c.household); out.writeUTF(c.signer)
            out.writeUTF(k.namespace); out.writeUTF(k.type.name); out.writeUTF(k.title)
            out.writeInt(k.year); out.writeUTF(k.locale); out.writeUTF(c.fact.externalId)
            out.writeUTF(c.provenance.name); out.writeLong(c.observedAt); out.writeLong(c.expiresAt)
            out.writeByte(if (c.retracted) 1 else 0)
            val proof = observation.signature()
            require(proof.size in 8..80)
            out.writeInt(proof.size); out.write(proof)
        }
        bytes.toByteArray().also { require(it.size in 1..MAX_RECORD_BYTES) }
    }

    fun decode(bytes: ByteArray): SignedScopedObservation {
        require(bytes.size in 1..MAX_RECORD_BYTES)
        return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readUTF() == "SC-MESH-DELTA-1")
            val scope = ProviderItemScope(input.readUTF(), input.readUTF())
            val household = input.readUTF()
            val signer = input.readUTF()
            val lookup = LookupKey(input.readUTF(), MediaType.valueOf(input.readUTF()), input.readUTF(),
                input.readInt(), input.readUTF())
            val fact = MetadataFact(lookup, input.readUTF())
            val provenance = Provenance.valueOf(input.readUTF())
            val observed = input.readLong()
            val expires = input.readLong()
            val flag = input.readUnsignedByte()
            require(flag in 0..1)
            val claim = Attestation(household, signer, fact, provenance, observed, expires, flag == 1)
            val size = input.readInt()
            require(size in 8..80 && size == input.available())
            SignedScopedObservation(ScopedAttestation(scope, claim), ByteArray(size).also { input.readFully(it) })
        }
    }
}
