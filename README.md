<img src="app/src/main/res/drawable-nodpi/mesh_logo.webp" alt="StreamCore Synced Devices Mesh" width="144">

# StreamCore — Synced Devices Mesh

**Reuse gathered metadata across your devices. Orchestrate API calls across devices. Speed up your collection.**

[![Android CI (main)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml)
![Development version](docs/badges/version.svg)
![Android 10+](docs/badges/android.svg)
![Local-first](docs/badges/privacy.svg)

Optional Android add-on for the [StreamCore IPTV Media Library](https://github.com/onassau/StreamCore). Imagine multiple devices enriching the overlapping part of the same IPTV provider catalog without each device doing the same work. Only a matching configured provider domain and catalogs' locally authorized common items are eligible for future synchronization. Core works independently with no add-ons, some or all. Mesh is designed to reuse signed observations and coordinate work across trusted devices, while Core stays in control of matching and playback. No ads, tracking, mandatory accounts or centralized server.

## What you can try — v0.4.3-alpha development

- **Welcome and setup:** Companion-style five-step onboarding, persisted progress, system/light/dark appearance and expandable dashboard. Review onboarding whenever you like.
- **Pair devices:** show a short-lived signed invitation QR, scan with the optional in-app camera (or copy/paste the invitation), review the complete fingerprint in person, explicitly join the household and trust the sender. Exchange invitations both ways.
- **Synthetic lab only — remember knowledge:** record a manually confirmed metadata ID, search fresh local observations, see conflicts instead of silently merging incompatible identities.
- **Synthetic lab only — move knowledge manually:** export bounded pages of signed records to a local file, transfer to a trusted paired device, and import. Unknown/revoked signers, tampered, expired and wrong-household observations are rejected. Files are **not encrypted or provider-scoped**; use synthetic lab observations only, local storage and trusted private transfer. Never use real IPTV catalog data in this preview.
- **Manage trust:** revoke a device locally; its queued encrypted payloads are discarded, and the revoked key cannot silently rejoin.
- **Encrypted LAN test:** pair both devices, explicitly select the other peer and local Wi-Fi/Ethernet interface, start a temporary listener and enter its numeric IPv4 address and port on the other device. Mutual TLS 1.3 validates both root-signed delegated Keystore transport keys (exchange renewed invitations first) before a fixed ping/pong. No catalog data or external services involved.
- **Find nearby endpoints:** optional one-shot DNS-SD/mDNS discovery on the local network. Select an unverified endpoint instead of typing its address; the existing mutual TLS verification is still mandatory. Advertising is opt-in and temporary, with a random service name and no app identity or provider fields.
- **Bluetooth LE discovery:** optional 20-second scan and explicit temporary listener advertisement with only private IPv4/port. BLE does not transfer catalog data; verified TLS remains mandatory; mDNS and manual entry remain available.
- **Synthetic scope test:** compare one synthetic provider and bounded synthetic item sets over the pinned TLS connection. Same provider is necessary, then only common items count. No actual provider domains or catalog data are used; enable the test on both devices.
- **Synthetic signed delta exchange:** after provider and item overlap, establish or reuse an encrypted-at-rest pair epoch and reconcile eight signed fictional observations in each direction over TLS. Equal bounded Merkle roots skip the entire page; otherwise only missing event IDs are requested. Durable per-peer journal receipts resume interrupted transfers without re-sending accepted records. Real catalog data remains disabled.
- **Synthetic task reservation:** after verified overlap, epoch and delta reconciliation, two opted-in peers independently agree on an available task owner and a short-lived advisory claim. It is released at session exit. No real API call or distributed execution yet.
- **Local Core IPC pilot:** explicit APK signer review, pinned caller and bounded status/synthetic delivery; real catalog changes disabled pending integrity gate.
- **Actual scoped knowledge pilot:** start a live owner-authorized single-item session on both Core apps, choose real mode in Mesh, and connect locally. Only a matching exact configured provider domain and matching item token admit signed confirmed metadata-ID evidence. Core revalidates the live item and presents a local candidate; no automatic catalog changes.
- No automatic transfer, no Core catalog changes, no official signed APK yet. Test builds and results live in [Actions](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions).

![Local evidence flow](docs/diagrams/knowledge-exchange.svg)

**Protocol development:** provider/item-scoped request DTOs, task identifiers and signed observations now bind both opaque scope tokens. The scoped delta journal stores encrypted pending observations temporarily; exact acknowledgments remove payloads while retaining bounded replay receipts. No second catalog. The optional real pilot privately compares one locally authorized item and exchanges only a signed metadata-ID observation. The manual lab exchange remains isolated and unscoped.

## What's next

| Increment | Planned goal |
| --- | --- |
| 0.2.2-alpha | Persistent Delta Journal & Synchronization State (development primitives) |
| 0.2.3-alpha | QR pairing, local trust management (development; physical acceptance pending) |
| 0.3.0-alpha | Encrypted LAN probe, mutually authenticated with pinned paired keys (physical acceptance pending) |
| 0.3.1-alpha | Temporary local endpoint discovery + pinned TLS verification (physical acceptance pending) |
| 0.3.2-alpha | Synthetic session-scoped provider/item intersection test (development) |
| 0.3.3-alpha | Synthetic durable pair epoch and encrypted signed delta exchange (development) |
| 0.3.4-alpha | Bounded Merkle page reconciliation and durable per-peer receipt checkpoints (development) |
| 0.4.0-alpha | Companion-style onboarding/dashboard and bilateral synthetic task reservation |
| 0.4.1-alpha | Bluetooth LE discovery alongside mDNS/manual |
| 0.4.2-alpha | Authenticated Core IPC and scoped catalog-integrity pilot |
| 0.4.3-alpha | Actual single-item scoped evidence exchange, live Core revalidation (development) |
| 0.4.4-alpha | Automatic synchronization and recovery |
| 0.5.x | Capability selection, task takeover and quota-aware scheduling |
| 0.6.x | Optional user-controlled off-LAN connectivity and store-and-forward |
| 0.7.x | Collective evidence, conflict review and trust-policy improvements |
| 1.0.0 | Production readiness |

[Task reservation](docs/task-reservation.md) · [Onboarding and design](docs/experience.md) · [Cross-platform architecture](docs/platform-architecture.md) · [Incremental reconciliation](docs/delta-reconciliation.md) · [Durable delta exchange](docs/lab-delta-exchange.md) · [Scope negotiation](docs/scope-negotiation.md) · [Local discovery](docs/lan-discovery.md) · [Encrypted LAN](docs/lan-transport.md) · [QR pairing](docs/qr-pairing.md) · [Delta journal](docs/delta-journal.md) · [Architecture](docs/architecture.md) · [Core IPC contract v1 proposal](docs/mesh-ipc-v1.md) · [Maintainer guide](AGENTS.md)

**IPTV, the way it should be. Powerful. No ads. No nonsense.**
