# Continuous security

Source/history and artifact scanning use the existing StreamCore checksum-pinned security engine and synthetic fixtures. A read-only scheduled audit scans newly available workflow logs. No real credentials or signing material in CI. The action allowlist below is a documented pin inventory, not an assertion that repository settings already enforce it.

<!-- actions-allowlist:start -->
```
actions/checkout@11d5960a326750d5838078e36cf38b85af677262
actions/setup-java@cf277c60eb25467037889841efdb72551f06f6c3
actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02
gradle/actions/setup-gradle@ed408507eac070d1f99cc633dbcf757c94c7933a
reactivecircus/android-emulator-runner@a421e43855164a8197daf9d8d40fe71c6996bb0d
```
<!-- actions-allowlist:end -->
