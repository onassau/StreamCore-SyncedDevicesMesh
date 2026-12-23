# StreamCore — Synced Devices Mesh

**Reuse gathered metadata across your devices. Orchestrate API calls across devices. Speed up your collection.**

Optional Android add-on for the StreamCore IPTV Media Library. No ads, tracking, mandatory accounts or centralized service. Core remains authoritative and works without the add-on.

## v0.1.0-alpha.1 — identity and local pairing preview

- Signed, content-addressed metadata observations with provenance, freshness and household trust.
- Deterministic local deduplication and conflict detection; explicit local decisions always take precedence.
- Bounded task leases and local-first task selection.
- Android 10+; independent application ID `nl.streamcore.mesh`.
- Persistent Android Keystore identity and app-private trusted-device registry; short-lived signed pairing invitations with explicit full fingerprint comparison, household selection and local revocation.
- To pair, copy an invitation on device A, paste and review it on B, compare the entire fingerprint in person, explicitly join the household and trust A. Then exchange B's new invitation back to A. This is manual trust establishment, not network connectivity.
- **Not yet connected to Core or other devices.** No LAN listener, peer discovery, QR scanning, network permission, background execution or public release yet.

[Architecture and delivery roadmap](docs/architecture.md) · [Maintainer guide](AGENTS.md)

**IPTV, the way it should be. Powerful. No ads. No nonsense.**
