# Synced Devices Mesh maintainer guide

Owner-authorized 23 December 2026. One branch per increment, started from verified `develop` and merged back into `develop` by PR; fixes on the same branch. `main` only receives releases and governance changes, see [branching](docs/branches.md). Integrate approved work when all exact mandatory checks succeed (auto-merge only for explicitly authorized PRs after required protections exist). No repeated GO for routine work in the authorized work package. Official signed publication remains explicitly authorized and independently protected; no debug build as official.

Branch names (confirmed by the owner, 30 December 2026, the same in all four repositories): `feature/vX.Y.Z-topic`, `fix/vX.Y.Z-topic`, `chore/topic`, `release/vX.Y.Z`. Never push work on an automatically assigned name such as `claude/...`; see [branching](docs/branches.md).

Updates of building blocks (owner decision, 30 December 2026): Dependabot for security leaks only, ordinary updates by hand once per version on one `chore/vX.Y.Z-updates` branch. See [updates and forks](docs/branches.md#updates-of-building-blocks--owner-decision-30-december-2026).

Keep all functionality optional, local-first and generic. Core owns catalog eligibility/matching, manual decisions, profile state and actual API task execution; Mesh owns scoped evidence and coordination only. Never share credentials, stream URLs, provider account identifiers, personal viewing history or child data by default. Never log private payloads or include real credentials in tests. No network service before authenticated pairing/revocation, bounded parsing, persistence and device tests. Treat signed peer evidence as an observation, not verified truth. No arbitrary peer quorum, public discovery, or automatic remote-policy override. Preserve scanner, unit/lint and Android integration checks; no force pushes, release-tag mutation or signing changes.

Owner decision (23 December 2026): exact configured provider domain and locally authorized item intersection are mandatory for all provider-derived exchange and task claims. Core remains independent of all add-ons. Unscoped manual packs are synthetic lab data only; no provider catalog data until scope enforcement, encrypted exchange and local integrity checks are implemented. Follow [architecture](docs/technical/architecture.md) and [IPC amendment](docs/technical/mesh-ipc-v1.md).

Owner-confirmed storage rule: Core is sole owner of the catalog, bundle revisions and metadata cache. Mesh persists only bounded pending encrypted deltas, delivery/replay state and trust/task coordination. Delete consumed payload after exact durable Core ACK and discard on retention/revocation. No second IPTV database or indefinitely replicated metadata. See [delta journal](docs/technical/delta-journal.md). The existing lab store is synthetic-only; never use it for production data.

Owner decision: Android-first, not Android-only. Follow [platform-neutral architecture](docs/technical/platform-architecture.md); wire semantics and root identity are portable, Android Keystore, Binder, storage and discovery are adapters. No new platform claim until conformance.

Artifact naming follows Core: APK `StreamCore-SyncedDevicesMesh-v<versionName>-b<versionCode>-debug.apk`, downloaded zip `StreamCore-SyncedDevicesMesh-v<versionName>-b<versionCode>-debug-apk.zip`. Derive the label from the built APK with `tools/apk-version.py --build-label`; never use an unversioned download name.

Owner decision (24 December 2026): paired devices trust each other. Physical presence (NFC touch or scanning the code on the other screen) is the approval; no fingerprint comparison. A user pressing synchronize in Core sends recognition, description and artwork without prior manual confirmation. Provider and item intersection, pinned mutual TLS, signed identities and "no titles, URLs, credentials, profiles or history" stay in force. See [pairing](docs/technical/qr-pairing.md) and [bundle sync](docs/technical/bundle-sync.md). Next, in the owner's order: dividing large batches between devices, then announcing provider refreshes.

## Documentation standard — owner decision, 26 and 31 December 2026

The documentation of all four apps is one book. A reader starts at the README, which sells the app, and follows links to the handbook, which explains it.

**The README on `develop` is a product page** for people who are not technical. The order is the same in every app:

1. Panel, name, one sentence, badges.
2. What the app is, in a few sentences, and its versions: name, version and build of `main` and `develop`, each with a link to the [changelog](CHANGELOG.md).
3. One section per feature: a panel with real screens, a few plain sentences, one drawing that explains the idea ("before → after" or three steps, few words, readable on a phone), a link to the page of the handbook, and where to find it in the app.
4. A table with everything it can do, get started in three steps, the latest release notes, privacy, and the chapters of the handbook.

Not on the README: building, tests, architecture, contracts, AI, names of files or classes.

**A feature belongs to the app that brings it**, also when StreamCore shows it. Screens, panels and pages of what an add-on adds live in the repository of that add-on. StreamCore names each add-on briefly and links to it.

**The handbook in `docs/` follows the writing style of Home Assistant.** [The table of contents](docs/README.md) has five chapters in every app: getting started, everything you can do, settings and help, how it works, building along.

- A page that explains how to do something: what you need before you begin, numbered steps, "You are done when…", limits, related pages. Troubleshooting: the symptom, the cause, the solution.
- Headings in sentence case, labels of the app in **bold** and in the words of the English app, places as **Settings > X > Y**.
- `guide/` for getting started and help, `features/` for one page per feature, `technical/` for how it works, `development/` for building, `history/` for the archive. Every page can be reached from the README. An old design goes to the archive with a note on top; content does not disappear.
- Never overwrite newer documentation without a reason; add to it.

**What stays the same**

- Panels come from `tools/showcase.mjs`, drawings from `tools/explain.py`. Update them when the screen or the behavior changes. Only fictional titles, sources and devices.
- Versions, build numbers and badges come from `docs/versions.json`. StreamCore lists the release and the development version of every app; an add-on lists its own two and only the last signed release of the other apps (owner decision, 27 December 2026). So a new development version is edited in the app itself and in StreamCore, and a signed release in all three repositories. Run `python3 tools/docs-check.py --write` after it. CI fails when a version, badge, link or drawing is missing.
- Which versions work together stands in one place: [the compatibility overview](https://github.com/onassau/StreamCore/blob/develop/docs/compatibility.md) in StreamCore, which defines the IPC contracts (owner decision, 27 December 2026). After a meaningful change, in any app, update it by pull request in StreamCore: a contract or capability, a minimum version, a release or a new add-on. Name build number ranges, and say what was not established. Not every add-on relates to the others or needs an equal version number.
- `main` shows the same README after a release. Never claim a physical test that was not done.
