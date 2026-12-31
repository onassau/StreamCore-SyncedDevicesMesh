# Swiping together

<img src="../images/showcase/swipe.webp" alt="Stop scrolling, start swiping. An invitation to two devices, a film card and matches." width="100%">

Nobody has to scroll for the others. Everyone swipes on their own device, and what you all like is a match.

![Three people like the same film on their own device; that film is the match.](../diagrams/tour/swipe.svg)

## Before you begin

[Pair the devices](pairing.md) and [connect Mesh with StreamCore](../guide/installation.md#connecting-with-streamcore). Everyone needs the same source. Only one device? Then you take turns on it, without Mesh. [Swiping in StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/features/discover.md)

## Swiping

1. In StreamCore, select the compass icon, then **Swipe and choose**.
2. Under **Who joins in?** you see your paired devices. Choose one or more and select **Invite**.
3. The other device asks whether it wants to swipe together. Select **Join** there. StreamCore must be open; otherwise Mesh shows a notification that opens it.
4. You see who joined and how many titles everybody can play. Select **Start**.
5. Everyone swipes at the same time. Above the pile you see how far the others are.

You are done when a title appears that you all like. It shows on every screen at once. Who refused what stays hidden until everybody is done.

There is nothing else to set up. The gear opens **Settings > Preferences > Swipe**; the choices of the one who invites decide the pile. The age limit of a guest also counts on the guest's own device.

![One room, one host, choices that arrive live](../diagrams/live-swipe.svg)

## Rules

- **One person per device.** People who share a device take turns, as before; that mode is unchanged and needs no add-on.
- **Only common titles.** A title takes part when every device has it, active and visible, from a provider with the same configured address. This is the owner's existing rule for all provider-related exchange.
- **Own choices first.** A swipe is shown and saved on the device before it is sent. Nothing in the pile waits for the network.
- **Everyone decides only for themselves.** The host accepts votes from a guest for that guest only, whatever number the message has.
- **Losing the connection does not stop anyone.** Both sides exchange their complete choices when they meet again. This also works after a restart of either app.
- A device can join until the host presses Start. After that only participants can return.

## Privacy

Choices go directly and encrypted from device to device on the local network. There is no server and no account. The other devices learn: which of the offered codes they share, each participant's choices, and the names that this household gave its devices. Profile names, the watchlist, watch history and titles that are not in common are not sent.

## Limits

- Swiping together is part of the release v0.8.0. It was tested with two emulators and invented titles. Two physical phones on Wi-Fi still have to be confirmed.
- One person per device.

## Related

[Discover and swipe in StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/features/discover.md) · [Live rooms](../technical/live-rooms.md) · [The StreamCore half](https://github.com/onassau/StreamCore/blob/develop/docs/technical/live-swipe.md)
