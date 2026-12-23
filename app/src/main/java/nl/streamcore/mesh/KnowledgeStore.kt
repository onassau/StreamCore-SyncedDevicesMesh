package nl.streamcore.mesh

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

enum class IngestResult { ACCEPTED, DUPLICATE, REJECTED, FULL }
data class KnowledgePage(val records: List<SignedObservation>, val nextCursor: String?)
data class ImportSummary(val accepted: Int, val duplicates: Int, val rejected: Int)

/** Local durable latest signed observation per origin and content identity. No credentials. */
class KnowledgeStore(context: Context, private val membership: DeviceMembership,
    databaseName: String = "mesh_knowledge_v1", private val capacity: Int = 100_000) :
    SQLiteOpenHelper(context.applicationContext, databaseName, null, 1) {
    init { require(capacity in 1..100_000) }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE observations (
          household TEXT NOT NULL, signer TEXT NOT NULL, fact TEXT NOT NULL,
          lookup TEXT NOT NULL, expires INTEGER NOT NULL, slot TEXT NOT NULL,
          record BLOB NOT NULL, PRIMARY KEY(household, signer, fact))""")
        db.execSQL("CREATE INDEX match_lookup ON observations(household, lookup, expires)")
        db.execSQL("CREATE INDEX page_slot ON observations(household, slot)")
        db.execSQL("CREATE INDEX expiry ON observations(expires)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Unsupported knowledge schema migration")
    }

    private fun verified(observation: SignedObservation, now: Long): Boolean {
        val a = observation.claim
        val key = membership.trustedKey(a.signer) ?: return false
        return now >= 0 && now <= Long.MAX_VALUE - 300_000 && a.household == membership.household &&
            a.observedAt <= now + 300_000 && a.expiresAt > now && ObservationCrypto.verify(observation, key)
    }

    @Synchronized fun ingest(observation: SignedObservation, now: Long): IngestResult {
        if (!verified(observation, now)) return IngestResult.REJECTED
        val a = observation.claim
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("observations", "expires <= ?", arrayOf(now.toString()))
            val prior = db.query("observations", arrayOf("record"), "household=? AND signer=? AND fact=?",
                arrayOf(a.household, a.signer, a.fact.contentId), null, null, null).use {
                if (it.moveToFirst()) KnowledgeWire.decodeRecord(it.getBlob(0)).claim else null
            }
            if (prior != null) {
                if (prior == a) return IngestResult.DUPLICATE
                if (a.observedAt < prior.observedAt || (a.observedAt == prior.observedAt &&
                        (!a.retracted || prior.retracted)) || a.expiresAt < prior.expiresAt) return IngestResult.REJECTED
            } else {
                val count = db.rawQuery("SELECT COUNT(*) FROM observations", null).use { it.moveToFirst(); it.getInt(0) }
                if (count >= capacity) return IngestResult.FULL
            }
            val row = ContentValues().apply {
                put("household", a.household); put("signer", a.signer); put("fact", a.fact.contentId)
                put("lookup", a.fact.lookup.id); put("expires", a.expiresAt)
                put("slot", a.signer + a.fact.contentId); put("record", KnowledgeWire.encodeRecord(observation))
            }
            check(db.insertWithOnConflict("observations", null, row, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
            db.setTransactionSuccessful()
            return IngestResult.ACCEPTED
        } finally { db.endTransaction() }
    }

    fun importPack(bytes: ByteArray, now: Long): ImportSummary {
        // Decode the entire bounded pack before the first write. Each valid signed record is independent.
        val results = KnowledgeWire.unpack(bytes).map { ingest(it, now) }
        return ImportSummary(results.count { it == IngestResult.ACCEPTED }, results.count { it == IngestResult.DUPLICATE },
            results.count { it == IngestResult.REJECTED || it == IngestResult.FULL })
    }

    fun candidates(lookup: LookupKey, now: Long, localRejected: Boolean = false): List<MetadataFact> {
        if (localRejected) return emptyList()
        return readableDatabase.query("observations", arrayOf("record"), "household=? AND lookup=? AND expires>?",
            arrayOf(membership.household, lookup.id, now.toString()), null, null, "slot").use { cursor ->
            val facts = linkedMapOf<String, MetadataFact>()
            while (cursor.moveToNext()) {
                val observation = KnowledgeWire.decodeRecord(cursor.getBlob(0))
                val a = observation.claim
                if (verified(observation, now) && a.observedAt <= now && !a.retracted && a.fact.lookup == lookup) {
                    facts[a.fact.contentId] = a.fact
                    // More than one distinct fact is a conflict; no automatic candidate.
                    if (facts.size > 1) break
                }
            }
            facts.values.toList()
        }
    }

    /** Stable keyset pagination. Revalidate current membership when reading; revocation never re-exports evidence. */
    fun page(after: String?, now: Long): KnowledgePage {
        require(after == null || Regex("[0-9a-f]{128}").matches(after))
        val result = mutableListOf<SignedObservation>()
        var last: String? = null
        var more = false
        readableDatabase.query("observations", arrayOf("slot", "record"), "household=? AND slot>? AND expires>?",
            arrayOf(membership.household, after.orEmpty(), now.toString()), null, null, "slot", "129").use { cursor ->
            var scanned = 0
            while (cursor.moveToNext()) {
                if (scanned == KnowledgeWire.MAX_RECORDS) { more = true; break }
                scanned++
                last = cursor.getString(0)
                val observation = KnowledgeWire.decodeRecord(cursor.getBlob(1))
                if (verified(observation, now)) result.add(observation)
            }
        }
        return KnowledgePage(result, if (more) last else null)
    }
}
