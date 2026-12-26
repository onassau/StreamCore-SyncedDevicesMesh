#!/usr/bin/env bash
# Verify candidate identity, and exercise an actual package update without uninstalling.
set -euo pipefail
candidate=${1:?candidate APK required}
expected=${2:?expected SHA-256 required}
previous=${3:-}
tools="${ANDROID_HOME:?ANDROID_HOME required}/build-tools/35.0.0"
[[ "$expected" =~ ^[0-9a-fA-F]{64}$ ]]
cert() {
  local result
  result=$("$tools/apksigner" verify --print-certs "$1")
  local -a digests
  mapfile -t digests < <(printf '%s\n' "$result" | sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p')
  test "${#digests[@]}" -eq 1
  printf '%s\n' "${digests[0],,}"
}
identity() {
  local result line code
  result=$("$tools/aapt" dump badging "$1")
  line=$(printf '%s\n' "$result" | grep '^package: ')
  [[ "$line" == "package: name='nl.streamcore.mesh' "* ]] || return 1
  code=$(printf '%s\n' "$line" | sed -n "s/.* versionCode='\([0-9]*\)'.*/\1/p")
  [[ "$code" =~ ^[0-9]+$ ]] || return 1
  printf '%s\n' "$code"
}
launch() {
  local result
  result=$(adb shell am start -W -n nl.streamcore.mesh/.MeshActivity)
  printf '%s\n' "$result"
  grep -q 'Status: ok' <<< "$result"
  sleep 2
  adb shell pidof nl.streamcore.mesh | grep -Eq '[0-9]+'
}
uid() { adb shell pm list packages -U nl.streamcore.mesh | tr -d '\r' | grep -E '^package:nl\.streamcore\.mesh uid:[0-9]+$'; }
new_cert=$(cert "$candidate")
new_code=$(identity "$candidate")
test "$new_cert" = "${expected,,}"
if [[ -n "$previous" && -f "$previous" ]]; then
  old_cert=$(cert "$previous")
  old_code=$(identity "$previous")
  test "$old_cert" = "$new_cert"
  (( new_code > old_code )) || { echo "versionCode must increase between signed previews."; exit 1; }
  adb install "$previous"
  launch
  before=$(uid)
  adb install -r "$candidate"
  launch
  after=$(uid)
  test "$before" = "$after"
  echo "Upgrade smoke test passed: same app identity, signer and Android UID; no uninstall."
  echo "Preservation of paired devices and the StreamCore permission still requires UAT."
else
  adb install "$candidate"
  launch
  echo "Initial signed preview installed and launched. No prior signed preview to upgrade."
fi
