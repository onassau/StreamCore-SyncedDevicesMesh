# Synced Devices Mesh — architecture and phased implementation

> v0.8.0 delivers real movie metadata between StreamCore apps and carries live rooms. See [bundle synchronization](bundle-sync.md) for the session, queue and states, and [live rooms](live-rooms.md) for the lasting channel. The sections below record the earlier design steps.

Owner decision: renamed from Synced Device Knowledge on 23 December 2026. The add-on covers knowledge, task orchestration, caching and synchronization across explicitly paired household devices. This is local-first, not a media server or IPTV provider.

<img src="../images/showcase/flow.webp" alt="StreamCore decides, Mesh delivers. The add-ons in StreamCore, and the dashboard of Mesh." width="100%">

## Provider scope and bundle revisions — mandatory design amendment (23 December)

![Provider overlap](../diagrams/provider-scope-revision.svg)

Only devices with an **exact matching configured IPTV provider DNS hostname and overlapping locally authorized catalog items** may exchange provider-derived knowledge or coordinate provider-related tasks. Same hostname is necessary, not sufficient: different subscriptions may expose different items. Core checks local source entitlement and compatible item identity/variant before exporting and rechecks before applying. Never create remote-only library entries. Do not collapse subdomains, infer domain from CDN/redirect, reveal raw domain through discovery, share a full inventory, or equate provider IDs across sources.

Before data exchange, negotiate private scope/item intersection in an authenticated encrypted session, with domain-separated opaque keyed scope identifiers (no bare domain hashes, no public household identifier as a key). Bind lookup, observation, lease, result, invalidation and cursor to the negotiated scope. No compatible scope, local item, consent or version means no exchange. Removing/ disabling a provider or revoking trust invalidates pending use. Provider scope does not authorize playback. Scope tokens, key establishment and item-matching protocol remain unimplemented; no catalog data may use the unscoped manual pack prototype.

