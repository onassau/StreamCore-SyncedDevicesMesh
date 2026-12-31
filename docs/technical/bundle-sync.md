# Bundle synchronization

<img src="../images/showcase/once.webp" alt="Find it once, use it everywhere. A film page, and the answer of two devices that received the film." width="100%">

You recognised a film on one device. One press, and the others know it too.

![One phone knows the film; after synchronizing all of them do.](../diagrams/tour/once.svg)

![The request waits, is sent when the device is back, and is done after its confirmation](../diagrams/tour/away.svg)

![Bundle delivery](../diagrams/bundle-sync.svg)

StreamCore asks for the synchronization of one bundle with an opaque reference. Mesh delivers it to paired devices and reports the state per device. The local contract, export rules and receive policy are described in the [StreamCore documentation](https://github.com/onassau/StreamCore/blob/develop/docs/technical/bundle-knowledge-sync.md).

## Stored data

`mesh_outbound_v1` holds the reference, device, state, attempt count, times and priority. Nothing else. StreamCore resolves the reference again at every attempt, so changed metadata is never sent from an old copy. The queue keeps 256 references for at most 30 days; when it is full, the least urgent and oldest go first.

## Session SCB2

1. Mutual TLS 1.3, both transport keys pinned to a paired device.
2. Both sides send a fresh nonce. A key per bundle and direction is derived from both nonces and both device identities.
3. The sender offers provider tokens; the receiver returns the common ones.
4. The sender offers item tokens inside common providers; the receiver returns the ones its StreamCore can access.
5. The sender asks StreamCore to export again and sends signed identities only for unchanged, overlapping items. For a movie the user pushed, the description and artwork follow, at most 400 KB.
6. The receiver checks every signature, signer, scope and duplicate before StreamCore sees anything.
7. The receiving StreamCore commits; its counts are the confirmation.

Then the roles change, so the device that connects also collects what was waiting for it. One session carries at most eight bundles of 64 items. Trust is checked again before each step. A record from another session, bundle or direction does not verify.

## What goes first

![Before, the question waited behind the long synchronization; now it goes first](../diagrams/tour/first.svg)

Until v0.8.1 everything left in the order in which it was asked. A question that somebody waits for, such as "Watch here?", stood behind every bundle that was already waiting for that device. Since v0.8.2 (build 23) StreamCore can give a request a priority, and does so from its build 142:

| Priority | Meant for |
| --- | --- |
| 2 | Somebody waits now: a question to another device, and the reply |
| 1 | Somebody pressed a button for one title |
| 0 | The background, such as automatic batches. Also every request of a StreamCore that names no priority |

Mesh does not know what a request is about; it only sees the number. Three things follow from it:

1. **The next turn is for the most urgent one.** A session announces how many bundles come, but chooses each one at its turn.
2. **A session in progress is no obstacle.** For a priority above 0 a second connection to the same device is made, which carries only what is urgent. Two sessions never hold the same bundle. This also goes before an open live room that is still waiting for that device.
3. **Looking for the device is brisk, but not endless.** For two minutes after the request the device is looked for every three seconds instead of every ten to 45. After that the ordinary rhythm applies, so a device that is away does not cost battery. A failed attempt is repeated after 15 seconds; after eight failures the ordinary delay applies.

Every device has its own queue and its own sessions, so a device that is off or does not answer does not hold up the others.

The session between two devices did not change. A device with an older Mesh receives a question just as fast; it only sends its own in the old order.

| Measured on one emulator with two complete engines, 29 December 2026 | v0.8.1 | v0.8.2 |
| --- | --- | --- |
| Nothing else waits | 1.6 s | – |
| Behind 20 bundles that each take the other device a second | 38 s | 1.6–3.8 s |
| A third device has 20 bundles waiting and does not answer | 3.9 s | 1.6–3.8 s |

These times say something about the order, not about your Wi-Fi.

## States

`PLANNED`, `WAITING`, `ACTIVE`, `SENT`, `APPLIED`, `SAME`, `NO_MATCH`, `NO_KNOWLEDGE`, `CONFLICT`. `SENT` means delivered to the transport. Only `APPLIED` and `SAME` are success. An interrupted session, a stopped process or an unavailable StreamCore returns the bundle to `WAITING` with a delay from 15 seconds up to two minutes. When StreamCore asks again while an earlier version is on its way, the result of that one does not count and the new one is still delivered. `FAILED` means that the devices run different session versions; update both.

## When it runs

- While StreamCore or this app is on screen.
- As a scheduled job while something is waiting and a network is available. Android decides the exact moment.
- Continuously with "Always available", which switches on at the first pairing unless you chose otherwise. This shows a permanent notification.

## Finding each other

Routers and Android versions block different things, so a device tries three ways: DNS-SD, one small broadcast inside the subnet (UDP 47811, without a name or identity), and the address where a paired device answered before. Each gives a hint only; the pinned TLS session decides. An IPv6-first answer, a dropped multicast packet or a busy Android resolver no longer hides a device. An idle device announces itself every five minutes and collects what waits for it.

With a dark screen and nothing waiting, a device no longer listens to every announcement in the network (from build 25), because each one wakes the processor. It still answers at its known address, and announces itself at once when it gets another one. When both changed at the same time, they meet at the next announcement.

The app shows the last contact per device and the most likely reason when delivery waits: no network, not found, not trusted, different version, or StreamCore not available. A guest network or "client isolation" on the router still separates devices.

Two devices meet only when both are active at the same time. Without the always-available mode, open StreamCore on the receiving device to collect waiting knowledge.

## Authorization

StreamCore is pinned by its current signer and confirmed by the user. Grants from versions before 0.5.0 promised synthetic data only, so they need one new confirmation. Revoking a device ends its session and removes its queue. Device names are stored locally and never sent to another device. The household name is not part of the trust decision: devices that scanned each other at the same moment could keep different names, which blocked every delivery before v0.6.0-alpha.

## What is proven

| Behavior | Proof |
| --- | --- |
| Scope, signatures, replay, revocation, commit confirmation | JVM tests with two protocol endpoints |
| Order of urgent requests, during sending, receiving and with a silent third device | Device tests with two complete engines |
| TLS, trust, queue, restart, offline delivery | Device tests with two complete engines and separate keys |
| Both real apps on two isolated devices | StreamCore workflow **Core and Mesh end-to-end** |
| Wi-Fi discovery between physical devices, and NFC touch | **Not proven** |
| Bluetooth discovery | **Not proven**, and not used by bundle synchronization |
| Vendor battery restrictions | **Not proven** |

The end-to-end workflow connects two emulators through a loopback adapter. That adapter is in the debug source set only; the release source set contains the local network adapter only.
