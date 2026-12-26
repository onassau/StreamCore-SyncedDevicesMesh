<img src="app/src/main/res/drawable-nodpi/mesh_logo.webp" alt="StreamCore Synced Devices Mesh" width="144">

# StreamCore — Synced Devices Mesh

**Reuse gathered metadata across your devices. Orchestrate API calls across devices. Speed up your collection.**

[![Android CI (develop)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml/badge.svg?branch=develop)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml)
![Development version](docs/badges/version.svg)
![Android 10+](docs/badges/android.svg)
![Local-first](docs/badges/privacy.svg)

Optional Android add-on for the [StreamCore IPTV Media Library](https://github.com/onassau/StreamCore). Imagine multiple devices enriching the overlapping part of the same IPTV provider catalog without each device doing the same work. Only a matching configured provider domain and catalogs' locally authorized common items are eligible for future synchronization. Core works independently with no add-ons, some or all. Mesh is designed to reuse signed observations and coordinate work across trusted devices, while Core stays in control of matching and playback. No ads, tracking, mandatory accounts or centralized server.

[**Try the development version v0.8.0 (build 21)**](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess)

## Versions

| App | Signed release | Development version | Test build |
| --- | --- | --- | --- |
| [StreamCore](https://github.com/onassau/StreamCore/tree/develop) | [v0.6.7 (build 86)](https://github.com/onassau/StreamCore/releases/tag/v0.6.7) | **v0.8.0 (build 112)** | [latest from develop](https://github.com/onassau/StreamCore/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |
| [Metadata Companion](https://github.com/onassau/StreamCore-MetadataCompanion/tree/develop) | [v0.1.7-alpha (build 11)](https://github.com/onassau/StreamCore-MetadataCompanion/releases/tag/v0.1.7-alpha) | **v0.7.0-alpha (build 20)** | [latest from develop](https://github.com/onassau/StreamCore-MetadataCompanion/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |
| [Synced Devices Mesh](https://github.com/onassau/StreamCore-SyncedDevicesMesh/tree/develop) | none yet | **v0.8.0 (build 21)** | [latest from develop](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |

A test build is a debug build, not a release. Open the newest successful run and download the APK under **Artifacts**; this needs a GitHub login. Every test build has its own temporary signature, so Android will not install it over the release or over another test build. Removing the installed app also deletes its local data.

![Two devices with StreamCore and Mesh exchange confirmed movies over your own Wi-Fi](docs/diagrams/overview.svg)

<table><tr>
<td align="center"><img src="docs/images/welcome.webp" alt="Welcome step about sharing knowledge" width="200"><br><sub>What it does</sub></td>
<td align="center"><img src="docs/images/pairing.webp" alt="Pairing screen of v0.5.0-alpha" width="200"><br><sub>Pair your devices</sub></td>
<td align="center"><img src="docs/images/sharing.webp" alt="Step that explains what is shared" width="200"><br><sub>What is shared</sub></td>
<td align="center"><img src="docs/images/dashboard.webp" alt="Dashboard with trusted devices" width="200"><br><sub>Dashboard</sub></td>
</tr></table>

Real app screens with fictional devices, in English. The app also has Dutch and a light theme.

## What it does — v0.8.0

**Press synchronize on a movie and your devices have its metadata.** Choose "Synchroniseren met apparaten" in StreamCore. Your paired devices receive the recognition, description and artwork and show them on the same movie in their own catalog. Nothing has to be confirmed first.

- **One action, no extra app.** After the one-time setup you start synchronization from StreamCore and see the result per device there.
- **Works when a device is away.** Requests wait on your device and are delivered when the other one returns.
- **Your choices stay yours.** A match you confirmed yourself on a device is never overwritten.
- **Only what both devices already have.** Same provider and same movie, checked on both sides.
- **Swipe together, live.** Everyone chooses on their own device in StreamCore; a film that everybody wants appears at once. [How it works](docs/live-rooms.md).
- **Private by design.** Encrypted between your own devices on your local network. No provider titles, stream addresses, passwords, profiles or viewing history are sent.
- **Always available, if you want.** An optional background mode receives knowledge while StreamCore is closed.
- **Pair by touch.** Open this app on both devices and hold them back to back. No NFC? Scan one code, once. Revoke a device at any time.
- **Tells you what is wrong.** Shows the last contact per device and why a device is not reached.

![Bundle delivery](docs/diagrams/bundle-sync.svg)

Setup: pair both devices, then open Settings → Add-ons → Synchronisatie tussen apparaten in StreamCore (before v0.6.17: Kennissynchronisatie), choose this add-on and allow access. Requires StreamCore v0.6.19 on both devices; swiping together requires v0.7.4, this version on every device and one new confirmation of access. Tested with two emulators; [Wi-Fi and touch pairing between physical devices still have to be confirmed](docs/bundle-sync.md#what-is-proven). Bluetooth only helps to find a device.

Diagnostics with fictional data (connection, scope, delta and task tests) remain available under "Connection test".

## What's next

| Increment | Planned goal |
| --- | --- |
| 0.6.x | Divide metadata lookups for a large catalog between devices that are online |
| 0.6.x | Tell other devices about a provider refresh, so they update too |
| Later in 0.7.x | Optional user-controlled off-LAN connectivity and store-and-forward |
| 0.8.x | Collective evidence, conflict review and trust-policy improvements |
| 1.0.0 | Production readiness |

## Built so far

In the code with green automated checks. Testing between physical devices is still open.

| Increment | Result |
| --- | --- |
| 0.2.2-alpha | Persistent Delta Journal & Synchronization State |
| 0.2.3-alpha | QR pairing, local trust management |
| 0.3.0-alpha | Encrypted LAN probe, mutually authenticated with pinned paired keys |
| 0.3.1-alpha | Temporary local endpoint discovery + pinned TLS verification |
| 0.3.2-alpha | Synthetic session-scoped provider/item intersection test |
| 0.3.3-alpha | Synthetic durable pair epoch and encrypted signed delta exchange |
| 0.3.4-alpha | Bounded Merkle page reconciliation and durable per-peer receipt checkpoints |
| 0.4.0-alpha | Companion-style onboarding/dashboard and bilateral synthetic task reservation |
| 0.4.1-alpha | Bluetooth LE discovery alongside mDNS/manual |
| 0.4.2-alpha | Authenticated Core IPC and scoped catalog-integrity pilot |
| 0.4.3-alpha | Actual single-item scoped evidence exchange, live Core revalidation |
| 0.5.0-alpha | Movie bundle synchronization from StreamCore, delivery queue and recovery |
| 0.6.0-alpha | Pairing by touch or one scan, descriptions and artwork, more ways to find a device, visible reason when it fails |
| 0.8.0 | Pair with StreamCore during its first start in one step; the whole app in Dutch or English, following StreamCore |
| 0.7.0-alpha | Live rooms: a lasting encrypted connection, used by StreamCore to swipe together |

[Bundle sync](docs/bundle-sync.md) · [Live rooms](docs/live-rooms.md) · [Task reservation](docs/task-reservation.md) · [Onboarding and design](docs/experience.md) · [Cross-platform architecture](docs/platform-architecture.md) · [Incremental reconciliation](docs/delta-reconciliation.md) · [Durable delta exchange](docs/lab-delta-exchange.md) · [Scope negotiation](docs/scope-negotiation.md) · [Local discovery](docs/lan-discovery.md) · [Encrypted LAN](docs/lan-transport.md) · [QR pairing](docs/qr-pairing.md) · [Delta journal](docs/delta-journal.md) · [Architecture](docs/architecture.md) · [Core IPC contract v1 proposal](docs/mesh-ipc-v1.md) · [Branching](docs/branches.md) · [Releasing](docs/release-process.md) · [Maintainer guide](AGENTS.md)

**IPTV, the way it should be. Powerful. No ads. No nonsense.**
