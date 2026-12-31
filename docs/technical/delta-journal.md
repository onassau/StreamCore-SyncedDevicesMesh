# Persistent Delta Journal & Synchronization State

Development increment v0.2.2-alpha (build 5). Core is the only owner of the media library; Mesh must never maintain a duplicate IPTV catalog, metadata cache, posters, bundling state, credentials or profile history.

![Delta journal lifecycle](../diagrams/delta-journal.svg)

## Implemented primitives

- Separate scoped record codec, version SC-MESH-DELTA-1, 2 KiB maximum. Reject truncated, trailing, malformed and unscoped records. Stable event ID is SHA-256 of canonical signed attestation bytes (not nondeterministic ECDSA signature bytes).
- App-private inbound SQLite journal, distinct from the existing unscoped **synthetic lab** store. Pending payloads encrypted with AES-256-GCM using Android Keystore and event ID as associated data. Opaque routing tokens, expiry and replay watermark remain app-private, not encrypted. Android backup stays disabled. Key loss cannot silently recover ciphertext. No claim of forensic erasure or hardware-backed key on every device.
- Admission and delivery require currently trusted signer, correct household, signed provider/item scope, expected local lookup, freshness, and a caller-supplied local eligibility check. Caller must independently resolve local subscription visibility; syntax is not authorization. No network/host adapter exists yet.
- Keep at most one latest observation per scoped origin/content slot. Bounded maximum 4,096 slots by default (hard limit 20,000), distinct evidence remains separate, no arbitrary eviction of valid receipts. If full, return FULL; no silent success. Delivery is at most 16 pending records for a specific local lookup. There is no catalog scan or metadata query API.
- Exact event ACK clears encrypted payload only after the Core adapter has confirmed its committed transaction. An old ACK cannot clear a newer replacement. Replayed equal or older observations do not resurrect consumed data. Keep minimal replay receipt (opaque identifiers, timestamps, retraction and ACK flags) until signed expiry, up to 30 days. No metadata title/ID payload retained in a receipt. A discarded or expired payload is not an ACK.
- Unprocessed payload retention at most 7 days and never beyond signed expiry; explicit cleanup and cleanup on journal operations, no background scheduler yet. Drop by scope/signer hooks; actual Core and membership event wiring later. Regrant/rekey uses fresh scope tokens. App termination cannot erase committed state.

## Future integration contract

Core remains independently functional; Mesh is an optional delivery and task coordinator. Actual local authorization, commit-time revalidation and deduplication are enforced by Core. If Core accepts or intentionally consumes a signed event, it atomically records event identity with local result before ACK. If no ACK, retry within the bounded window; after retention/expiry, reconcile against current Core revisions instead of using stale copies. No claimed exactly-once calls.

This is single local inbound queue groundwork. Per-peer outbound tracking, durable incremental cursor negotiation, journal cleanup scheduling, physical pairing, scoped transport, conflict decision, and Core catalog integration remain future increments. Durable scope epoch and rotation must be designed with authenticated encrypted transport; do not assume session tokens can be reused across reconnects. No real catalog data in the unscoped manual pack or this development preview. No new Android permissions or external IPC endpoints.

## Verification

Synthetic unit and Android instrumentation fixtures cover codec compatibility, deterministic event IDs, AES-GCM tamper and associated data, reopening persisted queue, exact ACK, stale ACK, replay, capacity, scope mismatch, deny-by-default caller checks, expiry versus ACK, and revocation. Physical UAT separate.

## v0.3.3 synthetic transport adapter

The [signed delta lab](../history/lab-delta-exchange.md) exercises the journal in an isolated synthetic database with separate encryption key. The peer receipt confirms journal acceptance or duplicate only, never a Core acknowledgment. Repeated same-day signed observations have the same event ID and cannot resurrect an acknowledged or discarded payload. Epoch reset discards pending synthetic payloads from that peer; existing minimal receipts expire normally. No production transport or Core adapter is exposed.

## v0.3.4 receipt reconciliation

[Incremental reconciliation](delta-reconciliation.md) queries bounded exact event receipt IDs per household, provider/item scope and trusted signer. The receipt may reflect a consumed or discarded payload; it is a replay checkpoint, not proof of currently available knowledge. The sender offers at most 16 IDs; restart does not rely on an untrusted remote sequence number. No persistent outbound global cursor or additional knowledge copy. Existing schema retained.
