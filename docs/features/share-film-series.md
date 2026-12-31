# Sharing film series

<img src="../images/showcase/share.webp" alt="Your order, everybody's order. Sharing the changes of a film series, and the question on another device." width="100%">

You put the films of a series in your own order, added one and left one out. Share it, and the others see and edit the same list.

![Change a series, share it, and everyone who joins sees the same list.](../diagrams/tour/share.svg)

## Before you begin

- [Paired devices](pairing.md) with the same source, and StreamCore from its development version on each.
- Film series come from the [Metadata Companion](https://github.com/onassau/StreamCore-MetadataCompanion/blob/develop/docs/features/film-series.md). There you also read how to add, leave out and order films.
- Between profiles on one device it works without Mesh.

## Sharing

1. In StreamCore, open **Settings > Preferences > Film series**.
2. Switch on **Share changes**. It counts for all series at once, for your profile.
3. On the other device, the collection asks once: **Changed on Tablet**. Select **Accept** or **Not now**.

You are done when both devices show the same films in **My order**. Nothing changes for anyone without a tap.

## Who decides

| Situation | What happens |
| --- | --- |
| Two people change the same series | The newest change counts, for the whole series |
| You already had changes yourself | They go along. Was the series shared before you joined, then the shared version counts |
| Somebody puts the original films back | Counts for everyone who shares |
| You switch it off | You keep what you see now. The others go on |

Which order is on the screen stays everybody's own choice.

## Limits

- A device that is away gets the newest state later, when StreamCore is open on both.
- A series arrives through one of its films that both devices know from the same source. Without such a film it waits.
- Films travel as a number with title and year. No address, account, profile name or viewing history goes along; the name of the device does.
- Not tested between physical devices yet.

## Related

[Film series and collections](https://github.com/onassau/StreamCore-MetadataCompanion/blob/develop/docs/features/film-series.md) · [Synchronizing films](synchronize.md) · [Privacy](../guide/privacy.md)
