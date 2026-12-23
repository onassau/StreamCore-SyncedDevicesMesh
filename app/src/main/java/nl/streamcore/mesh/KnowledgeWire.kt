package nl.streamcore.mesh

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream

/** Versioned, bounded binary pack. Signatures protect individual facts, not confidentiality. */
object KnowledgeWire {
    const val MAX_RECORDS = 128
    const val MAX_RECORD_BYTES = 2048
    const val MAX_PACK_BYTES = 270_000

    fun encodeRecord(observation: SignedObservation): ByteArray = ByteArrayOutputStream().let { bytes ->
        val a = observation.claim
        val k = a.fact.lookup
        DataOutputStream(bytes).use { out ->
            out.writeUTF("SC-MESH-OBS-1")
            out.writeUTF(a.household); out.writeUTF(a.signer)
            out.writeUTF(k.namespace); out.writeUTF(k.type.name); out.writeUTF(k.title)
            out.writeInt(k.year); out.writeUTF(k.locale); out.writeUTF(a.fact.externalId)
            out.writeUTF(a.provenance.name); out.writeLong(a.observedAt); out.writeLong(a.expiresAt)
            out.writeBoolean(a.retracted)
            val proof = observation.signature()
            require(proof.size in 8..80)
            out.writeInt(proof.size); out.write(proof)
        }
        bytes.toByteArray().also { require(it.size <= MAX_RECORD_BYTES) }
    }

    fun decodeRecord(bytes: ByteArray): SignedObservation {
        require(bytes.size in 1..MAX_RECORD_BYTES)
        return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readUTF() == "SC-MESH-OBS-1")
            val household = input.readUTF()
            val signer = input.readUTF()
            val lookup = LookupKey(input.readUTF(), MediaType.valueOf(input.readUTF()), input.readUTF(),
                input.readInt(), input.readUTF())
            val fact = MetadataFact(lookup, input.readUTF())
            val claim = Attestation(household, signer, fact, Provenance.valueOf(input.readUTF()),
                input.readLong(), input.readLong(), input.readBoolean())
            val size = input.readInt()
            require(size in 8..80 && size == input.available())
            SignedObservation(claim, ByteArray(size).also { input.readFully(it) })
        }
    }

    fun pack(records: List<SignedObservation>): ByteArray = ByteArrayOutputStream().let { bytes ->
        require(records.size <= MAX_RECORDS)
        DataOutputStream(bytes).use { out ->
            out.writeUTF("SC-MESH-PACK-1")
            out.writeInt(records.size)
            records.forEach { record ->
                val data = encodeRecord(record)
                out.writeInt(data.size); out.write(data)
            }
        }
        bytes.toByteArray().also { require(it.size <= MAX_PACK_BYTES) }
    }

    fun unpack(bytes: ByteArray): List<SignedObservation> {
        require(bytes.size in 1..MAX_PACK_BYTES)
        return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readUTF() == "SC-MESH-PACK-1")
            val count = input.readInt()
            require(count in 0..MAX_RECORDS)
            List(count) {
                val size = input.readInt()
                require(size in 1..MAX_RECORD_BYTES && size <= input.available())
                decodeRecord(ByteArray(size).also { input.readFully(it) })
            }.also { require(input.available() == 0) }
        }
    }

    fun readBounded(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            require(read > 0 && out.size() + read <= MAX_PACK_BYTES)
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
