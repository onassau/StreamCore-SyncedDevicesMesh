# Encrypted LAN transport — v0.3.0-alpha (build 7)

![One-shot LAN probe](../diagrams/lan-transport.svg)

The first connection increment does not transport catalog data. It verifies that two explicitly paired devices can establish a mutually authenticated encrypted connection. It is not a permanent network service and does not implement discovery.

## Trust and protocol

- Stable P-256 DeviceIdentity signs invitations and observations; a separate non-exportable P-256 TLS transport credential uses Android Keystore SHA-256 and NONE digest permissions required by platform TLS. A v2 invitation signs the transport public key together with the root identity, household and issue time. Existing root identities stay unchanged; exchange and approve renewed invitations on both devices, rejecting old changed bindings. A fresh TLS context uses only the delegated transport key and an exact-key pin trust manager. Reject missing or multiple certificates, expired certificates, untrusted or revoked keys, key mismatch, own identity and any TLS downgrade. The TLS handshake proves possession of the delegated private key; a self-signed certificate is not trusted by a public CA. No trust-all manager or hostname-based identity shortcut, no CA fallback.
- TLS 1.3 only via the Android platform (API 29+). The application sends one fixed 32-bit SC-MESH probe and one fixed response after TLS succeeds. No variable-sized frames, app commands, provider domains, catalog data, household identifiers, secrets, or task execution. Recheck trust before exchanging the fixed frames and after receiving response. Each attempt creates a new context and closes sockets after use.
- Explicit user action on both devices. Only numeric RFC1918 IPv4, matching selected Wi-Fi/Ethernet interface subnet (prefix /8–/30), no broadcast, self, loopback, DNS resolution, VPN selection, cellular interface or public address. Connect uses the selected Android Network socket factory and binds the local address. Listener binds only that selected address, ephemeral port, accepts one connection, checks source subnet and current network before handshake. No wildcard listener, UPnP, router port forwarding, background worker, automatic reconnect or discovery. Local private addresses are not proof of trust.
- Accept timeout 45 s, IO/connect timeout 8 s, absolute watchdog 60 s; cancel closes sockets, hide panel or activity stop cancels. No logs of private payload/endpoint, address and port only displayed to the local user.
- Android INTERNET and ACCESS_NETWORK_STATE are normal permissions needed for local sockets and interface selection; no external service is contacted by this feature. Cleartext traffic remains disabled. Camera optional. No extra dependency, custom encryption, or public server.

## Two-device acceptance

Pair A and B in both directions. On each, open Encrypted LAN test, find local network, select the other trusted fingerprint. Start listener on A. Enter its displayed IPv4 and port on B; select the same Wi-Fi/Ethernet subnet. Connect. Both should report verified TLS 1.3 ping. Verify wrong selected peer, revocation, expired listener, wrong subnet/public address, cancellation, backgrounding and Wi-Fi client isolation. The test should fail closed and never attempt a public endpoint.

Automated tests: numeric IPv4, subnet, broadcast, public/loopback denial; Android API-29 instrumentation performs loopback mutual TLS with actual Android Keystore root identities and delegated transport keys, attempts a wrong peer, and verifies revoked identity rejection. Loopback is allowed only by the internal test directly invoking the TLS primitive, not by production LAN filtering. Physical two-device acceptance is outstanding.

## Cross-platform boundary

See [platform-neutral design](platform-architecture.md). Root identity, signed delegation and TLS are distinct from Android's Keystore access and network enumeration. Current Android-10 integration failed on the initial root-key TLS attempt; this correction separates the transport key and adds explicit diagnostic test failures without changing trust policy. The correction passed both push and pull-request mandatory Android CI, and was integrated into main in PR #7. Physical two-device acceptance remains outstanding.

## Next stages

[Local endpoint discovery](lan-discovery.md) is introduced separately in v0.3.1. Next: private provider/item intersection, authenticated durable scope epoch/key establishment (not derived from public household ID), bounded scoped frames and peer-specific cursors. No catalog exchange before that work and actual Core integrity validation. This probe cannot export TLS session key material and makes no claim to implement that negotiation. Core remains standalone; Mesh remains optional, no duplicate library.

References: [Android 10 TLS 1.3](https://developer.android.com/about/versions/10/behavior-changes-all), [Android Keystore certificates](https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec), [Android Network](https://developer.android.com/reference/android/net/Network).
