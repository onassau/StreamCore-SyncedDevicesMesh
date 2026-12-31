# Live rooms

<img src="../images/showcase/swipe.webp" alt="Stop scrolling, start swiping. An invitation to two devices, a film card and the matches." width="100%">

Everyone swipes on their own device, and a match appears everywhere at once.

![Three people like the same film on their own device; that film is the match](../diagrams/tour/swipe.svg)

Since v0.7.0-alpha; signed in v0.8.0.

StreamCore on two or more paired devices can hold a lasting connection, first used for [swiping together](https://github.com/onassau/StreamCore/blob/develop/docs/technical/live-swipe.md). This app carries the frames. It does not know what they mean, does not store them and never logs them.

## Session SCL1

The channel runs over the same mutually pinned TLS 1.3 connection as [bundle synchronization](bundle-sync.md). The device that opened the room connects and sends `SCL1`, version 1 and the room identifier. The other side answers accepted, not allowed or not open. A version before 0.7.0-alpha closes the connection, which is shown as "update needed".

After that both sides send frames of at most 48 KB with their length in front. An empty frame every 4 seconds shows that a device is still there; 12 seconds of silence ends the connection. The newest connection to a device replaces an older one.

- At most one own room and eight channels. At most 64 frames wait per channel; a device that no longer reads is disconnected instead of buffered without limit.
- While a room has a missing device, this app looks for it every 3 seconds for two minutes, and then every 10 seconds. A refused device is left alone for 30 seconds.
- Trust is checked for every frame. Revoking a device ends its channel at once.
- A room ends one minute after StreamCore left the screen of its host.

## Invitation

When StreamCore is not open on the invited device, a notification names the inviting device and opens StreamCore. It rings once per room. The channel and at most 64 frames wait for 2.5 minutes in memory.

## Authorization

Taking part in something live needs the third consent level, with its own explanation in the setup screen. Synchronizing movies keeps working with the earlier confirmation.

## Local contract

| Operation | Fields | Answer |
| --- | --- | --- |
| 115 attach | – | OK; events follow on the same messenger |
| 116 open room | room, targets | OK or NO_DEVICE |
| 117 send | room, peer, data | OK or NO_DEVICE |
| 118 close | room | OK |
| 130 event, from this app | event, room, peer, label, inbound, data or reason | – |

Without the third consent level operations 115–118 answer CONSENT_REQUIRED. Capability name: `live`.

## What is proven

Order, limits, replacement, refusal, waiting invitations and lost trust: `LiveHubTest` over real sockets. Discovery, TLS, reconnect, revocation and consent with two complete engines: `MeshSyncEngineDeviceTest`. Both real apps: StreamCore workflow **Core and Mesh end-to-end** (two emulators, 25 December 2026). Wi-Fi between physical devices and vendor battery restrictions: **not proven**.
