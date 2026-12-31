# Troubleshooting

Look for the symptom. Mesh shows for each device when there was contact last, and the most likely reason when something waits.

## Pairing

### Nothing happens when I hold the devices together

**Cause.** NFC is off, one of the devices has none, or Mesh is not on screen.

**Solution.** Open Mesh on both, unlock both and switch on NFC. Move them slowly over each other: the antenna is in another place on every phone. Or [use the code](../features/pairing.md#by-code).

### "Code invalid or expired."

**Cause.** A code works for ten minutes.

**Solution.** Select **Show pairing code** again and scan the new one.

### Only one of the devices shows the other

**Solution.** Do what the screen asks: scan the code of the other device too, or hold them together once more.

## Reaching each other

### "The other device was not found"

**Cause.** The device is off or asleep, on another network, or the router keeps devices apart, as a guest network does.

**Solution.**

1. Put both on the same Wi-Fi, not the guest network.
2. Open StreamCore or Mesh on the other device.
3. Switch on **Always available** there.
4. Look in your router for "client isolation" or "AP isolation" and switch it off.

### It takes long before the other device answers

**Cause.** StreamCore is closed there, and Android decides when it may work. Some brands hold apps back more than others.

**Solution.** Switch on **Always available** there. If that does not help, allow Mesh to work in the background in the battery settings of Android.

### "A device answers but does not trust this device."

**Solution.** Pair both devices again.

### "The other device has a different version of this app."

**Solution.** Update Mesh on both devices. [Versions](installation.md#all-apps-and-versions)

## Synchronizing

### "No matching stream from the same provider"

**Cause.** The other device does not have this film, or the address of the provider is not written exactly the same there.

**Solution.** Compare the source on both devices, and synchronize the catalog on the other one.

### "Attention required"

**Cause.** Somebody confirmed another title for this film on that device by hand. That choice wins.

**Solution.** Open the film there and choose **Keep my choice** or **Use received knowledge**.

### "This movie has no metadata on this device yet."

**Solution.** Let the [Metadata Companion](https://github.com/onassau/StreamCore-MetadataCompanion/blob/develop/docs/features/film-information.md) look it up first.

## Watching on another device

### The device is not in the list

**Solution.** Check that both have StreamCore from build 140 and are paired. [What you need](../features/watch-on.md#send-a-film)

### Nobody can join a swipe

**Solution.** StreamCore must be open on the other device, or tap the notification of Mesh there. Both need the same source with a web address.

## Reporting a problem

Open an [issue](https://github.com/onassau/StreamCore-SyncedDevicesMesh/issues) with the versions of both apps, both devices, the steps, and what you saw. Leave out the name of your provider.