Core owns stable logical bundle ID, persistent monotonically increasing local revision, active generation, scoped content fingerprint and capability version separately. Remote revision numbers are not comparable as freshness or authority; stale proposals must revalidate. See the [Core contract](https://github.com/onassau/StreamCore/blob/develop/docs/technical/provider-scope-revision.md). Core must remain fully usable with zero, some or all independently installed add-ons. No Mesh dependency in local catalog, matching or playback.

## Protocol execution sequence

1. Check compatible fresh local result. Before any peer lookup or claim, require an eligible shared provider and local item scope.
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
- Transport-neutral adapter: LAN mDNS (temporary opaque endpoint name; never a pairing credential), encrypted authenticated sessions, Wi-Fi/BLE/NFC as optional discovery/pairing assists; Tailscale/Headscale/WireGuard optional user-controlled reachability, no required cloud. Evaluate Iroh/QUIC transport against Android footprint, F-Droid buildability, permissions and relay metadata leakage before adopting. No public WAN exposure by default.
- Bounded encrypted pending delta journal and per-peer cursor negotiation, optional compressed packs after decompression bounds, Merkle reconciliation/delta sync, origin-specific invalidation, deterministic CRDT-style merge and conflict review. Store-and-forward optional peer/mailbox with opt-in scope; encrypted end to end; no inference that remote database is authoritative. Self-hosted node is optional coordination only, never a media server.
- Core integration: generic signer-authorized IPC, local source visibility and matching, individual user decisions override imported evidence, provider/account quotas and WorkManager scheduling. Core 0.6.9 target; actual real-provider identity integrity must be verified before applying remote evidence.
- Physical two-device acceptance: overlapping catalog, local rejection, conflicting years/identities, replay, revoked peer, reconnect/partition, duplicate lease, bounded data, no credentials, no-addon regression. Measure reused observations, avoided lookups, elapsed time and errors without telemetry.

## v0.2.0-alpha: durable knowledge and manual transport

![Knowledge exchange](../diagrams/knowledge-exchange.svg)

SQLite schema v1 stores the newest signed record per household, origin fingerprint and content ID. Indexed lookup and stable keyset pagination avoid loading the complete catalog. Expired records are pruned on accepted writes; capacity is 100,000 records globally; no silent eviction of fresh evidence. A conflict returns at most two distinct candidates as a signal, not a complete provenance display. Every read verifies current local trust, household, signature and TTL; revocation blocks late imports and exports. The state is app-private, device protected by normal Android isolation; observation DB is not separately encrypted at rest. No network permissions. Pack version 1 holds at most 128 independently signed records, bounded to 270,000 bytes; strict decoding rejects trailing data, invalid lengths and unknown versions before import. Import records are independently committed; duplicates are idempotent and conflicts remain distinct. Manual exports are plaintext, unscoped and user-controlled, not secure automatic sync. Synthetic lab observations only; never export real IPTV catalog data. Keyset paging is a non-atomic snapshot, so rerun export after changes. Merkle inventory, encrypted session transport, QR scanning, and physical two-device validation are future work. No real IPTV catalog ingestion/application yet.

## v0.2.1-alpha: provider-scoped protocol primitives

ProviderItemScope validates two opaque 64-character lowercase hex tokens; ScopedLookup includes both in the scoped task identity. ScopedAttestation commits to both scope tokens and the metadata fact in an independently domain-separated signature. The verifier checks the expected local scope, lookup, household, trusted key, timestamps and signature. It does not establish entitlement or truth. Scoped records cannot be put into the unscoped pack API. The proposed IPC DTO now requires scope for all non-STATUS operations. No actual token negotiation, encrypted transport, scoped persistence, exported Android service, or real Core catalog use; the lab journal remains separate. Unit regression fixtures cover cross-provider/item isolation, modified signed scope and expiry.

## v0.2.2-alpha: Persistent Delta Journal & Synchronization State

See [delta journal](delta-journal.md). Inbound scoped queue uses app-private SQLite, Keystore AES-GCM encrypted temporary payloads and bounded replay receipts. ACK follows a durable Core commit; no duplicate catalog/cache. No per-peer cursor, outbound adapter, scheduled cleanup, actual Core binding or network yet. Unscoped lab storage remains synthetic-only.

## v0.2.3-alpha: QR pairing and trust management

[Pairing design](qr-pairing.md): signed invitation QR display and optional on-device camera scanning with no image storage or external scanner. Review of the entire fingerprint and explicit trust remain mandatory, including bilateral exchange. A local revoked identity cannot rejoin; pending scoped payloads from revoked identities are discarded on revocation and cleanup retries on launch. Physical device camera tests and network authentication remain outstanding.

## v0.3.0-alpha: mutually authenticated LAN probe

[LAN transport design](lan-transport.md) implements explicit one-shot TLS 1.3 with the exact transport keys delegated by the selected paired identities on both sides. Numeric RFC1918 IPv4 on the selected Wi-Fi/Ethernet subnet only, no DNS, public discovery, background listener, WAN relay or metadata transfer. Fixed bounded ping/pong only. Socket deadline and lifecycle cancellation. Private scope negotiation, application protocol, authenticated discovery, cursors and real Core data remain future work.

## v0.3.1-alpha: local endpoint discovery

[Local DNS-SD discovery](lan-discovery.md) supplies temporary untrusted endpoint hints only. Explicit opt-in advertisement during a one-shot listener, user-started bounded scan and manual endpoint selection; the pinned mutual TLS check remains decisive. No provider/item information is disclosed by the app during discovery. No background scan, public discovery or automatic connection.

## v0.3.2-alpha: synthetic scope negotiation

[Session scope test](scope-negotiation.md) compares one synthetic provider first, then a bounded synthetic item set, over the pinned mutually authenticated TLS connection. Ephemeral HKDF/HMAC tags are not persistent scopes, not anonymous to a trusted peer and not proof of local access. Real catalog data remains disabled pending the Core eligibility gateway, reviewed durable scope keys, and integration and physical integrity tests.

## v0.3.3-alpha: durable pair epoch and signed delta lab

[Encrypted delta exchange](../history/lab-delta-exchange.md) uses the SCS2 test mode, independently random contributions over pinned TLS, pair/domain-bound HKDF epoch, Keystore AES-GCM persistence and exact signed synthetic observation transfer with bounded journal receipts. Matching provider and common fixture are mandatory on each session. One-sided reset, different stored epochs or invalid scopes fail closed. No household-wide gossip key or Core ACK; actual entitlement, production scope protocol review, local catalog revalidation and physical tests remain required.

## v0.3.4-alpha: incremental reconciliation

[Bounded Merkle page reconciliation](delta-reconciliation.md) compares exact peer/scope receipt roots before sending payloads, then requests only missing observations. Durable per-event receipts are restart checkpoints; no global log cursor, no inferred catalog eligibility and no second library. SCS3 replaces the previous synthetic SCS2 mode without fallback. A larger paged inventory and portable wire conformance remain future work.

## v0.4.0-alpha: task reservation and shared add-on experience

See [task reservation](task-reservation.md) and [experience](../history/experience.md). SCS4 is an explicitly selected synthetic extension of SCS3; a bilateral availability offer and claim vote bind the local reservation to a single scoped task. Each side uses a monotonic 15-second lease, releases on exit, and never starts a real operation. No global distributed lock, multi-peer arbitration, task takeover or real Core adapter. The dashboard and five-step onboarding use the Metadata Companion visual language without creating a runtime dependency on it.

## Cross-platform contract

[Platform-neutral architecture](platform-architecture.md) is mandatory for all future protocol increments: Android is first, iOS/iPadOS, webOS, Tizen and Windows are future adapters. Root identity and transport credentials are distinct. No Android types in peer wire messages.

## Distributed knowledge direction

Mesh is not a blockchain: no global consensus, immutable permanent history, token economics or full replication. Future authenticated transport uses scoped content-addressed signed observations, selective gossip between explicitly trusted peers, Merkle reconciliation where justified, and deterministic conflict handling/CRDT semantics only for compatible data types. Core holds authoritative local catalog/metadata and manual decisions. Bounded delta delivery, retractions, replay receipts, provenance and trust assessment allow correction and expiration. No public ledger, no automatic transitive trust, and no implication that several peer signatures establish independent evidence.

## IPC boundary

![Core and Mesh IPC](../diagrams/mesh-ipc.svg)

See [Mesh IPC v1](mesh-ipc-v1.md). Proposed host protocol intentionally independent of metadata v2, matching policy remains Core's responsibility. Kotlin operation and payload validation is implemented; no exported service or Core caller yet. Only after Core integrity and pairing tests pass may an actual catalog consume remote evidence.

## Roadmap

See [README](../../README.md) for staged versions. No official signed publication.

## v0.4.3 actual single-item pilot

See [actual scoped knowledge pilot](../history/real-knowledge-pilot.md). Live Core Binder challenges revalidate local eligibility; production SCK1 has distinct framing from SCS1/3/4 fixtures. No actual catalog replication or automatic application.
