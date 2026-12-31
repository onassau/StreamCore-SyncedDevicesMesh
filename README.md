<img src="docs/images/showcase/hero.webp" alt="Your devices, one team. Swiping together, the dashboard of Mesh and a film that two devices received." width="100%">

# StreamCore Synced Devices Mesh

**Your devices. One team. No server in between.**

[![Android CI (develop)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml/badge.svg?branch=develop)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml)
[![Core and Mesh end-to-end (develop)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/core-e2e.yml/badge.svg?branch=develop)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/core-e2e.yml)
[![Signed release](docs/badges/release.svg)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/releases/tag/v0.8.1)
[![Development version](docs/badges/development.svg)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/tree/develop)

An optional add-on for [StreamCore](https://github.com/onassau/StreamCore), the IPTV Media Library for Android. It connects your own phones and tablets directly: find a film once and use it everywhere, and choose together with everyone on their own screen.

[**Download the signed release v0.8.1**](https://github.com/onassau/StreamCore-SyncedDevicesMesh/releases/tag/v0.8.1) · [Release notes](docs/releases/v0.8.1.md) · [Architecture](docs/architecture.md)

Android 10 or later. Free and open source. No ads, no tracking, no account. In Dutch and English.

| | |
| --- | --- |
| **Find once, use everywhere** | One press sends the recognition, story and artwork of a film to your other devices |
| **Choose together** | Everybody swipes on their own device; a shared like is a match at once |
| **Pair in a moment** | Hold two devices together or scan one code |
| **Yours only** | Encrypted, on your own Wi-Fi, between devices that you paired |

<img src="docs/images/showcase/once.webp" alt="Find it once, use it everywhere. A film page, and the answer of two devices that received the film." width="100%">

### One press, and every device knows the film

Choose **Synchronize with devices** at a film in StreamCore. Your paired devices show the same poster, story and cast on that film in their own catalog. Nobody has to confirm anything, and you see the result per device. A match that you confirmed yourself on a device is never overwritten.

![One phone knows the film; after synchronizing all of them do.](docs/diagrams/tour/once.svg)

[How a film travels](docs/bundle-sync.md)

<img src="docs/images/showcase/pair.webp" alt="Hold them together, done. The pairing page with two trusted devices, and the welcome page." width="100%">

### Pair by touch

Open Mesh on both devices and hold them back to back. No NFC? Show the code on one device and scan it with the other, once. From then on they recognize each other. You can revoke a device at any time.

![Touch or scan, keep each other's key, connected and encrypted.](docs/diagrams/tour/pair.svg)

[Pairing and trust](docs/qr-pairing.md)

<img src="docs/images/showcase/swipe.webp" alt="Stop scrolling, start swiping. An invitation to two devices, a film card and the matches." width="100%">

### Friday night, everyone on their own screen

StreamCore invites the other devices in the house, and Mesh keeps them connected. The pile holds only films that everybody can play. The moment you all like the same one, every screen shows it.

![Three people like the same film on their own device; that film is the match.](docs/diagrams/tour/swipe.svg)

[Live rooms](docs/live-rooms.md) · [Swiping together in StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/live-swipe.md)

<img src="docs/images/showcase/away.webp" alt="Tablet asleep? It gets it later. One device received the film and another one is still waiting." width="100%">

### A device that is away gets it later

The request waits on your device and goes out when the other one is back. It counts as done only when that device says that it was applied. Do you want to receive while StreamCore is closed? Switch on **Always available**. If a device cannot be reached, Mesh tells you why.

![The request waits, is sent when the device is back, and is done after its confirmation.](docs/diagrams/tour/away.svg)

<img src="docs/images/showcase/first.webp" alt="“Watch here?” comes first. Choosing a device for a film, and the question on that device." width="100%">

### A question does not stand in line

Send a film to the tablet while your devices are still exchanging a whole catalog, and the tablet asks **Watch here?** right away. The rest goes on after it. A device that is switched off holds nobody up either.

![Before, the question waited behind the long synchronization; now it goes first.](docs/diagrams/tour/first.svg)

[Delivery and recovery](docs/bundle-sync.md#what-goes-first)

<img src="docs/images/showcase/privacy.webp" alt="Only what you both already have. The page that explains what is shared, and the trusted devices." width="100%">

### Only what you both already have

Both sides check it: same provider, same film. Then only the recognition, description and artwork are sent. Titles as your provider writes them, stream addresses, passwords, profiles and viewing history never leave the device.

![Shared: recognition, description, artwork. Never: stream addresses, passwords, profiles, viewing history.](docs/diagrams/tour/privacy.svg)

[How the overlap is found](docs/scope-negotiation.md) · [Encryption on your network](docs/lan-transport.md)

<img src="docs/images/showcase/flow.webp" alt="StreamCore decides, Mesh delivers. The add-ons in StreamCore, and the dashboard of Mesh." width="100%">

### StreamCore decides, Mesh delivers

Mesh has no catalog of its own. It keeps the keys, the queue and the connection; StreamCore on each device decides what is applied. There is no server, so there is nothing to sign up for.

![On both devices StreamCore talks to Mesh, and the two Mesh apps talk over Wi-Fi.](docs/diagrams/tour/flow.svg)

[Architecture](docs/architecture.md) · [Connection with StreamCore](docs/host-ipc-pilot.md)

## Get started

<img src="docs/images/showcase/start.webp" alt="Install, pair, never again. The welcome page of Mesh, and the pairing page." width="100%">

Once on every device. After that they find each other.

![Install on every device, pair by touch or code, press synchronize on a film.](docs/diagrams/tour/start.svg)

1. Install [StreamCore](https://github.com/onassau/StreamCore/releases/tag/v0.8.1) and [Mesh](https://github.com/onassau/StreamCore-SyncedDevicesMesh/releases/tag/v0.8.1) on every device, connected to the same Wi-Fi.
2. Open Mesh on both devices and pair them.
3. In StreamCore open Settings → Add-ons → Synchronization between devices, choose this add-on and allow access. The first start of StreamCore can do this for you in one step.
4. Open a film and choose **Synchronize with devices**, or start swiping together under Discover.

## Versions

<!-- versions -->
| App | Signed release | Development version | Test build |
| --- | --- | --- | --- |
| [StreamCore](https://github.com/onassau/StreamCore/tree/develop) | [v0.8.1 (build 113)](https://github.com/onassau/StreamCore/releases/tag/v0.8.1) | [see its develop branch](https://github.com/onassau/StreamCore/tree/develop#versions) | [latest from develop](https://github.com/onassau/StreamCore/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |
| [Metadata Companion](https://github.com/onassau/StreamCore-MetadataCompanion/tree/develop) | [v0.8.1 (build 22)](https://github.com/onassau/StreamCore-MetadataCompanion/releases/tag/v0.8.1) | [see its develop branch](https://github.com/onassau/StreamCore-MetadataCompanion/tree/develop#versions) | [latest from develop](https://github.com/onassau/StreamCore-MetadataCompanion/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |
| [Synced Devices Mesh](https://github.com/onassau/StreamCore-SyncedDevicesMesh/tree/develop) | [v0.8.1 (build 22)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/releases/tag/v0.8.1) | **v0.8.2 (build 24)** | [latest from develop](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |
<!-- /versions -->

![Tested, then signed after approval by the owner, then an update for your installed app.](docs/diagrams/tour/versions.svg)

A test build is a debug build, not a release. Open the newest successful run and download the APK under **Artifacts**; this needs a GitHub login. All test builds have [the same test signature](docs/release-process.md#test-builds), so a newer one installs over an older one and keeps your pairings. It installs as a separate app, **Synced Devices Mesh Test**, next to the release, and starts empty: pair your devices there and choose it in StreamCore under Add-ons. An older test build with a temporary signature has to be removed once. Removing the installed app also deletes its local data.

**Latest signed release: v0.8.1 (build 22), 26 December 2026.** Signing, certificate check, emulator upgrade from v0.8.0 and security scans succeeded. Synchronizing and swiping are tested with two emulators; [Wi-Fi and touch pairing between physical devices still have to be confirmed](docs/bundle-sync.md#what-is-proven). [Release notes](docs/releases/v0.8.1.md) · [All releases](https://github.com/onassau/StreamCore-SyncedDevicesMesh/releases)

Made for StreamCore v0.8.1 on every device; v0.8.0 works too. [Compatibility per build](https://github.com/onassau/StreamCore/blob/develop/docs/compatibility.md)

> The panels show the real apps on a test system, with fictional films and devices; the drawn pictures are illustrations.

## Where Mesh is going — roadmap

![Now: movies, swiping, pairing. Next: tests on real phones, series, sharing without a button. Later: divide lookups, away from home.](docs/diagrams/tour/roadmap.svg)

First tests between physical devices, then series and sharing without the button. After that devices should divide the lookups for a large catalog, tell each other about a provider refresh, and, if you want, reach each other away from home. These are plans, not claims about the released APK. [Roadmap of all apps](https://github.com/onassau/StreamCore/blob/develop/docs/roadmap.md)

<details>
<summary>Built so far, per version</summary>

| Version | Result |
| --- | --- |
| 0.8.2 (development) | A question such as "Watch here?" goes first, also during a long synchronization |
| 0.8.1 | Download of about 3 MB instead of 22 |
| 0.8.0 | First signed release; pairing with StreamCore in one step; Dutch and English |
| 0.7.0-alpha | Live rooms: a lasting encrypted connection, used to swipe together |
| 0.6.0-alpha | Pairing by touch or one scan, descriptions and artwork, visible reason when it fails |
| 0.5.0-alpha | Movie synchronization from StreamCore, delivery queue and recovery |
| 0.4.0–0.4.3-alpha | Guided start and dashboard, Bluetooth LE discovery, connection with StreamCore, first exchange |
| 0.3.0–0.3.4-alpha | Encrypted local connection, discovery, overlap check, signed delta exchange, reconciliation |
| 0.2.2–0.2.3-alpha | Durable journal, QR pairing and local trust |

</details>

## For developers

Independent Android application, package `nl.streamcore.mesh`. JDK 17, Android SDK 35, Gradle 8.9:

```sh
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

[Task reservation](docs/task-reservation.md) · [Onboarding and design](docs/experience.md) · [Cross-platform architecture](docs/platform-architecture.md) · [Reconciliation](docs/delta-reconciliation.md) · [Delta exchange](docs/lab-delta-exchange.md) · [Local discovery](docs/lan-discovery.md) · [Delta journal](docs/delta-journal.md) · [IPC proposal](docs/mesh-ipc-v1.md) · [Branches](docs/branches.md) · [Releasing](docs/release-process.md) · [Security checks](docs/continuous-security.md) · [Maintainer guide](AGENTS.md)

## Help

[Report a problem](https://github.com/onassau/StreamCore-SyncedDevicesMesh/issues) · [StreamCore](https://github.com/onassau/StreamCore) · [Metadata Companion](https://github.com/onassau/StreamCore-MetadataCompanion)

Made by **oNassau**.
