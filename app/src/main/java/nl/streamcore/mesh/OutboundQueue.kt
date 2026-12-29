package nl.streamcore.mesh

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

internal data class OutboundRow(val ref: String, val peer: String, val state: SyncState, val attempts: Int,
    val nextAt: Long, val updatedAt: Long, val priority: Int = 0) {
    /** Somebody waits for this one now: look for the device often, for a short time only. */
    fun pressing(now: Long) = priority > 0 && attempts < OutboundQueue.MAX_BACKOFF_STEP && now - updatedAt < OutboundQueue.PRESSING
}

/** Durable delivery intent only: an opaque Core reference, a paired device and a state. No title,
 * provider, scope token or identity is stored; Core resolves the reference again on every attempt. */
internal class OutboundQueue(context: Context, name: String? = "mesh_outbound_v1") :
    SQLiteOpenHelper(context.applicationContext, name, null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE outbound(ref TEXT NOT NULL, peer TEXT NOT NULL, state TEXT NOT NULL,
            attempts INTEGER NOT NULL, next_at INTEGER NOT NULL, updated_at INTEGER NOT NULL,
            priority INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(ref, peer))""")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        // What was waiting before the update goes on waiting.
        if (old == 1) db.execSQL("ALTER TABLE outbound ADD COLUMN priority INTEGER NOT NULL DEFAULT 0") else error("Unsupported outbound schema")
    }

    @Synchronized fun plan(ref: String, peers: List<String>, now: Long, priority: Int = 0) {
        require(MeshIpcContract.canonicalUuid(ref) && peers.size <= 64 && priority in 0..MeshIpcContract.MAX_PRIORITY)
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("outbound", "updated_at<?", arrayOf((now - RETAIN).toString()))
            for (peer in peers) put(db, ref, peer, SyncState.PLANNED, 0, 0, now, priority)
            db.execSQL("DELETE FROM outbound WHERE ref IN (SELECT ref FROM outbound GROUP BY ref ORDER BY MAX(priority) DESC, MAX(updated_at) DESC LIMIT -1 OFFSET $MAX_REFS)")
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    private fun put(db: SQLiteDatabase, ref: String, peer: String, state: SyncState, attempts: Int, nextAt: Long, now: Long, priority: Int) {
        db.insertWithOnConflict("outbound", null, ContentValues().apply {
            put("ref", ref); put("peer", peer); put("state", state.name); put("attempts", attempts)
            put("next_at", nextAt); put("updated_at", now); put("priority", priority)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    private fun query(where: String, args: Array<String>, limit: String? = null): List<OutboundRow> =
        readableDatabase.query("outbound", arrayOf("ref", "peer", "state", "attempts", "next_at", "updated_at", "priority"),
            where, args, null, null, "priority DESC,updated_at,ref", limit).use { c ->
            buildList { while (c.moveToNext()) add(OutboundRow(c.getString(0), c.getString(1), SyncState.valueOf(c.getString(2)), c.getInt(3), c.getLong(4), c.getLong(5), c.getInt(6))) }
        }
    private val open = SyncState.entries.filter { it.open }.joinToString(",") { "'${it.name}'" }
    @Synchronized fun rows(ref: String) = query("ref=?", arrayOf(ref))
    /** The most urgent first, then the oldest. */
    @Synchronized fun due(peer: String, now: Long, limit: Int = BundleSyncProtocol.MAX_BUNDLES) = query("peer=? AND state IN ($open) AND next_at<=?", arrayOf(peer, now.toString()), limit.toString())
    @Synchronized fun pending() = query("state IN ($open)", emptyArray())
    /** Only rows that were superseded by nothing newer change; a repeated user action wins. */
    @Synchronized fun state(ref: String, peer: String, state: SyncState, now: Long): Boolean {
        val old = query("ref=? AND peer=?", arrayOf(ref, peer)).singleOrNull() ?: return false
        // Asked again while the earlier version was on its way: its result says nothing about the new one.
        if (old.state == SyncState.PLANNED && state !in setOf(SyncState.ACTIVE, SyncState.WAITING, SyncState.FAILED)) return false
        val failed = state == SyncState.WAITING && old.state in setOf(SyncState.ACTIVE, SyncState.SENT)
        val attempts = if (failed) (old.attempts + 1).coerceAtMost(MAX_BACKOFF_STEP) else old.attempts
        put(writableDatabase, ref, peer, state, attempts, if (failed) now + backoff(old.attempts, old.priority) else old.nextAt, now, old.priority)
        return old.state != state
    }
    /** A stopped process cannot have confirmed anything: resume, do not assume success. */
    @Synchronized fun recover(peer: String? = null, now: Long): Int = query("state IN ('ACTIVE','SENT')", emptyArray())
        .filter { peer == null || it.peer == peer }.onEach { put(writableDatabase, it.ref, it.peer, SyncState.WAITING, it.attempts, now, now, it.priority) }.size
    @Synchronized fun discard(peer: String): Int = writableDatabase.delete("outbound", "peer=?", arrayOf(peer))
    companion object {
        const val MAX_REFS = 256
        private const val RETAIN = 30L * 24 * 60 * 60 * 1000
        const val MAX_BACKOFF_STEP = 8
        const val PRESSING = 2 * 60_000L
        fun backoff(attempt: Int, priority: Int = 0) = if (priority > 0 && attempt < MAX_BACKOFF_STEP) 15_000L else (15_000L shl attempt.coerceIn(0, MAX_BACKOFF_STEP)).coerceAtMost(120_000L)
    }
}
