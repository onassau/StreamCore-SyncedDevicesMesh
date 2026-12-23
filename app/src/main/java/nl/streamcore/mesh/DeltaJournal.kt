package nl.streamcore.mesh

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only encrypted, pending deltas and bounded replay receipts; no catalog or metadata cache. */
internal class DeltaPayloadCipher(private val key: SecretKey) {
    fun seal(eventId: String, data: ByteArray): ByteArray {
        require(data.size in 1..ScopedDeltaWire.MAX_RECORD_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(eventId.toByteArray(Charsets.UTF_8))
        check(cipher.iv.size == 12)
        return cipher.iv + cipher.doFinal(data)
    }

    fun open(eventId: String, encrypted: ByteArray): ByteArray {
        require(encrypted.size in 29..(ScopedDeltaWire.MAX_RECORD_BYTES + 28))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, encrypted.copyOfRange(0, 12)))
        cipher.updateAAD(eventId.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(encrypted, 12, encrypted.size - 12)
    }

    companion object {
        @Synchronized fun device(alias: String = "streamcore.mesh.delta.v1"): DeltaPayloadCipher {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val key = if (store.containsAlias(alias)) store.getKey(alias, null) as SecretKey
            else KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
                generateKey()
            }
            return DeltaPayloadCipher(key)
        }
    }
}

internal data class PendingDelta(val eventId: String, val observation: SignedScopedObservation)

/** Inbound delta queue only. Caller must supply the independently resolved current Core
 * eligibility at every entry point. No exported service, real Core adapter or network yet.
 * Scope tokens belong to a negotiated epoch; rotate them when revoking/regranting scope. */
