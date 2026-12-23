# Synced Devices Mesh — architecture and phased implementation

Owner decision: renamed from Synced Device Knowledge on 23 December 2026. The add-on covers knowledge, task orchestration, caching and synchronization across explicitly paired household devices. This is local-first, not a media server or IPTV provider.

## Protocol execution sequence

1. Check compatible fresh local result.
2. Check validated available mesh observations.
3. Check another peer's active claim.
4. Reserve a task for a bounded time.
5. Execute via eligible local Core capability with its own authorized provider/API account and quota.
6. Sign and distribute permitted observations.
7. Other peers verify signer, scope, content ID, freshness and compatibility before local Core evaluates and applies evidence.

Partitions may cause duplicate calls: leases are optimization, not distributed locks. Disconnect/restart expires local reservations; no exactly-once claim. Account quota is authoritative locally; never bypass upstream limits or share API tokens.

## v0.1.0-alpha foundation

Pure Kotlin protocol model, P-256 SHA256withECDSA via standard JCA, canonical length-prefixed UTF-8 bytes with versioned domain separation, SHA-256 content addressing, explicit household key registration, origin-specific retraction, bounded in-memory observation index and monotonic-clock lease table. P-256 chosen over proposed Ed25519 for platform compatibility down to Android 10; Android Keystore device keys, user-authenticated pairing and persistent storage are follow-up work. No custom encryption. Explicit local reject wins; conflicting compatible evidence is never automatically accepted. A trusted signature proves origin, not correctness. Multiple peers repeating a result do not establish independent evidence. Metadata namespace/ID, title, type, year, locale only; no provider login, stream location or watch-state. Signatures and index fixtures are synthetic and local only.

## v0.1.0-alpha.1 local identity and pairing preview

Android Keystore generates a non-exportable P-256 signing key without requiring device unlock on each future background signature; hardware backing is device-dependent. App-private preferences persist the local household, member public keys, and locally revoked identities; no automatic recovery of a replaced device key. The bounded invitation is signed by the asserted device key, expires after ten minutes, carries no credentials, and proves possession only. Compare the complete fingerprint in person; acceptance is explicit and bilateral. A previously paired or revoked device registry cannot silently switch households. Revocation is local and durable, not yet disseminated. No network, QR scanner or persisted observation journal yet. Physical two-device verification remains outstanding.

## Next stages

- Identity and membership: QR invitation with out-of-band key verification, distributed revocation and key rotation; no implicit household membership. Pairing authorization and storage must precede network listener.
- Transport-neutral adapter: LAN mDNS (only opaque pairing capability), encrypted authenticated sessions, Wi-Fi/BLE/NFC as optional discovery/pairing assists; Tailscale/Headscale/WireGuard optional user-controlled reachability, no required cloud. Evaluate Iroh/QUIC transport against Android footprint, F-Droid buildability, permissions and relay metadata leakage before adopting. No public WAN exposure by default.
- Durable Room/SQLite append-only signed observation log, bounded CBOR schema, optional compressed packs after decompression bounds, Merkle reconciliation/delta sync, origin-specific invalidation, deterministic CRDT-style merge and conflict review. Store-and-forward optional peer/mailbox with opt-in scope; encrypted end to end; no inference that remote database is authoritative. Self-hosted node is optional coordination only, never a media server.
- Core integration: generic signer-authorized IPC, local source visibility and matching, individual user decisions override imported evidence, provider/account quotas and WorkManager scheduling. Core 0.6.9 target; actual real-provider identity integrity must be verified before applying remote evidence.
- Physical two-device acceptance: overlapping catalog, local rejection, conflicting years/identities, replay, revoked peer, reconnect/partition, duplicate lease, bounded data, no credentials, no-addon regression. Measure reused observations, avoided lookups, elapsed time and errors without telemetry.

## v0.2.0-alpha: durable knowledge and manual transport

![Knowledge exchange](diagrams/knowledge-exchange.svg)

SQLite schema v1 stores the newest signed record per household, origin fingerprint and content ID. Indexed lookup and stable keyset pagination avoid loading the complete catalog. Expired records are pruned on accepted writes; capacity is 100,000 records globally; no silent eviction of fresh evidence. A conflict returns at most two distinct candidates as a signal, not a complete provenance display. Every read verifies current local trust, household, signature and TTL; revocation blocks late imports and exports. The state is app-private, device protected by normal Android isolation; observation DB is not separately encrypted at rest. No network permissions. Pack version 1 holds at most 128 independently signed records, bounded to 270,000 bytes; strict decoding rejects trailing data, invalid lengths and unknown versions before import. Import records are independently committed; duplicates are idempotent and conflicts remain distinct. Manual exports are plaintext and user-controlled, not secure automatic sync. Keyset paging is a non-atomic snapshot, so rerun export after changes. Merkle inventory, encrypted session transport, QR scanning, and physical two-device validation are future work. No real IPTV catalog ingestion/application yet.

## IPC boundary

![Core and Mesh IPC](diagrams/mesh-ipc.svg)

See [Mesh IPC v1](mesh-ipc-v1.md). Proposed host protocol intentionally independent of metadata v2, matching policy remains Core's responsibility. Kotlin operation and payload validation is implemented; no exported service or Core caller yet. Only after Core integrity and pairing tests pass may an actual catalog consume remote evidence.

## Roadmap

See [README](../README.md) for staged versions. No official signed publication.
