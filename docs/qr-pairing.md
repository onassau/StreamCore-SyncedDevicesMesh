# Pairing devices

<img src="images/showcase/pair.webp" alt="Hold them together, done. The pairing page with two trusted devices, and the welcome page." width="100%">

Touch the devices, or scan the code on the other screen. That is all, and it is needed once.

![Touch or scan, keep each other's key, connected and encrypted](diagrams/tour/pair.svg)

Owner decision, 24 December 2026: being physically together is the approval. Since v0.6.0-alpha nobody compares fingerprints or copies text.

![Pairing by touch or one scan](diagrams/qr-pairing.svg)

## By touch

Open this app on both devices, unlock them and hold them back to back until they vibrate. Both show the new device.

- Each device changes between reading and answering at random short intervals, because Android has no direct phone-to-phone NFC anymore.
- The devices exchange the same signed, ten-minute invitation as before: public identity key, public transport key and household name. No private key or password travels.
- A device answers only while this app is on screen and the device is unlocked. Any other card or phone fails at the first command.
- The reading device trusts the other one only after that one confirmed. An interrupted touch is repaired by touching again.

## By code

Many tablets have no NFC. Show the code on one device and scan it once with the other.

The code holds the invitation, a one-time secret and the local address of the device. The scanner uses these to hand over its own invitation, so one scan pairs both. The address is open only while the code is on screen. Without the secret from the screen nothing is accepted. If the devices cannot reach each other, the app asks to scan in the other direction too.

## Afterwards

- "Always available" switches on with the first pairing, unless you chose otherwise. Android then shows a permanent notification.
- Revoking stays local and immediate. Holding a revoked device against this one again is a new approval.
- A test build is a separate app next to the release, with its own pairings, so pair again there. A newer test build over an older one keeps it.

## What is proven

The exchange, its limits and an interrupted touch are covered by JVM tests; mutual trust and delivery after a touch exchange by a device test with two engines. **Real NFC between two physical devices, camera scanning and the local address step are not proven by automated tests.**

---

The text below describes the first version of the code, kept as a record.

Development v0.2.3-alpha (build 6).

1. On A, show a QR containing the existing self-signed public invitation. It contains household ID, public key and issue time, not credentials or session secret. Code prefix SCM1 selects the invitation format; signed expiry remains ten minutes.
2. On B, explicitly open scan. Camera runtime permission is requested only if needed. No camera on TV or permission denied: use the existing copy/paste invitation. ZXing decodes QR only; CameraX runs the preview and bounded in-memory luminance analysis; no external scanner, captured file, location, microphone or network permission.
3. Review the decoded invitation with the existing signature, household, expiry and local revocation checks. Scan is not acceptance. Compare every fingerprint character in person; explicitly opt into joining another household only for a never-paired local identity. An invitation is not a session secret and is not sufficient authentication of later network traffic.
4. Exchange B's invitation with A; both must approve. Revocation is local, persistent and blocks replay/rejoin by the same identity. On revocation Mesh clears encrypted queued payloads authored by that signer (retaining bounded replay receipts), retries cleanup on next launch, and refuses reads via the existing trust check even if cleanup failed. No automatic regrant.
5. Next transport phase must perform mutually authenticated proof of possession bound to a fresh session and scope negotiation. No automatic public discovery, no distributed revocation or transitive trust in this build.

## Dependencies and verification

Pinned open-source ZXing core 3.5.4 (Apache-2.0) and AndroidX CameraX 1.4.2 (Apache-2.0), no Google Play Services scanner. Camera feature optional; app backup remains disabled. Lifecycle-bound camera is released on close, QR frames processed in memory with resolution bound and latest-frame-only backpressure. Unit tests generate/read synthetic QR, verify expiry, invalid and oversized inputs. Existing device tests cover Keystore membership persistence, bilateral pairing and revocation. Physical QR scan, denied permission, TV without camera, screen rotation/background, and bilateral peer acceptance remain manual device acceptance; CI is not proof of these outcomes.

References: [ZXing releases](https://github.com/zxing/zxing/releases), [CameraX releases](https://developer.android.com/jetpack/androidx/releases/camera), [ImageAnalysis](https://developer.android.com/reference/androidx/camera/core/ImageAnalysis).

Transport amendment (0.3.0 candidate): v2 signed invitations include a separate P-256 transport public key, signed by the stable root. Legacy v1 remains local trust only. Re-exchange/approve v2 invitations to enable TLS; no reset of existing device identity. A changed binding requires a newer signed issue time and explicit consent. Revocation removes the transport binding. See [platform-neutral architecture](platform-architecture.md).
