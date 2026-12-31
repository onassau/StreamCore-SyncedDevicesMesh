# Pairing devices

<img src="../images/showcase/pair.webp" alt="Hold them together, done. The pairing page with two trusted devices, and the welcome page." width="100%">

Hold the devices together, or scan the code on the other screen. That is all, and it is needed once.

![Touch or scan, keep each other's key, connected and encrypted](../diagrams/tour/pair.svg)

## Before you begin

Install Mesh on both devices, and put them on the same Wi-Fi. Being there is the approval: nobody can pair with your device from a distance.

## By touch

1. Open Mesh on both devices and select **Devices & pairing**.
2. Unlock both and switch on NFC.
3. Hold them back to back until they vibrate.

You are done when both show the new device. Did it stop halfway? Hold them together again.

## By code

Many tablets have no NFC. Then use the camera of the other device.

1. On one device, select **Show pairing code**.
2. On the other device, select **Scan pairing code** and point the camera at the screen.

One scan pairs both. If the devices cannot reach each other at that moment, the app asks to scan in the other direction too. A code works for ten minutes, and only while it is on screen. No picture is saved.

## Afterwards

- **Always available** switches on with the first pairing, unless you chose otherwise. Android then shows a permanent notification.
- Give a device a name you recognise, with **Name on this device**. That name stays on your device.
- More than two devices? Pair each new one with the others.

## Removing a device

Select **Revoke device** at that device. It counts at once, and what was waiting for it is deleted. Do it on the other device as well if that should forget yours. Holding them together again is a new approval.

A lost phone? Revoke it on every device that is still there.

## Limits

- A test build is a separate app with pairings of its own.
- Automated tests cover the exchange, its limits and an interrupted touch. Real NFC between two physical devices and scanning with a real camera still have to be confirmed.

## Related

[Privacy](../guide/privacy.md) · [Problems with pairing](../guide/troubleshooting.md#pairing) · [Trust and the pairing code](../technical/qr-pairing.md)
