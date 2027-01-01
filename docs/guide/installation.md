# Installing and connecting Mesh

<img src="../images/showcase/start.webp" alt="Install, pair, never again. The welcome page of Mesh, and the pairing page." width="100%">

You do this once on every device. After that your devices find each other.

![Install on every device, pair by touch or code, press synchronize on a film.](../diagrams/tour/start.svg)

## Before you begin

- Two or more phones or tablets with Android 10 or later, all with [StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/guide/installation.md).
- The same subscription in StreamCore on each device. Your devices share only what they both already have.
- One Wi-Fi network for all of them. A guest network often keeps devices apart.

## Installing

Do this on each device.

1. Open [Synced Devices Mesh v0.8.2](https://github.com/onassau/StreamCore-SyncedDevicesMesh/releases/tag/v0.8.2) and download the app under **Assets**.
2. Open the file. If Android asks, allow your browser or file manager to install apps.
3. Open Mesh and [pair the device](../features/pairing.md) with the first one.

## Connecting with StreamCore

1. Open StreamCore. The tour of the first start offers the add-on. Later you find it under **Settings > Add-ons > Synchronization between devices**.
2. Choose the add-on, select **Trust**, and confirm the access in Mesh.

You are done when StreamCore says: **Ready. From now on, synchronize from a film.** Mesh does not have to be opened again.

Take the access back in Mesh with **Revoke host access**, or in StreamCore with **Remove connection**.

## Settings

Mesh has few switches of its own.

| Where | What it does | Default |
| --- | --- | --- |
| **Devices & pairing** | Pair, name and revoke devices | |
| **Always available** | Also receive while StreamCore is closed. Android shows a permanent notification | on after the first pairing |
| **Preferences** | **App language**, and light, dark or as the system under **Appearance** | as the device |
| **About & diagnostics** | Tests for the connection, meant for finding a fault | |

In StreamCore:

| Where | What it does | Default |
| --- | --- | --- |
| **Settings > Add-ons > Synchronization between devices** | The connection, **Synchronize automatically**, and **Receive films from my other devices** | not automatic; receiving is on |
| **Settings > Profile and privacy > Profiles** | **Continue watching on my other devices**, per profile | off |
| **Settings > Preferences > Film series** | **Share changes**, per profile | off |

## Test builds

The development version has the newest functions first, and faults too. It is not a release.

- It installs next to the stable app, as **Synced Devices Mesh Test**, and starts empty. Pair your devices there again, and choose it in StreamCore under **Add-ons**.
- Sign in at GitHub, open the newest successful run from the table below, and download the app under **Artifacts**.
- A newer test build installs over an older one and keeps your pairings. A test build from before 28 December 2026 has a temporary signature and has to be removed once.
- Removing an app also deletes what it kept.

![Tested, then signed after approval by the owner, then an update for your installed app.](../diagrams/tour/versions.svg)

## All apps and versions

<!-- versions -->
| App | Signed release | Development version | Test build |
| --- | --- | --- | --- |
| [StreamCore](https://github.com/onassau/StreamCore/tree/develop) | [v0.9.4 (build 178)](https://github.com/onassau/StreamCore/releases/tag/v0.9.4) | [see its develop branch](https://github.com/onassau/StreamCore/tree/develop#readme) | [latest from develop](https://github.com/onassau/StreamCore/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |
| [Metadata Companion](https://github.com/onassau/StreamCore-MetadataCompanion/tree/develop) | [v0.8.7 (build 29)](https://github.com/onassau/StreamCore-MetadataCompanion/releases/tag/v0.8.7) | [see its develop branch](https://github.com/onassau/StreamCore-MetadataCompanion/tree/develop#readme) | [latest from develop](https://github.com/onassau/StreamCore-MetadataCompanion/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |
| [Synced Devices Mesh](https://github.com/onassau/StreamCore-SyncedDevicesMesh/tree/develop) | [v0.8.2 (build 25)](https://github.com/onassau/StreamCore-SyncedDevicesMesh/releases/tag/v0.8.2) | **v0.8.2 (build 25)** | [latest from develop](https://github.com/onassau/StreamCore-SyncedDevicesMesh/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |
| [Offline Travel Cinema](https://github.com/onassau/StreamCore-OfflineTravelCinema/tree/develop) | [v0.1.0 (build 2)](https://github.com/onassau/StreamCore-OfflineTravelCinema/releases/tag/v0.1.0) | [see its develop branch](https://github.com/onassau/StreamCore-OfflineTravelCinema/tree/develop#readme) | [latest from develop](https://github.com/onassau/StreamCore-OfflineTravelCinema/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |
<!-- /versions -->

Made for StreamCore v0.9.3 and later on every device. Versions v0.8.0 and v0.8.1 work too, without watching on another device, continuing everywhere and sharing film series. [Which versions work together](https://github.com/onassau/StreamCore/blob/develop/docs/compatibility.md)

The update from v0.8.1 to v0.8.2 was tested on an emulator, and synchronizing and swiping with two emulators. [What still has to be confirmed on real devices](../technical/bundle-sync.md#what-is-proven)

## Related

[Pairing devices](../features/pairing.md) · [Privacy](privacy.md) · [Troubleshooting](troubleshooting.md)
