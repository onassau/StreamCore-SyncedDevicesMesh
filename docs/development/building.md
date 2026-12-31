# Building Mesh

[Handbook](../README.md) · [Maintainer guide](../../AGENTS.md) · [Security checks](../continuous-security.md)

An Android app of its own, package `nl.streamcore.mesh`.

## Before you begin

- JDK 17
- Android SDK 35
- Gradle 8.9

## Building and testing

```sh
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

GitHub also runs both real apps on two separated devices, in the workflow **Core and Mesh end-to-end**, and all four apps together in the [Ecosystem Integration Gate](https://github.com/onassau/StreamCore/blob/develop/docs/ecosystem-gate.md).

## Pictures and drawings of the documentation

| What | Tool |
| --- | --- |
| Product panels | `node tools/showcase.mjs <fonts> <screens>` |
| Drawings | `python3 tools/explain.py` |
| Screens | [The real apps with the demo](https://github.com/onassau/StreamCore-MetadataCompanion/blob/develop/tools/render/README.md), in the Companion repository |
| Version tables and badges | `python3 tools/docs-check.py --write`, from `docs/versions.json` |

## Where it is going

![Now: movies, swiping, pairing. Next: tests on real phones, series, sharing without a button. Later: divide lookups, away from home.](../diagrams/tour/roadmap.svg)

First tests between physical devices, then the information of series. After that devices should divide the lookups for a large catalog, tell each other about a provider refresh, and, if you want, reach each other away from home. These are plans, not claims about the released app. [Roadmap of all apps](https://github.com/onassau/StreamCore/blob/develop/docs/development/roadmap.md)

What was built per version stands in the [changelog](../../CHANGELOG.md).

## Next

[Branches](../branches.md) · [Releasing](../release-process.md) · [Architecture](../technical/architecture.md)
