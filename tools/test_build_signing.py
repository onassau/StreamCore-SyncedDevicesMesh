#!/usr/bin/env python3
"""Signs a test build with the fixed test key of this repository, so Android accepts it as an update.

The key is only for test builds. Releases have their own key, in a protected environment.
Without the secret (a fork, Dependabot) the APK keeps its temporary signature and a warning says so.
A wrong or unreadable key stops the build. `--self-test` uses throwaway keys; needs ANDROID_HOME.
"""
import base64
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

SECRET = "TEST_SIGNING_KEYSTORE_B64"
# The secret is the whole keystore. This password only satisfies the PKCS#12 format and protects nothing.
PASSWORD, ALIAS = "streamcore-test", "streamcore-test"
PIN = Path(__file__).resolve().parent / "test-signing-certificate.txt"
SDK = Path(os.environ.get("ANDROID_HOME", ""))
TOOLS = SDK / "build-tools/35.0.0"


def certificate(apk):
    out = subprocess.run([TOOLS / "apksigner", "verify", "--print-certs", apk], check=True, capture_output=True, text=True).stdout
    found = set(re.findall(r"certificate SHA-256 digest: ([0-9a-f]{64})", out))
    if len(found) != 1:
        raise SystemExit("Expected exactly one signer.")
    return found.pop()


def sign(apk, encoded, pinned):
    """True when signed with the fixed key, False when there is no key."""
    if not encoded.strip():
        return False
    if not re.fullmatch(r"[0-9a-f]{64}", pinned):
        raise SystemExit("The pinned test certificate is missing or invalid.")
    try:
        key = base64.b64decode("".join(encoded.split()), validate=True)
    except ValueError:
        raise SystemExit(f"{SECRET} is not base64. Paste the complete text again.")
    with tempfile.TemporaryDirectory() as tmp:
        store, signed = Path(tmp) / "test.p12", Path(tmp) / "signed.apk"
        store.touch(mode=0o600)
        store.write_bytes(key)
        done = subprocess.run([TOOLS / "apksigner", "sign", "--ks", store, "--ks-type", "PKCS12", "--ks-key-alias", ALIAS,
                               "--ks-pass", f"pass:{PASSWORD}", "--out", signed, apk], capture_output=True, text=True)
        if done.returncode:
            raise SystemExit(f"{SECRET} cannot be opened as the test key. Paste the complete text again.")
        if certificate(signed) != pinned:
            raise SystemExit(f"{SECRET} is not the test key of this repository: its certificate differs from {PIN.name}.")
        Path(apk).write_bytes(signed.read_bytes())
    return True


def self_test():
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)

        def build(code):
            (tmp / "AndroidManifest.xml").write_text(
                '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="nl.streamcore.fixture" '
                f'android:versionCode="{code}" android:versionName="9.9.{code}"><uses-sdk android:minSdkVersion="29" '
                'android:targetSdkVersion="35"/><application android:label="fixture"/></manifest>')
            apk = tmp / f"build{code}.apk"
            subprocess.run([TOOLS / "aapt2", "link", "-o", apk, "-I", SDK / "platforms/android-35/android.jar",
                            "--manifest", tmp / "AndroidManifest.xml"], check=True)
            return apk

        def key(name):
            path = tmp / f"{name}.p12"
            common = ["-keystore", path, "-storetype", "PKCS12", "-alias", ALIAS, "-storepass", PASSWORD]
            subprocess.run(["keytool", "-genkeypair", *common, "-keyalg", "EC", "-groupname", "secp256r1", "-validity", "2",
                            "-dname", "CN=Throwaway"], check=True, capture_output=True)
            listing = subprocess.run(["keytool", "-list", "-v", *common], check=True, capture_output=True, text=True).stdout
            pin = re.search(r"SHA256: ([0-9A-F:]{95})", listing).group(1).replace(":", "").lower()
            return base64.b64encode(path.read_bytes()).decode(), pin

        (right, pin), (other, _) = key("right"), key("other")
        first, second = build(1), build(2)
        assert sign(first, right, pin) and sign(second, right[:60] + "\n" + right[60:] + "\n", pin)
        assert certificate(first) == certificate(second) == pin
        assert sign(second, right, pin) and certificate(second) == pin, "An already signed APK gets the fixed signature"
        apk = build(3)
        before = apk.read_bytes()
        assert not sign(apk, "", pin)
        for encoded, wanted in ((other, pin), ("%%%", pin), (right[:400], pin), (right, "")):
            try:
                sign(apk, encoded, wanted)
            except SystemExit as stopped:
                assert right not in str(stopped) and other not in str(stopped)
            else:
                raise AssertionError("A wrong key must stop the build")
        assert apk.read_bytes() == before, "A refused key leaves the APK alone"
    assert re.fullmatch(r"[0-9a-f]{64}\n", PIN.read_text())
    print("PASS test build signing")


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        self_test()
    elif len(sys.argv) == 2:
        pin = PIN.read_text().strip()
        if sign(Path(sys.argv[1]), os.environ.get(SECRET, ""), pin):
            print(f"Signed with the fixed test key, certificate {pin}")
        else:
            print(f"::warning::No {SECRET}: this test build has a temporary signature and does not update an installed one.")
    else:
        raise SystemExit("usage: test_build_signing.py APK | --self-test")
