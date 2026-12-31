# StreamCore Mesh host IPC v1 — proposed contract

**Status:** v0.4.2-alpha implements a limited local [host IPC pilot](host-ipc-pilot.md) (authenticated STATUS and separate synthetic delivery only). Production lookup, reservation, application, ACK and real-source acceptance remain unimplemented; do not treat the proposal below as an exposed production API. Separate from [metadata IPC v2](https://github.com/onassau/StreamCore/blob/develop/docs/technical/headless-ipc.md).

![IPC boundary](../diagrams/mesh-ipc.svg)

## Provider-scoped contract amendment (normative, not implemented)

The typed DTO now requires an opaque provider/item scope for LOOKUP, RESERVE, COMPLETE, RELEASE and CANCEL. The previously unscoped lab pack is not compatible. Core must negotiate and validate the scope before binding IPC to real catalog data. RELEASE/CANCEL and replies are bound to the exact owning scope/session/request. The signed observation, content and lease identifiers must commit to their scope, and compatible scope must be validated on export, import, lookup and application. STATUS advertises provider-scope support; missing capability or incompatible version returns unavailable, never falls back to unscoped exchange. No raw configured endpoint, domain, account identifier or provider-local ID in peer messages or logs. Core validates locally enabled provider domain and common authorized items, including compatible kind/year/edition/variant, before and after transfer. A bundle revision is a local optimistic concurrency guard, not a portable identity or peer freshness measure. Preserve independent metadata IPC v2 and no-addon behavior. See [architecture](architecture.md) and [generic Core contract](https://github.com/onassau/StreamCore/blob/develop/docs/technical/provider-scope-revision.md). This amendment is a prerequisite to production IPC; current DTO validates scope shape and scoped signature primitives exist, but entitlement, negotiation, IPC wire mapping and actual service are not implemented or exposed.

The [v0.3.2 scope test](scope-negotiation.md) exercises the network intersection with synthetic fixtures only. Its ephemeral tags MUST NOT be passed into ProviderItemScope or production IPC. An eventual host capability must expose only bounded eligible candidate item identities after explicit consent, revalidate generation/eligibility immediately before export and application, and establish reviewed durable scope identifiers; no catalog dump or raw domain on peer transport.

## Delta delivery acknowledgment (future IPC)

[Local journal implementation](delta-journal.md) supports exact event IDs and bounded replay receipts. Core must atomically record the accepted/consumed event ID with its local transaction before confirming delivery. Mesh clears the pending payload only after the corresponding authenticated commit acknowledgment; timeout, expiry and discard are not ACK. No second catalog or metadata cache. This is a proposed host operation, not an exposed IPC endpoint or additional numerical operation ID yet.

## Responsibilities

Core owns opt-in, source eligibility, identity resolution, local cache, manual decisions, quota and execution. Mesh owns signed scoped evidence, trust, exchange, lease hints. Metadata Companion continues to execute authorized external metadata lookups using its own credentials via existing Core↔Metadata IPC v2. Mesh never invokes the metadata add-on directly. Never transmit account identifiers, credentials, stream URLs, provider IDs, watch history, profiles, playlist dumps, artwork URLs or arbitrary commands. No background processing or content access merely because a peer requests it. No network role for Core itself. The real-source catalog-integrity gate must be verified before received knowledge can change a catalog.

## Discovery and authorization (future implementation)

- Discover capability `nl.streamcore.action.MESH_SERVICE`; explicit selection by user and pin current installed APK signer set plus component/UID (same model as metadata v2). Setup activity `nl.streamcore.action.MESH_SETUP`, explicit package, Android-provided calling package and confirmation of full signer fingerprint; no package identity from extras.
- Each Messenger request validates sending UID matches exactly the paired host package and current signer set; each response validates service UID, component, current signer and correlation. A signer change, revoked host or unsupported version fails closed. Separate host pairing from mesh peer pairing. Independent signed APKs are supported. No exported Core service; bound service only, never implicit intent during normal work.
- One active request per bound session, five-minute monotonic session, client death/unbind cancels operations and releases owned leases; no background completion without consent. Timeouts: status/lookup 5 s; reserve/complete/release 5 s. No network call from IPC handler; local-only fallback on unavailable/timeout. Version negotiation occurs with STATUS; unsupported version returns incompatible.

## Request envelope

Android Messenger primitive Bundle: `what` operation, `version=1`, `id` canonical UUID. No Parcelables from caller, binder handles other than reply Messenger, or unbounded data. Whitelist exact fields, reject wrong types and unknown fields. From lookup: namespace 1–64 ASCII identifier, MOVIE/SERIES, title 1–256 no control/URL/@, year 1888–2100 (unknown years ineligible for v1), locale ISO-style 2–3 lowercase code optionally region. No catalog-wide lookup, batch quota, or untrusted normalized title override. Each non-STATUS payload carries providerToken and itemToken (64 lowercase hexadecimal characters each). LookupKey encodes namespace/kind/title/year/locale as versioned length-prefixed UTF-8 SHA-256; ScopedLookup.taskId additionally commits to both scope tokens, domain-separated with SC-MESH-SCOPED-TASK-1. Core derives its own normalized title/confirmed aliases, never just provider ID.

| what | Operation | Additional request fields | Response payload |
| --- | --- | --- | --- |
| 1 | STATUS | none | capabilities, supportedVersion, ready; no household fingerprint or peer list |
| 2 | LOOKUP | scope, namespace, kind, title, year, locale | 0–16 bounded signed observation records + conflict/truncation flags; no authoritative matching decision |
| 3 | RESERVE | scope, lookup fields, leaseMillis 1–60000 | status wait or ok, leaseId UUID, expiresInMillis; advisory, local-only until distributed coordination exists |
| 4 | COMPLETE | scope, lookup fields, leaseId, externalId (1–64 identifier), provenance enum | accepted/rejected; Mesh signs its local observation after verifying owning session, exact task and unexpired lease; do not copy credentials |
| 5 | RELEASE | scope, leaseId UUID | ack; only owner session can release exact lease |
| 6 | CANCEL | scope, targetId UUID | ack; only owner session request; no cancellation of another host |

Reply what=100, version=1, id, operation, status. Allowed enum: OK, UNPAIRED, INCOMPATIBLE, INVALID, BUSY, MISS, CONFLICT, WAIT, EXPIRED, REJECTED, CANCELLED, FAILED. Max 48 KiB total response including at most 16 individually encoded records, each ≤2048 bytes. Reject wrong/duplicate correlation, oversized, malformed or unexpected replies. Any incompatible result disables only Mesh, never basic IPTV. Positive metadata candidate still requires validation by Core against available source, local constraints and matching policy. Local rejection always wins.

## Task lifecycle

1. Reuse trusted fresh Core cache first.
2. LOOKUP fresh mesh observations (known type/year/locale), validate in Core.
3. If no eligible result, RESERVE task if authorized and quota allows.
4. Execute locally via ordinary Core/Metadata Companion path; playback outranks background work.
5. COMPLETE on successful bounded result; RELEASE/CANCEL on failure, timeout, lost connection or local policy change.
6. Reconcile signed records asynchronously after authenticated transport is available.

Lease optimization is not a distributed lock: partitions may duplicate calls, no exactly-once claim. Account quota is authoritative locally; unknown shared provider concurrency fails closed. No lease before consent; no forced work. Expiration uses local monotonic clocks, not remote wall clock. Changing holder/fencing invalidates old completion.

## Acceptance

- Exact provider domain and local authorized item intersection; same-domain different subscriptions, different domains/subdomains, hidden/removed streams and stale generation must deny. No plaintext domain in discovery or unscoped fallback. Test independently with zero/some/all add-ons.

- Shared golden fixtures for lookup ID, DTO/version/operation bounds and record bytes across Core and Mesh; compare independent APKs in API 29+ instrumentation.
- Positive and negative cross-APK host pairing, forged UID, changed signer, revoke, unknown version, bad types/lengths, wrong correlation, process death, stale lease and no-addon regression.
- Synthetic catalog only before real-source integrity evidence; physical two-device opt-in and no credential/history export.
- Current code in `MeshIpcContract.kt` declares operation IDs and validates scope-bound typed request payloads; ProviderScopedProtocol.kt implements task/content IDs and signature primitives; no scoped record wire mapper or journal. Wire mapper, reply encoding, Android authorization and service are a follow-up; this document specifies them so Core does not depend on Mesh-specific implementation.

## v0.3.3 network lab boundary

The [pair epoch and signed delta lab](../history/lab-delta-exchange.md) is not host IPC. Its scope identifier and transport receipt are not accepted as a real catalog authorization or a committed Core ACK. Host adapter must negotiate production scope and independently validate entitlement, generation, record/signature and expected revision before atomic application. No Android Binder or platform type enters the peer framing.

## v0.3.4 reconciliation boundary

SCS3 Merkle page equality and individual journal receipts optimize network transfer; neither implies committed Core data or local availability. A future host adapter must maintain independently authorized, revision-aware change cursors and atomic Core ACK. No protocol from the synthetic network lab is directly exposed through IPC.

## v0.4.0 reservation lab boundary

The SCS4 [reservation lab](task-reservation.md) exercises a pair-scoped advisory claim only. Its task ID, UUID and votes are synthetic, not host IPC reservations. The proposed RESERVE/COMPLETE/RELEASE/CANCEL host contract remains unchanged; actual host capability authorization, shared production scope, monotonic expiry, fencing, durable result verification, quota and local execution must be implemented independently. No arbitrary peer instruction or external API invocation.
