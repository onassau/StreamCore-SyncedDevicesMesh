package nl.streamcore.mesh

import java.util.UUID

/** Proposed generic host IPC v1. DTOs and validation only: no exported endpoint in v0.2.1. */
object MeshIpcContract {
    const val VERSION = 1
    const val DISCOVERY_ACTION = "nl.streamcore.action.MESH_SERVICE"
    const val SETUP_ACTION = "nl.streamcore.action.MESH_SETUP"
    const val RESPONSE = 100
    // Generic bundle knowledge v1. STATUS keeps its exact original response for older Core versions.
    const val CAPABILITIES = 110
    /** Optional field "priority": 0 for work in the background, up to [MAX_PRIORITY] for what somebody waits for. */
    const val SYNC = 111
    const val MAX_PRIORITY = 2
    const val SYNC_STATUS = 112
    const val DEVICES = 113
    const val PRESENCE = 114
    // Live rooms v1: opaque frames between StreamCore on two devices.
    const val LIVE_ATTACH = 115
    const val LIVE_OPEN = 116
    const val LIVE_SEND = 117
    const val LIVE_CLOSE = 118
    /** Sent to the messenger of LIVE_ATTACH, without a request. */
    const val LIVE_EVENT = 130
    val BUNDLE_OPERATIONS = CAPABILITIES..LIVE_CLOSE
    const val MAX_REPLY_RECORDS = 16
    const val MAX_RESPONSE_BYTES = 48 * 1024
    const val MAX_LEASE_MS = 60_000L

    enum class Operation(val what: Int) { STATUS(1), LOOKUP(2), RESERVE(3), COMPLETE(4), RELEASE(5), CANCEL(6) }
    enum class Status { OK, UNPAIRED, INCOMPATIBLE, INVALID, BUSY, MISS, CONFLICT, WAIT, EXPIRED, REJECTED, CANCELLED, FAILED }
    sealed interface Payload {
        data object Empty : Payload
        data class Lookup(val lookup: ScopedLookup) : Payload
        data class Reserve(val lookup: ScopedLookup, val leaseMillis: Long) : Payload
        data class Complete(val lookup: ScopedLookup, val leaseId: String, val externalId: String,
            val provenance: Provenance) : Payload
        data class Release(val scope: ProviderItemScope, val leaseId: String) : Payload
        data class Cancel(val scope: ProviderItemScope, val targetId: String) : Payload
    }
    data class Request(val version: Int, val id: String, val operation: Operation, val payload: Payload) {
        init {
            require(version == VERSION && canonicalUuid(id))
            require(when (operation) {
                Operation.STATUS -> payload == Payload.Empty
                Operation.LOOKUP -> payload is Payload.Lookup
                Operation.RESERVE -> payload is Payload.Reserve && payload.leaseMillis in 1..MAX_LEASE_MS
                Operation.COMPLETE -> payload is Payload.Complete && validComplete(payload)
                Operation.RELEASE -> payload is Payload.Release && canonicalUuid(payload.leaseId)
                Operation.CANCEL -> payload is Payload.Cancel && canonicalUuid(payload.targetId) && payload.targetId != id
            })
        }
    }
    private fun validComplete(body: Payload.Complete): Boolean = canonicalUuid(body.leaseId) &&
        runCatching { MetadataFact(body.lookup.key, body.externalId) }.isSuccess

    fun canonicalUuid(value: String): Boolean = value.length == 36 &&
        runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)
}
