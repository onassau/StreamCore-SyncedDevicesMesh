# Branching

Owner-requested 24 December 2026. Mesh follows the [StreamCore branch strategy](https://github.com/onassau/StreamCore/blob/develop/docs/branches.md), like MetadataCompanion.

## Branch names — confirmed by the owner, 30 December 2026

All four repositories use the same names. The source is [branch names in StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/branches.md#branch-names--confirmed-by-the-owner-30-december-2026).

| Kind of work | Branch name | Example |
| --- | --- | --- |
| New or changed function | `feature/vX.Y.Z-topic` | `feature/v0.9.5-search-suggestions` |
| Bounded correction | `fix/vX.Y.Z-topic` | `fix/v0.9.3-import-message` |
| Documentation, architecture, infrastructure or CI | `chore/topic` | `chore/branch-names` |
| Release candidate | `release/vX.Y.Z` | `release/v0.9.3` |

- `X.Y.Z` is the version the work is meant for, with dots, because each part can have two digits: `v0.6.19` cannot be read as `v0.61.9`. The topic names the feature set, in lowercase with hyphens.
- Branches from before this decision keep their names, such as `feature/v065-catalog-time-machine` without dots.
- A release branch is the one exception: it carries the version only, without a topic. The signing workflow compares its name with `versionName` and stops on anything else.
- An automatically assigned name such as `claude/project-thread-xxxx` is not a name for our branches. A tool or AI session that starts on one makes a branch from `develop` with a name from the table before its first push, and opens the pull request from there.

## Updates of building blocks — owner decision, 30 December 2026

The same in all four repositories; the full text is [in StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/branches.md#updates-of-building-blocks--owner-decision-30-december-2026).

- Dependabot is there for security leaks only. The [dependency graph workflow](../.github/workflows/dependency-graph.yml) tells GitHub which libraries ship in the app.
- Ordinary updates are done by hand, once per version, on one branch such as `chore/v0.9.4-updates`, tested with all four apps.
- GitHub deletes a branch after its merge. `main`, `develop` and `release/*` are protected by a ruleset.

## For your own fork

A fork gets the files, not the switches on GitHub: Actions, rulesets, automatic deletion, security warnings and signing keys. Follow [the list in StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/branches.md#for-your-own-fork), and import the rulesets from `.github/rulesets/` before you turn on automatic deletion.

## Refs

| Ref | Purpose and rule |
| --- | --- |
| `main` | Default branch and release line. Receives reviewed releases and governance changes by PR. No direct feature work. |
| `develop` | Integrated, technically verified development line. Every increment lands here by PR. |
| `feature/vX.Y.Z-topic`, `fix/*`, `chore/*` | One bounded change, started from verified `develop`, PR to `develop`. |
| `release/vX.Y.Z` | Reviewed candidate cut from `develop` with `main` history included; PR to `main` after publication. |

- Merge with a merge commit after `Android CI required gates` is green. Green CI is not physical acceptance and not approval to publish.
- Governance changes made on `main` are brought back into `develop` by PR.
- Never force-push or delete `main`, `develop` or a release branch.

## Transition

Until v0.5.0-alpha (code 16) increments were merged directly into `main`. `develop` was created from that `main` head. No history was rewritten, so `main` contains development builds that were never officially released; the first signed release makes it the published baseline.
