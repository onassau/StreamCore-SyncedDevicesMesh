# Durable scope epoch and signed delta exchange — v0.3.3-alpha (build 10)

> **Archive.** This page is kept as a record and is no longer updated. Today's behavior is in the [handbook](../README.md).

![Synthetic delta pipeline](../diagrams/lab-delta-exchange.svg)

## Try it

Bilateral pairing and local network selection as before. Enable Synthetic provider overlap test AND Exchange signed synthetic delta on both devices. Start the listener on one and connect from the other. Default same-provider/common-item fixtures allow both peers to send one signed observation. Reconnect on the same UTC day to reuse the epoch and suppress duplicate events. Change provider or choose non-overlap on one device to deny before opening the journal. Manual reset on both peers creates a new epoch; one-sided reset blocks the session. No real data can be supplied by this UI.

## Wire and security

- SCS2 (0x53435332) replaces the SCS1 magic only when both sides deliberately enable delta lab. The preceding [overlap exchange](../technical/scope-negotiation.md) is unchanged, and the next stage is entered only on matching synthetic provider and the one possible common fixture item.
- Inside the same mutually pinned TLS 1.3 connection, exchange one byte presence flag (0 missing / 1 present), then if present a fixed SHA-256 digest of the 32-byte random epoch secret. Client writes first, server reads first. Both absent: exchange independent fresh 32-byte random contributions in client/server order, derive 32 bytes with HKDF-SHA256 (zero 32-byte salt, info UTF-8 SC-MESH-LAB-EPOCH-1 + NUL + binding). Binding = household root identifier, sorted root fingerprints and exact synthetic provider, colon-separated. Both present and equal: reuse. Missing on one side, mismatch, invalid flag or storage failure: terminate, no automatic overwrite. This is pair-local only, not a household gossip key.
- Each side persists before sending HMAC-SHA256(epoch, ASCII SC-MESH-LAB-EPOCH-CONFIRM-1) and requires the peer confirmation. Provider HMAC uses UTF-8 SC-MESH-LAB-PROVIDER-1 + NUL + binding. Item HMAC uses UTF-8 SC-MESH-LAB-ITEM-1 + NUL + lowercase provider token + NUL + fixture-common. The epoch is encrypted at rest using separate Android Keystore AES-GCM with local slot as AAD. Up to 128 local stored epochs. No raw key in logs, frames after setup or exports; best-effort zero key byte arrays. No secure-erasure or rollback-proof claim. Reset/revocation deletes local epoch and drops queued synthetic payloads; peer revocation is still local, and stale unmatched epoch requires bilateral reset.
- Each direction sends unsigned 16-bit length 1–2048, followed by one signed ScopedDeltaWire v1 record. Client sends first, server admits and returns one byte (1 accepted / 2 duplicate) and 32-byte exact event ID, then roles reverse. Any malformed/over-limit, non-overlap, revoked, incorrect signature/scope/lookup/signer, expired or full journal fails closed. Only the fixed fictional observation is allowed; actual Core never receives it. Signed event identity (not signature bytes) is stable during a UTC day; reprocessing a later day can produce new evidence.
- Receipts are journal-level evidence only. They are NOT Core durable commit ACKs and do not clear pending encrypted payload. Isolated synthetic SQLite uses separate encryption key, existing seven-day retention and bounded replay receipts. No second catalog or automatic exchange. Review the privacy limitations of HMAC intersection (trusted peers can guess inputs), key rotation, crash recovery, candidate minimization and production multi-peer scope semantics before enabling real data.

## Cross-platform & validation

Fixed big-endian frame, TLS, standard HMAC/HKDF and explicit state are independent of OS; ScopedDeltaWire v1 uses JVM modified UTF-8 (see platform architecture); a portable replacement or independent conformance implementation is mandatory before production interoperability. Android instrumentation exercises real pinned Keystore TLS, new/reused epoch, duplicate suppression, provider mismatch, no overlap and one-sided reset. JVM tests check token isolation. Physical two-device tests and production security review remain pending. Next: incremental bounded reconciliation and per-peer cursors; only later Core integration and authorized catalog evidence.

## v0.3.4 evolution

[SCS3 incremental reconciliation](../technical/delta-reconciliation.md) supersedes SCS2 for the delta lab; the epoch derivation and encrypted storage remain compatible, but the frame version is deliberately incompatible. It exchanges up to 16 offered events and uses exact receipt checkpoints instead of resending a single record every time.
