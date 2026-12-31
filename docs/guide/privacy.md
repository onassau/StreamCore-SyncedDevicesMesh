# Privacy

<img src="../images/showcase/privacy.webp" alt="Only what you both already have. The page that explains what is shared, and the trusted devices." width="100%">

Your devices talk directly to each other over your own Wi-Fi. There is no server and no account, and nobody in between.

![Shared: recognition, description, artwork. Never: stream addresses, passwords.](../diagrams/tour/privacy.svg)

## What travels, and when

| When | What your other device gets |
| --- | --- |
| You synchronize a film, or let it go by itself | Which film it is, the description, the ratings and the artwork |
| You send a film | Which title, the episode, where you were, and the name of your device |
| A profile continues on other devices | Which title, where it was, the time, the name of the device, and a code made from the name of the profile. Only for a profile that switched it on |
| You swipe together | Which titles you have in common, everybody's choices, and the names of the devices |
| A profile shares film series | The films and the order, and the name of the device |
| You make a title available on another device | Which title, the episodes, and the trip it belongs to |

## What never travels

- A stream address, an account or a password.
- Films or series themselves. Each device plays from its own subscription.
- The names your provider gives to titles, and titles that only one of the devices has.
- What you watched, unless you send a film or switch on continuing.

## Why only your own devices

- You pair by being there: holding the devices together, or scanning the code on the other screen. The code works for ten minutes.
- Every connection is encrypted, and each device checks the key of the other one.
- Both devices first compare, with codes that change every time, whether they have the same provider and the same film. Only that is exchanged.
- **Revoke** a device in Mesh, and it gets nothing any more. What was waiting for it is deleted.

## What Mesh keeps

The keys, the names you gave your devices, and a list of what still has to be delivered: at most 256 items, for at most 30 days. It has no catalog and no second library. There is no telemetry and no advertising, and the app is left out of Android backups.

## Related

[How the overlap is found](../technical/scope-negotiation.md) · [The encrypted connection](../technical/lan-transport.md) · [What travels when you send a film](../features/watch-on.md#what-travels) · [Privacy of StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/guide/privacy.md)
