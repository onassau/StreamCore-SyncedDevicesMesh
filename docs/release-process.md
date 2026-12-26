# Releasing Mesh

Same branch and release flow as [StreamCore](https://github.com/onassau/StreamCore/blob/develop/docs/branches.md) and MetadataCompanion.

`feature/*` → PR → `develop` → `release/vX.Y.Z` → sign, test, publish → PR → `main` → PR → `develop`

`main` holds the published version plus reviewed governance changes. `develop` holds the integrated development line. Nothing is published without the owner starting and approving the workflow.

## Every release

1. On `develop`: `versionName` and a higher `versionCode` in `app/build.gradle.kts`, and `docs/releases/v<versionName>.md`. Its first line is the release title: `# StreamCore-SyncedDevicesMesh v<versionName> — <subject>`. A version with a suffix, such as `-alpha`, becomes a pre-release.
2. Create `release/v<versionName>` from verified `develop`, with the history of `main` included. The name must match `versionName` exactly.
3. Wait until **Android CI** and **Core and Mesh end-to-end** are green as push runs on that branch.
4. Optional: run **Signed preview APK** on the release branch. It delivers the signed APK as an artifact for a test on real devices and publishes nothing.
5. Run **Signed release APK** on the release branch, tick the confirmation, and approve the `mesh-signing` environment after checking branch and commit. The tag and the GitHub release appear only after signing, certificate check, installation test and scans.
6. Merge the release branch into `main` by PR, then bring `main` back into `develop` by PR. Never move the tag.

Both workflows build without secrets, sign in a separate job that does not check out source, install the APK on an Android 10 emulator, and upgrade in place from the previous release when there is one. The scanner digest in both workflows must match `tools/security_scan.py`.

## One-time setup by the owner

| What | Where | Value |
| --- | --- | --- |
| Signing key | Own device, never CI or chat | `tools/create-signing-key.sh` |
| Environment `mesh-signing` | Settings → Environments | Required reviewer: owner. No administrator bypass. Deployment branches: `release/v*` |
| `MESH_SIGNING_KEYSTORE_B64` | Secret **in that environment** | Content of the file with that name |
| `MESH_SIGNING_KEYSTORE_PASSWORD` | Secret **in that environment** | Content of the file with that name |
| `MESH_CERT_SHA256` | Settings → Secrets and variables → Actions → Variables (repository) | Content of the file with that name |
| Rulesets | Settings → Rules → Rulesets → Import a ruleset | The three files in `.github/rulesets/` |

The key belongs to Mesh only; do not reuse the key of StreamCore or MetadataCompanion. Keep two separate backups of the key and its password. Losing the key means no update can be installed over an earlier release. The existing ruleset `Mesh integration` keeps protecting `main`. The files in `.github/rulesets/` are import files; GitHub does not apply them by itself.
