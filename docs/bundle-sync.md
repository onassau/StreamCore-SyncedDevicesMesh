# Bundle synchronization

![The request waits, is sent when the device is back, and is done after its confirmation](diagrams/tour/away.svg)

![Bundle delivery](diagrams/bundle-sync.svg)

StreamCore asks for the synchronization of one bundle with an opaque reference. Mesh delivers it to paired devices and reports the state per device. The local contract, export rules and receive policy are described in the [StreamCore documentation](https://github.com/onassau/StreamCore/blob/develop/docs/bundle-knowledge-sync.md).

## Stored data

`mesh_outbound_v1` holds the reference, device, state, attempt count and times. Nothing else. StreamCore resolves the reference again at every attempt, so changed metadata is never sent from an old copy. The queue keeps 256 references for at most 30 days.

## Session SCB2

1. Mutual TLS 1.3, both transport keys pinned to a paired device.
2. Both sides send a fresh nonce. A key per bundle and direction is derived from both nonces and both device identities.
3. The sender offers provider tokens; the receiver returns the common ones.
4. The sender offers item tokens inside common providers; the receiver returns the ones its StreamCore can access.
5. The sender asks StreamCore to export again and sends signed identities only for unchanged, overlapping items. For a movie the user pushed, the description and artwork follow, at most 400 KB.
6. The receiver checks every signature, signer, scope and duplicate before StreamCore sees anything.
7. The receiving StreamCore commits; its counts are the confirmation.

Then the roles change, so the device that connects also collects what was waiting for it. One session carries at most eight bundles of 64 items. Trust is checked again before each step. A record from another session, bundle or direction does not verify.

## States

`PLANNED`, `WAITING`, `ACTIVE`, `SENT`, `APPLIED`, `SAME`, `NO_MATCH`, `NO_KNOWLEDGE`, `CONFLICT`. `SENT` means delivered to the transport. Only `APPLIED` and `SAME` are success. An interrupted session, a stopped process or an unavailable StreamCore returns the bundle to `WAITING` with a delay from 15 seconds up to two minutes. `FAILED` means that the devices run different session versions; update both.

## When it runs

- While StreamCore or this app is on screen.
- As a scheduled job while something is waiting and a network is available. Android decides the exact moment.
- Continuously with "Always available", which switches on at the first pairing unless you chose otherwise. This shows a permanent notification.

## Finding each other

Routers and Android versions block different things, so a device tries three ways: DNS-SD, one small broadcast inside the subnet (UDP 47811, without a name or identity), and the address where a paired device answered before. Each gives a hint only; the pinned TLS session decides. An IPv6-first answer, a dropped multicast packet or a busy Android resolver no longer hides a device. An idle device announces itself every five minutes and collects what waits for it.

The app shows the last contact per device and the most likely reason when delivery waits: no network, not found, not trusted, different version, or StreamCore not available. A guest network or "client isolation" on the router still separates devices.

Two devices meet only when both are active at the same time. Without the always-available mode, open StreamCore on the receiving device to collect waiting knowledge.

## Authorization

StreamCore is pinned by its current signer and confirmed by the user. Grants from versions before 0.5.0 promised synthetic data only, so they need one new confirmation. Revoking a device ends its session and removes its queue. Device names are stored locally and never sent to another device. The household name is not part of the trust decision: devices that scanned each other at the same moment could keep different names, which blocked every delivery before v0.6.0-alpha.

## What is proven

| Behavior | Proof |
| --- | --- |
| Scope, signatures, replay, revocation, commit confirmation | JVM tests with two protocol endpoints |
| TLS, trust, queue, restart, offline delivery | Device tests with two complete engines and separate keys |
| Both real apps on two isolated devices | StreamCore workflow **Core and Mesh end-to-end** |
| Wi-Fi discovery between physical devices, and NFC touch | **Not proven** |
| Bluetooth discovery | **Not proven**, and not used by bundle synchronization |
| Vendor battery restrictions | **Not proven** |

The end-to-end workflow connects two emulators through a loopback adapter. That adapter is in the debug source set only; the release source set contains the local network adapter only.
