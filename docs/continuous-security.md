# Continuous security

Source/history and artifact scanning use the existing StreamCore checksum-pinned security engine and synthetic fixtures. A read-only scheduled audit scans newly available workflow logs. No real credentials or release signing material in CI; the [test key](release-process.md#test-builds) signs test builds only. The action allowlist below is a documented pin inventory, not an assertion that repository settings already enforce it.

The StreamCore entry is the reusable two-device workflow from the Core repository, pinned to one reviewed commit; update it together with `core_ref` in `core-e2e.yml`.

<!-- actions-allowlist:start -->
```
actions/checkout@11d5960a326750d5838078e36cf38b85af677262
actions/download-artifact@d3f86a106a0bac45b974a628896c90dbdf5c8093
actions/setup-java@cf277c60eb25467037889841efdb72551f06f6c3
actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02
gradle/actions/setup-gradle@ed408507eac070d1f99cc633dbcf757c94c7933a
onassau/streamcore/.github/workflows/ecosystem-gate.yml@d49b4e7b90a48d6f1682de9518558941c02d7453
onassau/streamcore/.github/workflows/knowledge-mesh-e2e.yml@d025c6c9289f946a3e99ae07b1a0fc0b4dbd2c6d
reactivecircus/android-emulator-runner@a421e43855164a8197daf9d8d40fe71c6996bb0d
```
<!-- actions-allowlist:end -->