internal class DeltaJournal(context: Context, private val membership: DeviceMembership,
    private val cipher: DeltaPayloadCipher = DeltaPayloadCipher.device(),
    databaseName: String = "mesh_deltas_v1", private val capacity: Int = 4096,
    private val retainMillis: Long = 7L * 24 * 60 * 60 * 1000) :
    SQLiteOpenHelper(context.applicationContext, databaseName, null, 1) {

    init { require(capacity in 1..20_000 && retainMillis in 1..7L * 24 * 60 * 60 * 1000) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE deltas (
            household TEXT NOT NULL, provider TEXT NOT NULL, item TEXT NOT NULL,
            signer TEXT NOT NULL, fact TEXT NOT NULL, task TEXT NOT NULL,
            event TEXT NOT NULL, observed INTEGER NOT NULL, expires INTEGER NOT NULL,
            retracted INTEGER NOT NULL, pending_until INTEGER NOT NULL, acked INTEGER NOT NULL, payload BLOB,
            PRIMARY KEY(household, provider, item, signer, fact))""")
        db.execSQL("CREATE INDEX delta_task ON deltas(household, provider, item, task, event)")
        db.execSQL("CREATE INDEX delta_expiry ON deltas(expires)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        error("Unsupported delta journal schema")

    private fun verified(observation: SignedScopedObservation, expected: ScopedLookup, now: Long): Boolean {
        val signer = observation.attestation.claim.signer
        val publicKey = membership.trustedKey(signer) ?: return false
        return ScopedObservationCrypto.verify(observation, publicKey, expected, membership.household, now)
    }

    /** Retain only replay watermark until the original signed expiry after dropping payload.
     * Returns number of discarded payloads; expired receipts are removed as well. */
    private fun prune(db: SQLiteDatabase, now: Long): Int {
        val empty = ContentValues().apply { putNull("payload") }
        val cleared = db.update("deltas", empty, "payload IS NOT NULL AND pending_until<=?", arrayOf(now.toString()))
        db.delete("deltas", "expires<=?", arrayOf(now.toString()))
        return cleared
    }

    @Synchronized fun cleanup(now: Long): Int {
        require(now >= 0)
        return prune(writableDatabase, now)
    }

    @Synchronized fun enqueue(observation: SignedScopedObservation, expected: ScopedLookup, now: Long,
        locallyEligible: () -> Boolean): IngestResult {
        if (now < 0 || now > Long.MAX_VALUE - retainMillis ||
            !locallyEligible() || !verified(observation, expected, now)) return IngestResult.REJECTED
        val a = observation.attestation
        val c = a.claim
        val event = ScopedDeltaWire.eventId(observation)
        val slot = arrayOf(c.household, a.scope.providerToken, a.scope.itemToken, c.signer, a.contentId)
        val db = writableDatabase
        db.beginTransaction()
        try {
            prune(db, now)
            val prior = db.query("deltas", arrayOf("event", "observed", "expires", "retracted"),
                "household=? AND provider=? AND item=? AND signer=? AND fact=?", slot, null, null, null).use {
                if (!it.moveToFirst()) null else Prior(it.getString(0), it.getLong(1), it.getLong(2), it.getInt(3) != 0)
            }
            if (prior != null) {
                if (prior.event == event) {
                    db.setTransactionSuccessful()
                    return IngestResult.DUPLICATE
                }
                if (c.observedAt < prior.observed || (c.observedAt == prior.observed &&
                    (!c.retracted || prior.retracted)) || c.expiresAt < prior.expires) return IngestResult.REJECTED
            } else {
                val count = db.rawQuery("SELECT COUNT(*) FROM deltas", null).use { it.moveToFirst(); it.getInt(0) }
                if (count >= capacity) return IngestResult.FULL
            }
            if (!locallyEligible() || !verified(observation, expected, now)) return IngestResult.REJECTED
            val blob = cipher.seal(event, ScopedDeltaWire.encode(observation))
            val values = ContentValues().apply {
                put("household", c.household); put("provider", a.scope.providerToken); put("item", a.scope.itemToken)
                put("signer", c.signer); put("fact", a.contentId); put("task", expected.taskId); put("event", event)
                put("observed", c.observedAt); put("expires", c.expiresAt); put("retracted", if (c.retracted) 1 else 0)
                put("pending_until", minOf(c.expiresAt, now + retainMillis)); put("acked", 0); put("payload", blob)
            }
            check(db.insertWithOnConflict("deltas", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
            db.setTransactionSuccessful()
            return IngestResult.ACCEPTED
        } finally { db.endTransaction() }
    }

    private data class Prior(val event: String, val observed: Long, val expires: Long, val retracted: Boolean)
    private fun taskScope(expected: ScopedLookup) = arrayOf(membership.household, expected.scope.providerToken,
        expected.scope.itemToken, expected.taskId)
    private val taskWhere = "household=? AND provider=? AND item=? AND task=?"

    /** Bounded delivery batch for one currently eligible item/task. Invalid or revoked
     * payloads are not returned; Core must independently verify before committing. */
    @Synchronized fun pending(expected: ScopedLookup, now: Long, locallyEligible: () -> Boolean): List<PendingDelta> {
        require(now >= 0)
        val db = writableDatabase
        prune(db, now)
        if (!locallyEligible()) return emptyList()
        return db.query("deltas", arrayOf("event", "payload"), taskWhere + " AND payload IS NOT NULL",
            taskScope(expected), null, null, "observed,event", "16").use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val event = cursor.getString(0)
                    val record = runCatching { ScopedDeltaWire.decode(cipher.open(event, cursor.getBlob(1))) }.getOrNull()
                    if (record != null && ScopedDeltaWire.eventId(record) == event &&
                        locallyEligible() && verified(record, expected, now)) add(PendingDelta(event, record))
                }
            }
        }
    }

    /** Isolated synthetic IPC diagnostic: expose only verified fixed fixture facts, never real
     * catalog, scope tokens, claimant identity or a journal ACK. IPC opens only the lab queue. */
    @Synchronized fun syntheticHostRecords(now: Long): List<String> {
        val db = writableDatabase
        prune(db, now)
        return db.query("deltas", arrayOf("event", "payload"),
            "household=? AND payload IS NOT NULL", arrayOf(membership.household), null, null,
            "observed,event", MeshHostWire.MAX_RECORDS.toString()).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val event = cursor.getString(0)
                    val observation = runCatching { ScopedDeltaWire.decode(cipher.open(event, cursor.getBlob(1))) }.getOrNull() ?: continue
                    val claim = observation.attestation.claim
                    val fact = claim.fact
                    val key = fact.lookup
                    if (key.namespace != "mesh-lab" || key != LookupKey("mesh-lab", MediaType.MOVIE,
                            "Synthetic fixture common", 2020, key.locale) || fact.externalId != "fixture-001" ||
                        claim.provenance != Provenance.LOCAL_ANALYSIS || claim.retracted ||
                        ScopedDeltaWire.eventId(observation) != event ||
                        membership.trustedTransportKey(claim.signer) == null || !verified(observation, ScopedLookup(observation.attestation.scope, key), now)) continue
                    runCatching { MeshHostWire.record(event, key.locale) }.getOrNull()?.let { add(it) }
                }
            }
        }
    }

    /** Exact, scoped replay receipt inventory. No titles or payloads and no cross-peer cursor.
     * More than one bounded page disables root equality; exact individual queries still work. */
    @Synchronized fun receiptPage(scope: ProviderItemScope, signer: String, now: Long,
        locallyEligible: () -> Boolean): Set<String>? {
        require(DeltaMerkle.validId(signer) && now >= 0)
        if (!locallyEligible() || membership.trustedKey(signer) == null) return null
        val db = writableDatabase
        prune(db, now)
        val ids = db.query("deltas", arrayOf("event"),
            "household=? AND provider=? AND item=? AND signer=? AND expires>?",
            arrayOf(membership.household, scope.providerToken, scope.itemToken, signer, now.toString()),
            null, null, "event", (DeltaMerkle.MAX_EVENTS + 1).toString()).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        return if (ids.size <= DeltaMerkle.MAX_EVENTS && locallyEligible() &&
            membership.trustedKey(signer) != null) ids else null
    }

    @Synchronized fun hasReceipt(scope: ProviderItemScope, signer: String, event: String, now: Long,
        locallyEligible: () -> Boolean): Boolean {
        require(DeltaMerkle.validId(signer) && DeltaMerkle.validId(event) && now >= 0)
        if (!locallyEligible() || membership.trustedKey(signer) == null) return false
        val found = readableDatabase.query("deltas", arrayOf("event"),
            "household=? AND provider=? AND item=? AND signer=? AND event=? AND expires>?",
            arrayOf(membership.household, scope.providerToken, scope.itemToken, signer, event, now.toString()),
            null, null, null, "1").use { it.moveToFirst() }
        return found && locallyEligible() && membership.trustedKey(signer) != null
    }

    /** Only after Core confirms its own durable transaction. Never ACK merely on network receipt.
     * Exact event match prevents an old ACK from deleting a newer replacement. */
    @Synchronized fun acknowledge(expected: ScopedLookup, eventId: String, now: Long,
        locallyEligible: () -> Boolean): Boolean {
        require(now >= 0 && Regex("[0-9a-f]{64}").matches(eventId))
        val db = writableDatabase
        if (!locallyEligible()) return false
        db.beginTransaction()
        try {
            prune(db, now)
            val args = taskScope(expected) + eventId
            val where = taskWhere + " AND event=?"
            // An already-acknowledged event is idempotent; expiry/discard is not a successful ACK.
            val current = db.query("deltas", arrayOf("signer", "payload", "acked"), where, args, null, null, null).use {
                if (!it.moveToFirst()) null else Triple(it.getString(0), if (it.isNull(1)) null else it.getBlob(1), it.getInt(2) != 0)
            } ?: return false
            if (membership.trustedKey(current.first) == null || !locallyEligible()) return false
            val payload = current.second
            if (payload == null && !current.third) return false
            if (payload != null) {
                val record = runCatching { ScopedDeltaWire.decode(cipher.open(eventId, payload)) }.getOrNull() ?: return false
                if (ScopedDeltaWire.eventId(record) != eventId || !verified(record, expected, now)) return false
                check(db.update("deltas", ContentValues().apply { putNull("payload"); put("acked", 1) }, where, args) == 1)
            }
            db.setTransactionSuccessful()
            return true
        } finally { db.endTransaction() }
    }

    /** Local revocation hooks (adapter wiring is future): erase queued payload, retain replay
     * receipt until signed expiry. Regrant uses fresh scope tokens, never stale authorization. */
    @Synchronized fun discardScope(scope: ProviderItemScope): Int =
        writableDatabase.update("deltas", ContentValues().apply { putNull("payload") },
            "household=? AND provider=? AND item=? AND payload IS NOT NULL",
            arrayOf(membership.household, scope.providerToken, scope.itemToken))

    @Synchronized fun discardSigner(signer: String): Int {
        require(Regex("[0-9a-f]{64}").matches(signer))
        return writableDatabase.update("deltas", ContentValues().apply { putNull("payload") },
            "household=? AND signer=? AND payload IS NOT NULL", arrayOf(membership.household, signer))
    }

    @Synchronized fun pendingCount(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM deltas WHERE payload IS NOT NULL", null).use {
            it.moveToFirst(); it.getInt(0)
        }
}
