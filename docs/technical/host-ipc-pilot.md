# Core host IPC pilot — v0.4.2-alpha

> Historical pilot. STATUS and operation 90 are unchanged for older StreamCore versions. Real knowledge uses [bundle synchronization](bundle-sync.md).

![IPC pilot](../diagrams/host-ipc-pilot.svg)

Core discovers the generic service action and pins the current component and signer set. Explicit setup uses Android callingPackage from startActivityForResult; Mesh independently displays and persists the current host signer set only after confirmation, and allows revocation. Messenger requests verify the current unique UID/package/signer, before reading a strict two-field envelope (version, UUID). Core verifies response UID, signer, component, version and correlation. No network role for Binder.

STATUS reports capability and ready=false for production. Operation 90 is a separate synthetic-only diagnostic delivering at most 16 fixed fixture facts from the verified lab journal, as event ID, locale and fixture value. It is not LOOKUP or production scoped data. No peer key, provider scope, real title, raw URL, or credentials leave Mesh. Core may persist bounded diagnostic receipts; these do NOT ACK or delete journal payloads. Production operations fail closed; actual provider scope and Core transactional application remain blocked by explicit real-source integrity acceptance. No official release claim.

## Setup in one go · v0.8.0

The setup intent may carry `nl.streamcore.extra.APP_LANGUAGE` (`nl` or `en`) and `nl.streamcore.extra.ONBOARDING`. With the second one the extra checkbox is left out: the page still names the calling package and its signer, and access is given only by the button. Android supplies the caller; an extra never can.

## Trust between separately signed apps

StreamCore, MetadataCompanion and Mesh each have their own signing key on purpose. No app expects another one to share its certificate, and there is no signature-level permission between them.

| Check | StreamCore about Mesh | Mesh about StreamCore |
| --- | --- | --- |
| Who decides | The user chooses the add-on; the current signer is stored | The user allows the calling app; the current signer is stored |
| Package and component | Stored component must still exist, exported and enabled | Stored package must still exist |
| Caller | `sendingUid` must belong to exactly that one package | The same |
| Certificate | Complete current signer set must equal the stored one, on every call | The same |
| No match | No answer; StreamCore works without the add-on | No answer; requests stay on the device |

Neither app contains a fixed fingerprint of the other. StreamCore stays unaware of specific add-ons, and an app signed by someone else is refused because its certificate differs from the one the user accepted, whatever its package name is. Updates of the same app keep working because Android and this check both require the same signer.

After moving from a test build to a signed release, or back, the certificate changes. Choose the add-on again in StreamCore and allow access once more.

To check a download yourself, compare the certificate with the [published fingerprint](../release-process.md#signing-identity).

Proof: `MeshHostGrantTest` (unknown, changed, shared-user and wrong callers) and the workflow **Core and Mesh end-to-end**, where all apps have different certificates and both a counterfeit StreamCore and a counterfeit Mesh with the right package name are refused.
