# Cross-platform ecosystem architecture — Android first, platform neutral by design

Owner decision, 23 December 2026: the long-term product family includes Android phones/tablets/TV, Apple iOS/iPadOS, LG webOS, Samsung Tizen, Windows and potentially additional platforms. Android remains the only implementation target for the current increment. This is a normative architecture boundary, not a claim that those platforms already work or support every API.

![Platform-neutral boundaries](../diagrams/platform-adapters.svg)

## Stable shared contract vs replaceable platform implementation

| Shared, platform-independent semantics | Platform adapter |
| --- | --- |
| Media identity, independently validated provider/item eligibility, local bundle revision, canonical content fingerprint, provenance, explicit decisions | Local catalog database, platform storage/crypto, UI and player |
| Versioned capability discovery, least privilege, cancel, timeout, consent, failure state | Android Binder/Messenger + signer/UID; future platform-permitted in-process or local IPC bridges |
| Signed device identity, public-key fingerprint, credential delegation, explicit trust, retraction, scoped task/observation IDs | Android Keystore now; future OS-backed key storage, platform-specific user consent and pairing UI |
| Authenticated connection, bounded frames, independent protocol/version negotiation, opaque scope and cursors | Android LAN/TLS now; native or reviewed browser-compatible transport adapters later |
| Delta ACK after local commit, bounded retention, replay, conflict and expiry behavior | Local DB/journal and foreground/background scheduling appropriate to OS |

No Android package, UID, Parcelable, Room entity, Java class serialization, Media3 type, device model, wall-clock timestamp or platform-specific identifier is a cross-device identity. Never send provider credentials/raw URLs or duplicate catalog data. Devices only exchange permitted observations for the same configured provider domain AND overlapping authorized items. Core remains fully functional with zero/some/all addons on every platform.

## Security and interoperable encoding

- Distinguish durable signing identity from replaceable delegated transport credentials. Root fingerprints are SHA-256 of canonical DER SubjectPublicKeyInfo P-256 public keys; prove possession and verify root-signed transport delegation, not OS certificate issuer, package name or device model. Legacy root-only invitations do not grant transport. Revocation, rotation/version, replay and consent remain explicit; do not silently regenerate root identity or reduce security for a constrained platform.
- Keep existing Android local prototype encoding isolated: JVM DataOutputStream.writeUTF means modified UTF-8, unsigned 16-bit big-endian byte count, not generic UTF-8; canonical attestation fields use separate 32-bit length-prefixed UTF-8, and ECDSA signatures are DER. Record these distinctions and version identifiers, no assumption all codecs are identical. Before production interchange, publish language-neutral bounded byte schemas and independently reproducible golden vectors; prefer an explicitly specified canonical standard such as deterministic CBOR after review, no Java serialization. Reject ambiguous encodings/unsupported versions. Format evolution is additive where compatible; breaking changes negotiate a new wire version without conflating APK SemVer.
- Capability negotiation is per peer and feature: transport/client/listener, metadata provider execution, physical-stream analysis, signed evidence, delta receive/send, scope and protocol version, resource and lifecycle constraints. A peer can receive useful observations without executing tasks or listening continuously. Absence of capability means unavailable, not insecure fallback. Never assume a TV can act as a hub or that mobile OS background execution is guaranteed.
- Network discovery and transport are replaceable (LAN/Wi-Fi as first adapter, optional user-owned overlay later). For sandboxed TV/web clients assess allowed sockets, certificate APIs, local discovery and background limitations before choosing a supported transport. A host-mediated or browser-compatible secure session is a future option only if equivalent peer authentication, encryption, consent and scope can be proven; no required server, tracking or public relay. Browser or TV restrictions must not force insecure trust or platform-wide changes.
- Conformance gates before enabling any new platform: golden bytes/signatures/IDs, same-domain/non-overlap denial, mutual authentication with an independent implementation, revocation/rekey, lifecycle/reconnect, no-addon fallback, malformed input/bounds, no credential exposure, actual playback/catalog and user acceptance. Physical feasibility review plus platform terms/distribution review; no promises of feature parity on launch.

## Delivery sequence

Android today: native Kotlin/Compose, Room, Media3, Keystore, Android Binder for host IPC, Android networking. Future ports are separate increments using adapters (iOS/iPadOS native, webOS and Tizen packaged runtime, Windows desktop; exact implementation and capability limits to be researched). Do not prematurely rewrite Core into a shared framework or build a mandatory server. Stabilize the portable semantic and wire interfaces, keep platform dependencies behind adapters, and validate a second independent implementation early once the Android protocol has a stable secure pilot. UI and media playback may remain native, no shared DB or identical rendering requirement.

For existing Core/metadata IPC: Android-specific authorization is valid within its Android boundary, not a peer-network protocol. Media data ownership and generic capability semantics survive the port. No new platform supported or tested by this document.
