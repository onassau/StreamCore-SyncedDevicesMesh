# Releasing Mesh

Same branch and release flow as [StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/branches.md) and MetadataCompanion.

`feature/*` → PR → `develop` → `release/vX.Y.Z` → sign, test, publish → PR → `main` → PR → `develop`

`main` holds the published version plus reviewed governance changes. `develop` holds the integrated development line. Nothing is published without the owner starting and approving the workflow.

## Every release

1. On `develop`: `versionName` and a higher `versionCode` in `app/build.gradle.kts`, and `docs/releases/v<versionName>.md`. Its first line is the release title: `# StreamCore-SyncedDevicesMesh v<versionName> — <subject>`. A version with a suffix, such as `-alpha`, becomes a pre-release.
2. Create `release/v<versionName>` from verified `develop`, with the history of `main` included. The name must match `versionName` exactly.
3. Wait until **Android CI**, **Core and Mesh end-to-end** and **Ecosystem Integration Gate** are green as push runs on that branch. The [Ecosystem Integration Gate](https://github.com/onassau/StreamCore/blob/develop/docs/ecosystem-gate.md) tests this app together with the versions of the other three that would be published now.
4. Optional: run **Signed preview APK** on the release branch. It delivers the signed APK as an artifact for a test on real devices and publishes nothing.
5. Run **Signed release APK** on the release branch, tick the confirmation, and approve the `mesh-signing` environment after checking branch and commit. The tag and the GitHub release appear only after signing, certificate check, installation test and scans.
6. Merge the release branch into `main` by PR, then bring `main` back into `develop` by PR. Never move the tag.

Both workflows build without secrets, sign in a separate job that does not check out source, install the APK on an Android 10 emulator, and upgrade in place from the previous release when there is one. The scanner digest in both workflows must match `tools/security_scan.py`.

## Signing identity

| What | Where |
| --- | --- |
| Environment `mesh-signing` | Owner approval required; only `release/v*` branches |
| `MESH_SIGNING_KEYSTORE_B64`, `MESH_SIGNING_KEYSTORE_PASSWORD` | Secrets of that environment only |
| `MESH_CERT_SHA256` | Variable of that environment |
| Key | Owner only: PKCS#12, alias `mesh-release`, RSA 3072, valid until 13 May 2054, with a tested encrypted backup |

Certificate SHA-256: `251f61c285a3dee8da33374269d4d5c8ba0e74e29c3d962cdc40b56091758206`

The same public fingerprint stands in both workflows. Signing stops when the environment variable differs from it, when the APK has another signer, or when a secret is missing or the keystore cannot be opened. There is no debug key to fall back to. The decoded key exists only in a temporary folder that is removed on every exit. `tools/test_release_signing.py` proves this in Android CI with throwaway keys, by running the exact step of both workflows.

The key belongs to Mesh only. Never create a replacement: Android refuses updates from another signer. StreamCore and MetadataCompanion have their own keys on purpose; see [trust between the apps](technical/host-ipc-pilot.md).

The files in `.github/rulesets/` describe the protection of `develop`, `release/*`, working branches and tags. GitHub does not apply them by itself; they are imported in Settings → Rules. The existing ruleset `Mesh integration` protects `main`. Since 30 December 2026 the ruleset `Mesh integration and release` protects `main`, `develop` and `release/*` together, and the file does the same.

## Test builds

Every repository has one key for its test builds, apart from the release key. Android CI signs the debug APK with it, so a newer test build installs over an older one and keeps its data.

- The key is the repository secret `TEST_SIGNING_KEYSTORE_B64`. Its certificate is pinned in `tools/test-signing-certificate.txt`, and another key stops the build.
- Without the secret, as in a fork or a Dependabot run, the APK has a temporary signature and the run shows a warning. Such a build does not install over another one.
- The secret is available to every workflow run on a branch of this repository. It must therefore never sign a release, and the release key never signs a test build.
- When the key is lost or leaked, make a new one, replace the secret and the certificate, and remove the installed test app once.
