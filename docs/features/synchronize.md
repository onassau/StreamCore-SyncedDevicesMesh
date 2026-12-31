# Synchronizing films

<img src="../images/showcase/once.webp" alt="Confirm once, known everywhere. A film page, and two devices that received the film." width="100%">

You sorted out a film once. One press, and your other devices know it too: which film it is, with story, poster and cast.

![Press once at a film, both devices compare, and both know it.](../diagrams/tour/once.svg)

## Before you begin

[Pair your devices](pairing.md) and [connect Mesh with StreamCore](../guide/installation.md#connecting-with-streamcore). Each device needs the same source.

## Synchronizing one film

1. In StreamCore, open the details of a film.
2. Select **Synchronize with devices**.

You are done when every device in the list says **Knowledge applied** or **Already synchronized**. Nothing has to be confirmed on the other side: paired devices trust each other.

## Letting it go by itself

Open **Settings > Add-ons > Synchronization between devices** in StreamCore and switch on **Synchronize automatically**. It is off by default. What StreamCore recognised then goes to your devices in groups, while it is open.

## What the other device does with it

| There | You pressed synchronize | By itself |
| --- | --- | --- |
| Did not know the film yet | Takes it over | Takes it over |
| Recognised another film automatically | Replaces it | Keeps its own |
| Somebody confirmed another film by hand | Keeps it, and says **Attention required** | Keeps it |

What somebody confirmed on a device is never overwritten.

## A device that is away

![The request waits, goes out when the device is back, and is done after its confirmation](../diagrams/tour/away.svg)

What you send waits on your device, for at most 30 days, and goes out as soon as both devices are awake on the same network. It counts as done only when the other device says so.

Would you like a device to receive while StreamCore is closed? Open Mesh there and switch on **Always available**. Android then shows a permanent notification. If a device cannot be reached, Mesh tells you why. [What the messages mean](../guide/troubleshooting.md#reaching-each-other)

A question such as **Watch here?** does not stand in line behind this. [What goes first](../technical/bundle-sync.md#what-goes-first)

## Limits

- Films. The information of series does not travel yet.
- Both devices have the same source, with exactly the same address, and the same film in it.
- Tested with both apps on two emulators. Finding each other on Wi-Fi between physical devices still has to be confirmed. [What is proven](../technical/bundle-sync.md#what-is-proven)

## Related

[Privacy](../guide/privacy.md) · [Sharing film series](share-film-series.md) · [How a film travels](../technical/bundle-sync.md) · [The StreamCore half](https://github.com/onassau/StreamCore/blob/develop/docs/technical/bundle-knowledge-sync.md)
