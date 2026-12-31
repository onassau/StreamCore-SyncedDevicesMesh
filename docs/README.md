# Synced Devices Mesh handbook

[What Mesh does, in pictures](../README.md) · [What changed](../CHANGELOG.md) · [Handbook of StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/README.md)

This handbook reads from front to back: first you install Mesh and pair your devices, then you discover what they can do together, then you look up a solution. The last two chapters are for people who want to know how it works inside.

![StreamCore decides, Mesh delivers to your other device, and there is no server in between](diagrams/tour/flow.svg)

## 1. Getting started

| Page | You learn |
| --- | --- |
| [Installing and connecting](guide/installation.md) | Download, connect with StreamCore, settings, test builds |
| [Pairing devices](features/pairing.md) | Holding them together, or scanning a code |

## 2. Everything it adds

| Page | You learn |
| --- | --- |
| [Watching on another device](features/watch-on.md) | Send a film, and continue everywhere |
| [Swiping together](features/swipe-together.md) | Everyone on their own screen |
| [Synchronizing films](features/synchronize.md) | One press, and every device knows the film |
| [Sharing film series](features/share-film-series.md) | One order for everybody |
| [Getting films ready on another device](https://github.com/onassau/StreamCore-OfflineTravelCinema/blob/develop/docs/features/another-device.md) | Together with Offline Travel Cinema |

## 3. Settings and help

| Page | You learn |
| --- | --- |
| [The settings of Mesh](guide/installation.md#settings) | The few switches there are |
| [Privacy](guide/privacy.md) | What your devices tell each other |
| [Troubleshooting](guide/troubleshooting.md) | A symptom, the cause and what to do |
| [Which versions work together](https://github.com/onassau/StreamCore/blob/develop/docs/compatibility.md) | StreamCore and the add-ons, per build |

## 4. How it works

Start with the [architecture](technical/architecture.md).

**What runs today**

| Page | Explains |
| --- | --- |
| [Synchronizing between devices](technical/bundle-sync.md) | The session, what goes first, and what is proven |
| [Live rooms](technical/live-rooms.md) | The lasting connection behind swiping together |
| [The encrypted connection](technical/lan-transport.md) | Two devices on one network |
| [Finding each other](technical/lan-discovery.md) | On your own Wi-Fi |
| [How the overlap is found](technical/scope-negotiation.md) | Only what both devices already have |
| [Trust and the pairing code](technical/qr-pairing.md) | What the code holds |
| [The StreamCore half](https://github.com/onassau/StreamCore/blob/develop/docs/technical/bundle-knowledge-sync.md) | What StreamCore sends and applies |

**Foundations and proposals**

| Page | Explains |
| --- | --- |
| [The connection with StreamCore](technical/host-ipc-pilot.md) | Trust between the two apps |
| [The proposed contract](technical/mesh-ipc-v1.md) | Questions and answers between the apps |
| [The journal](technical/delta-journal.md) | What waits, and for how long |
| [Putting changes together](technical/delta-reconciliation.md) | When two devices know something else |
| [Dividing tasks](technical/task-reservation.md) | A trial, not in use for your catalog |
| [Other platforms](technical/platform-architecture.md) | Android first, not Android only |

## 5. Building along

| Page | Explains |
| --- | --- |
| [Building Mesh](development/building.md) | Tools, tests, pictures and plans |
| [Branches](branches.md) | Names and the way to `develop` and `main` |
| [Releasing](release-process.md) | Signing and test builds |
| [Security checks](continuous-security.md) | What is scanned before anything is published |
| [Archive](history/README.md) | Older designs, kept as a record |

Something wrong or missing on a page? [Tell us](https://github.com/onassau/StreamCore-SyncedDevicesMesh/issues).
