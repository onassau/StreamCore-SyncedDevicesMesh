# Core host IPC pilot — v0.4.2-alpha

> Historical pilot. STATUS and operation 90 are unchanged for older StreamCore versions. Real knowledge uses [bundle synchronization](bundle-sync.md).

![IPC pilot](diagrams/host-ipc-pilot.svg)

Core discovers the generic service action and pins the current component and signer set. Explicit setup uses Android callingPackage from startActivityForResult; Mesh independently displays and persists the current host signer set only after confirmation, and allows revocation. Messenger requests verify the current unique UID/package/signer, before reading a strict two-field envelope (version, UUID). Core verifies response UID, signer, component, version and correlation. No network role for Binder.

STATUS reports capability and ready=false for production. Operation 90 is a separate synthetic-only diagnostic delivering at most 16 fixed fixture facts from the verified lab journal, as event ID, locale and fixture value. It is not LOOKUP or production scoped data. No peer key, provider scope, real title, raw URL, or credentials leave Mesh. Core may persist bounded diagnostic receipts; these do NOT ACK or delete journal payloads. Production operations fail closed; actual provider scope and Core transactional application remain blocked by explicit real-source integrity acceptance. No official release claim.

## Setup in one go · v0.8.0-alpha

The setup intent may carry `nl.streamcore.extra.APP_LANGUAGE` (`nl` or `en`) and `nl.streamcore.extra.ONBOARDING`. With the second one the extra checkbox is left out: the page still names the calling package and its signer, and access is given only by the button. Android supplies the caller; an extra never can.
