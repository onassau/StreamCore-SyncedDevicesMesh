#!/usr/bin/env bash
# Create the permanent Mesh signing key once, on the owner's own device. Never run this in CI or a cloud session.
# Works on Linux, macOS and Termux (pkg install openjdk-17). Writes outside the repository only.
set -euo pipefail
umask 077
out=${1:-"$HOME/streamcore-mesh-signing"}
for tool in keytool openssl base64 git; do command -v "$tool" >/dev/null || { echo "Missing tool: $tool"; exit 1; }; done
[[ ! -e "$out" ]] || { echo "$out already exists. An existing key is never replaced: updates would stop working."; exit 1; }
mkdir -p "$out"
if git -C "$out" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  rmdir "$out"; echo "Choose a folder outside any Git repository."; exit 1
fi
MESH_KEY_PASSWORD=$(openssl rand -hex 24)
export MESH_KEY_PASSWORD
keytool -genkeypair -storetype PKCS12 -keystore "$out/mesh-release.p12" -alias mesh-release \
  -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 10950 \
  -dname "CN=StreamCore Synced Devices Mesh" -storepass:env MESH_KEY_PASSWORD -keypass:env MESH_KEY_PASSWORD 2>/dev/null
keytool -exportcert -keystore "$out/mesh-release.p12" -storetype PKCS12 -alias mesh-release \
  -storepass:env MESH_KEY_PASSWORD -file "$out/certificate.der" 2>/dev/null
openssl dgst -sha256 -r "$out/certificate.der" | cut -d' ' -f1 > "$out/MESH_CERT_SHA256.txt"
rm "$out/certificate.der"
grep -Eq '^[0-9a-f]{64}$' "$out/MESH_CERT_SHA256.txt"
base64 < "$out/mesh-release.p12" | tr -d '\n' > "$out/MESH_SIGNING_KEYSTORE_B64.txt"
printf '%s' "$MESH_KEY_PASSWORD" > "$out/MESH_SIGNING_KEYSTORE_PASSWORD.txt"
unset MESH_KEY_PASSWORD
echo "Created in $out:"
echo "  mesh-release.p12                     the key itself"
echo "  MESH_SIGNING_KEYSTORE_B64.txt        environment secret"
echo "  MESH_SIGNING_KEYSTORE_PASSWORD.txt   environment secret"
echo "  MESH_CERT_SHA256.txt                 public repository variable"
echo "Back up mesh-release.p12 and the password in two separate safe places before the first release."
echo "Without this key no update can ever be installed over an earlier release."
