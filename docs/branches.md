# Branching

Owner-requested 24 December 2026. Mesh follows the [StreamCore branch strategy](https://github.com/onassau/StreamCore/blob/develop/docs/branches.md), like MetadataCompanion.

| Ref | Purpose and rule |
| --- | --- |
| `main` | Default branch and release line. Receives reviewed releases and governance changes by PR. No direct feature work. |
| `develop` | Integrated, technically verified development line. Every increment lands here by PR. |
| `feature/v000-topic`, `fix/*`, `chore/*` | One bounded change, started from verified `develop`, PR to `develop`. |
| `release/vX.Y.Z` | Reviewed candidate cut from `develop` with `main` history included; PR to `main` after publication. |

- Merge with a merge commit after `Android CI required gates` is green. Green CI is not physical acceptance and not approval to publish.
- Governance changes made on `main` are brought back into `develop` by PR.
- Never force-push or delete `main`, `develop` or a release branch.

## Transition

Until v0.5.0-alpha (code 16) increments were merged directly into `main`. `develop` was created from that `main` head. No history was rewritten, so `main` contains development builds that were never officially released; the first signed release makes it the published baseline.
