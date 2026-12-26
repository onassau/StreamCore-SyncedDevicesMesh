# Synced Devices Mesh maintainer guide

Owner-authorized 23 December 2026. One branch per increment, started from verified `develop` and merged back into `develop` by PR; fixes on the same branch. `main` only receives releases and governance changes, see [branching](docs/branches.md). Integrate approved work when all exact mandatory checks succeed (auto-merge only for explicitly authorized PRs after required protections exist). No repeated GO for routine work in the authorized work package. Official signed publication remains explicitly authorized and independently protected; no debug build as official.

Keep all functionality optional, local-first and generic. Core owns catalog eligibility/matching, manual decisions, profile state and actual API task execution; Mesh owns scoped evidence and coordination only. Never share credentials, stream URLs, provider account identifiers, personal viewing history or child data by default. Never log private payloads or include real credentials in tests. No network service before authenticated pairing/revocation, bounded parsing, persistence and device tests. Treat signed peer evidence as an observation, not verified truth. No arbitrary peer quorum, public discovery, or automatic remote-policy override. Preserve scanner, unit/lint and Android integration checks; no force pushes, release-tag mutation or signing changes.

Owner decision (23 December 2026): exact configured provider domain and locally authorized item intersection are mandatory for all provider-derived exchange and task claims. Core remains independent of all add-ons. Unscoped manual packs are synthetic lab data only; no provider catalog data until scope enforcement, encrypted exchange and local integrity checks are implemented. Follow [architecture](docs/architecture.md) and [IPC amendment](docs/mesh-ipc-v1.md).

Owner-confirmed storage rule: Core is sole owner of the catalog, bundle revisions and metadata cache. Mesh persists only bounded pending encrypted deltas, delivery/replay state and trust/task coordination. Delete consumed payload after exact durable Core ACK and discard on retention/revocation. No second IPTV database or indefinitely replicated metadata. See [delta journal](docs/delta-journal.md). The existing lab store is synthetic-only; never use it for production data.

Owner decision: Android-first, not Android-only. Follow [platform-neutral architecture](docs/platform-architecture.md); wire semantics and root identity are portable, Android Keystore, Binder, storage and discovery are adapters. No new platform claim until conformance.

Artifact naming follows Core: APK `StreamCore-SyncedDevicesMesh-v<versionName>-b<versionCode>-debug.apk`, downloaded zip `StreamCore-SyncedDevicesMesh-v<versionName>-b<versionCode>-debug-apk.zip`. Derive the label from the built APK with `tools/apk-version.py --build-label`; never use an unversioned download name.

Owner decision (24 December 2026): paired devices trust each other. Physical presence (NFC touch or scanning the code on the other screen) is the approval; no fingerprint comparison. A user pressing synchronize in Core sends recognition, description and artwork without prior manual confirmation. Provider and item intersection, pinned mutual TLS, signed identities and "no titles, URLs, credentials, profiles or history" stay in force. See [pairing](docs/qr-pairing.md) and [bundle sync](docs/bundle-sync.md). Next, in the owner's order: dividing large batches between devices, then announcing provider refreshes.

## Documentation standard — owner decision, 26 December 2026

The README on `develop` is the standard for all three apps, at all times:

- Every section: one product panel with real screens, a few plain sentences, and one drawing that explains the idea ("before → after" or three steps, few words, readable on a phone).
- Panels come from `tools/showcase.mjs`, drawings from `tools/explain.py`. Update them when the screen or the behavior changes. Only fictional titles, sources and devices.
- Versions, build numbers and badges come from `docs/versions.json`. After a version change or a release, in any of the three apps, edit that file in all three repositories and run `python3 tools/docs-check.py --write`. CI fails when a version, badge, link or drawing is missing.
- `main` shows the same README after a release. Never claim a physical test that was not done.
