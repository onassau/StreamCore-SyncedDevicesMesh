<img src="docs/images/showcase/hero.webp" alt="Your devices, one team. Swiping together, the dashboard of Mesh and a film that two devices received." width="100%">

# StreamCore Synced Devices Mesh

**Your devices. One team. No server in between.**

[![Signed release](docs/badges/release.svg)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/releases/tag/v0.8.1)
[![Development version](docs/badges/development.svg)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/tree/develop)
[![Android CI (develop)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml/badge.svg?branch=develop)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml)
[![Core and Mesh end-to-end (develop)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/core-e2e.yml/badge.svg?branch=develop)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/core-e2e.yml)

An add-on for [StreamCore](https://github.com/onassau/StreamCore/tree/develop#readme). It connects the phones and tablets in your home directly with each other. Start a film here and finish it there, choose a film together with everybody on their own screen, and let every device know what one of them found out. For Android phones and tablets, version 10 or later. Free and open source, in English and Dutch.

<!-- version -->
| | Stable | In development |
| --- | --- | --- |
| Branch | [`main`](https://github.com/onassau/StreamCore-SyncedDevicesMesh/tree/main) | [`develop`](https://github.com/onassau/StreamCore-SyncedDevicesMesh/tree/develop) |
| Version | **v0.8.1** (build 22) | **v0.8.2** (build 24) |
| Get it | [**Download the app**](https://github.com/onassau/StreamCore-SyncedDevicesMesh/releases/tag/v0.8.1) | [Test build](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |
| What’s new | [Changes in v0.8.1](CHANGELOG.md#v081--a-smaller-app-signed-release--build-22) | [Changes in v0.8.2](CHANGELOG.md#v082--a-question-goes-first-development--build-24) |
<!-- /version -->

New here? Go to [Get started](#get-started). Test builds install next to the stable app: [how that works](docs/guide/installation.md#test-builds).

| | |
| --- | --- |
| **Start here, finish there** | Send a film to another device and go on at the same minute |
| **Choose together** | Everybody swipes on their own screen; what you all like is a match |
| **Find once, use everywhere** | One press brings the poster and story of a film to your other devices |
| **Yours only** | Encrypted, on your own Wi-Fi, between devices that you paired |

## What Mesh adds

<img src="docs/images/showcase/watch.webp" alt="Start here, finish there. Choosing a device for a film, and the question on that device." width="100%">

### Start here. Finish there

Battery empty, or a bigger screen at hand? Send the film to the tablet. It asks **Watch here?** once and goes on at the same minute. Nothing ever plays by itself. New in the development version.

![Send the film, the tablet asks, and it goes on where you were.](docs/diagrams/tour/watch.svg)

[Read more about watching on another device](docs/features/watch-on.md) · In StreamCore: the three dots of a film, or in the player

<img src="docs/images/showcase/swipe.webp" alt="Stop scrolling, start swiping. An invitation to two devices, a film card and the matches." width="100%">

### Friday night, everyone on their own screen

Invite the other devices and swipe through the same pile of films at the same time. The pile holds only films that everybody can play. The moment you all like the same one, every screen shows it.

![Three people like the same film on their own device; that film is the match.](docs/diagrams/tour/swipe.svg)

[Read more about swiping together](docs/features/swipe-together.md) · In StreamCore: the compass icon, then **Swipe and choose**

<img src="docs/images/showcase/once.webp" alt="Find it once, use it everywhere. A film page, and the answer of two devices that received the film." width="100%">

### Find it once, use it everywhere

One device knows which film it is, with poster, story and cast. Press **Synchronize with devices**, and your other devices know it too. You see the result per device. What you confirmed yourself on a device is never overwritten.

![One phone knows the film; after synchronizing all of them do.](docs/diagrams/tour/once.svg)

[Read more about synchronizing](docs/features/synchronize.md) · In StreamCore: **Settings > Synchronization > Synchronization between devices**

<img src="docs/images/showcase/share.webp" alt="Your order, everybody's order. The switch for sharing film series, and the question on another device." width="100%">

### Your order, everybody's order

You put the films of a series in your own order, added one and left one out. Share it, and everyone who joins sees and edits the same list. Everybody is asked once and decides for themselves. New in the development version.

![You make an order, the others are asked once, and everyone who joins sees the same list.](docs/diagrams/tour/share.svg)

[Read more about sharing film series](docs/features/share-film-series.md) · In StreamCore: **Settings > Preferences > Film series**

<img src="docs/images/showcase/pair.webp" alt="Hold them together, done. The pairing page with two trusted devices, and the welcome page." width="100%">

### Pair by touch

Hold two devices back to back. No NFC? Scan the code on the other screen. Once is enough, and you can remove a device at any time.

![Touch or scan, keep each other's key, connected and encrypted.](docs/diagrams/tour/pair.svg)

[Read more about pairing](docs/features/pairing.md) · In Mesh: **Devices & pairing**

<img src="docs/images/showcase/away.webp" alt="Tablet asleep? It gets it later. One device received the film and another one is still waiting." width="100%">

### Tablet asleep? It gets it later

What you send waits on your device and goes out when the other one is back. Would you like a device to receive while StreamCore is closed? Switch on **Always available**. If a device cannot be reached, Mesh tells you why.

![The request waits, is sent when the device is back, and is done after its confirmation.](docs/diagrams/tour/away.svg)

[Read more about synchronizing](docs/features/synchronize.md#a-device-that-is-away) · In Mesh: **Always available**

<img src="docs/images/showcase/first.webp" alt="“Watch here?” comes first. Choosing a device for a film, and the question on that device." width="100%">

### A question does not stand in line

Your devices are still exchanging a whole catalog, and you send a film to the tablet. It asks **Watch here?** right away; the rest goes on after it. New in the development version.

![Before, the question waited behind the long synchronization; now it goes first.](docs/diagrams/tour/first.svg)

[Read more about what goes first](docs/technical/bundle-sync.md#what-goes-first)

## Everything it can do

| Feature | Where you switch it on or find it |
| --- | --- |
| [Send a film or episode to another device](docs/features/watch-on.md) | StreamCore: the three dots of a title, or in the player |
| [Continue watching on every device](docs/features/watch-on.md) | StreamCore: **Settings > Profile and privacy > Profiles** |
| [Swipe together, live](docs/features/swipe-together.md) | StreamCore: the compass icon, **Swipe and choose** |
| [Synchronize a film](docs/features/synchronize.md) | StreamCore: the details of a film, **Synchronize with devices** |
| [Synchronize by itself](docs/features/synchronize.md) | StreamCore: **Settings > Synchronization > Synchronization between devices** |
| [Share your film series](docs/features/share-film-series.md) | StreamCore: **Settings > Preferences > Film series** |
| [Pair and remove devices](docs/features/pairing.md) | Mesh: **Devices & pairing** |
| Receive while StreamCore is closed | Mesh: **Always available** |
| English or Dutch, light or dark | Mesh: **Preferences** |

Do you have [Offline Travel Cinema](https://github.com/onassau/StreamCore-OfflineTravelCinema/tree/develop#readme) as well? Then you choose a film on your phone and it gets ready on the tablet.

## Get started

<img src="docs/images/showcase/start.webp" alt="Install, pair, never again. The welcome page of Mesh, and the pairing page." width="100%">

Once on every device. After that they find each other.

![Install on every device, pair by touch or code, press synchronize on a film.](docs/diagrams/tour/start.svg)

1. **Install.** Put [Mesh](https://github.com/onassau/StreamCore-SyncedDevicesMesh/releases/tag/v0.8.1) next to [StreamCore](https://github.com/onassau/StreamCore/releases/tag/v0.8.1) on every device, all on the same Wi-Fi.
2. **Pair.** Open Mesh on two devices and hold them together, or scan the code.
3. **Connect.** StreamCore finds the add-on and asks you once whether to trust it. [Step by step](docs/guide/installation.md)

## Latest release notes

**v0.8.1 (build 22), stable, 26 December 2026**

- The same functions in a download of about 3 MB instead of 22.
- Everything from v0.8.0: synchronize films, pair by touch and swipe together.

**v0.8.2 (build 24), in development**

- "Watch here?" goes first, also during a long synchronization.
- With the development version of StreamCore: watch on another device, continue everywhere and share film series.

Tested automatically with two test devices; [Wi-Fi and touch pairing between real devices still have to be confirmed](docs/technical/bundle-sync.md#what-is-proven). [All changes, version by version](CHANGELOG.md)

## Privacy

<img src="docs/images/showcase/privacy.webp" alt="Only what you both already have. The page that explains what is shared, and the trusted devices." width="100%">

Your devices talk to each other directly and encrypted. No server, no account, no ads, no tracking. Passwords and stream addresses never leave a device. What you watch stays there too, unless you send a film or switch on continuing on every device.

![Shared: recognition, description, artwork. Never: stream addresses, passwords.](docs/diagrams/tour/privacy.svg)

[What your devices tell each other](docs/guide/privacy.md)

## The handbook

| Chapter | For |
| --- | --- |
| [1. Getting started](docs/README.md#1-getting-started) | Installing and pairing |
| [2. Everything it adds](docs/README.md#2-everything-it-adds) | One page per feature |
| [3. Settings and help](docs/README.md#3-settings-and-help) | Privacy, and what to do when something fails |
| [4. How it works](docs/README.md#4-how-it-works) | The technical side, for the curious |
| [5. Building along](docs/README.md#5-building-along) | For developers |

[StreamCore](https://github.com/onassau/StreamCore/tree/develop#readme) · [Metadata Companion](https://github.com/onassau/StreamCore-MetadataCompanion/tree/develop#readme) · [Offline Travel Cinema](https://github.com/onassau/StreamCore-OfflineTravelCinema/tree/develop#readme) · [Which versions work together](https://github.com/onassau/StreamCore/blob/develop/docs/compatibility.md) · [Report a problem](https://github.com/onassau/StreamCore-SyncedDevicesMesh/issues) · [Support the project](https://github.com/onassau/StreamCore/blob/develop/SUPPORT.md)

> The panels show the real apps with invented films and devices; the drawn pictures are illustrations.

Made by **oNassau**.
