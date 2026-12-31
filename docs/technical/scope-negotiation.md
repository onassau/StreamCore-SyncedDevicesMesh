# Scope negotiation — v0.3.2-alpha (build 9)

![Scope negotiation](../diagrams/scope-negotiation.svg)

This opt-in synthetic test extends the existing pinned TLS 1.3 connection, not the catalog. Both users select the scope test. The default fixtures have one shared and one unique item per device. Enable different provider on one device to deny before item exchange, or non-overlap on one device to return zero. Neither device imports data or persists the generated session tags.

## Portable wire test (SCS1)

All fields are inside pinned mutually authenticated TLS, with existing deadlines and cancellation. The following uses big-endian integers and fixed 32-byte values; no Android-specific type crosses the network.

1. Client sends magic 0x53435331 and 32 cryptographically random bytes; server replies same magic and independently random 32 bytes. Unknown protocol fails, no fallback.
2. HKDF-SHA256 with 32 zero salt bytes, IKM client random followed by server random, ASCII info SC-MESH-SCOPE-LAB-1, output length 32. Key is session-only. Both sides exchange HMAC-SHA256(key, UTF-8 "SC-MESH-PROVIDER-1" + zero byte + synthetic domain). Client sends first. Different tags terminate before item frames.
3. Item key = HMAC-SHA256(key, ASCII SC-MESH-ITEM-KEY-1 followed by matching binary provider tag). Item tag = HMAC-SHA256(item key, UTF-8 SC-MESH-ITEM-1 + zero byte + item fixture identifier). Client sends first, then server; unsigned 16-bit count (0..128), followed by count fixed 32-byte tags in lexicographic byte order. Reject invalid count, duplicate, truncated or unknown frames. Compare local intersection; no item names, observations or payloads. Scope keys are discarded after the exchange.
4. Results display matching provider and common item count only; no durable ProviderItemScope, journal or task authorization is produced. Recheck peer trust between phases.

## Boundary and limits

- Only fixed synthetic .invalid domain fixtures are constructible in this increment. No Core adapter, raw endpoint, real title, provider ID, credentials, subscription or catalog read.
- TLS hides messages from outside observers. Session tags differ across connections; a paired peer knows the key and can test guesses against offered tags and learn the bounded candidate count. This is **not malicious-secure PSI** and does not establish entitlement. Before real-data enablement, review threat model, durable scoped key/epoch lifecycle and candidate minimization, and use Core's independent exact canonical hostname/eligible item/variant/generation checks on both ends. Never share a full inventory or write remote-only entries.
- Android is first. The byte protocol and standard primitives are independent of platform; cross-language golden vectors and independent implementation remain prerequisites for other platforms. RFC 5869 HKDF test vector and overlap/negative tests cover the current lab.

## Acceptance

Automated JVM tests exercise overlap, different provider, non-overlap, unknown version, and pre-send revocation. Android instrumentation repeats overlap and negative cases using actual paired Keystore TLS credentials. Physical two-device acceptance is pending. Real-catalog sync is blocked until local eligibility, durable scoped keys and safe application are implemented and validated.

Reference: [RFC 5869 HKDF](https://www.rfc-editor.org/rfc/rfc5869).

## v0.3.3 extension

SCS1 remains the ephemeral overlap-only test. SCS2 uses magic 0x53435332, the same ephemeral overlap exchange, and an additional [isolated durable synthetic epoch/delta stage](../history/lab-delta-exchange.md) only after overlap. No fallback between modes.
