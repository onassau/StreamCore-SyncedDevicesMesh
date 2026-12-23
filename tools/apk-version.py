#!/usr/bin/env python3
"""Validate APK artifact versions before using them in filenames. No network."""
import re
import sys
from pathlib import Path

VERSION = re.compile(r"[0-9]+(?:\.[0-9]+){2,5}(?:-[A-Za-z0-9]+(?:[.-][A-Za-z0-9]+)*)?")
def validate(value):
    if len(value) > 80 or not VERSION.fullmatch(value):
        raise ValueError("Invalid APK version name")
    return value

def from_badging(text):
    lines = [line for line in text.splitlines() if line.startswith("package: ")]
    if len(lines) != 1:
        raise ValueError("Expected exactly one package declaration")
    values = re.findall(r" versionName='([^']*)'", lines[0])
    if len(values) != 1:
        raise ValueError("Expected exactly one manifest versionName")
    return validate(values[0])

def build_label_from_badging(text):
    version = from_badging(text)
    line = next(line for line in text.splitlines() if line.startswith("package: "))
    values = re.findall(r" versionCode='([^']*)'", line)
    if len(values) != 1 or not re.fullmatch(r"[1-9][0-9]{0,9}", values[0]):
        raise ValueError("Expected exactly one positive manifest versionCode")
    code = int(values[0])
    if code > 2_100_000_000:
        raise ValueError("Manifest versionCode exceeds Android publishing limit")
    return f"{version}-b{code}"

# New Gradle versions use three numeric components; exact historical exceptions only.
SEMVER_CORE = re.compile(r"(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)(?:-(?:alpha|beta|rc)(?:\.(?:0|[1-9][0-9]*))?)?")
LEGACY_VERSIONS = {"0.5.5.4.1-alpha", "0.5.5.3-titleexp.1"}

def validate_policy(value):
    validate(value)
    if value not in LEGACY_VERSIONS and not SEMVER_CORE.fullmatch(value):
        raise ValueError("New app version must follow the three-component version policy")
    return value

def from_gradle(path):
    values = re.findall(r'\bversionName\s*=\s*"([^"]+)"', Path(path).read_text())
    if len(values) != 1:
        raise ValueError("Expected exactly one literal versionName in " + str(path))
    return validate_policy(values[0])

def self_test():
    for value in ("0.5.6", "0.5.10", "0.1.3-alpha", "1.0.0-rc", "0.5.5.4.1-alpha"):
        assert validate_policy(value) == value
    for value in ("0.5.6.1", "0.5.6.1-alpha", "0.05.6", "0.5.06", "0.5.6-alpha.01"):
        try:
            validate_policy(value)
        except ValueError:
            continue
        raise AssertionError("Non-policy version accepted")
    for value in ("0.4.3", "0.5.5.3-titleexp.1", "0.5.5.4.1-alpha", "0.5.5.5.1-alpha", "0.1.3-alpha"):
        assert from_badging("package: name='nl.streamcore' versionCode='26' versionName='" + value + "'\napplication-label:'Example'") == value
    example = "package: name='nl.streamcore' versionCode='63' versionName='0.6.6'"
    assert build_label_from_badging(example) == "0.6.6-b63"
    assert build_label_from_badging(example.replace("'63'", "'64'")) == "0.6.6-b64"
    for code in ("", "0", "063", "-1", "63/evil", "63" + chr(10), "2100000001", "1' versionCode='2"):
        try:
            build_label_from_badging(example.replace("'63'", "'" + code + "'"))
        except ValueError:
            continue
        raise AssertionError("Invalid build code accepted")
    try:
        build_label_from_badging(example.replace("versionCode='63' ", ""))
    except ValueError:
        pass
    else:
        raise AssertionError("Missing versionCode accepted")
    for value in ("", "0.5", "../0.5.5", "0.5.5/evil", "0.5.5 alpha", "0.5.5-", "0.5.5..1", "0.5.5-alpha\nbad", "0.5.5.1.2.3.4"):
        try:
            validate(value)
        except ValueError:
            continue
        raise AssertionError("Invalid fixture accepted")
    for badging in ("", "application-label:'Example' versionName='0.5.5'", "package: name='x' versionName='0.5.5'\npackage: name='y' versionName='0.5.5'"):
        try:
            from_badging(badging)
        except ValueError:
            continue
        raise AssertionError("Invalid badging fixture accepted")

def main():
    try:
        if sys.argv[1:] == ["--self-test"]:
            self_test()
            print("APK version fixtures passed")
        elif len(sys.argv) > 2 and sys.argv[1] == "--gradle":
            for path in sys.argv[2:]:
                print(path + ": " + from_gradle(path))
        elif sys.argv[1:] == ["--build-label"]:
            print(build_label_from_badging(sys.stdin.read()))
        elif not sys.argv[1:]:
            print(from_badging(sys.stdin.read()))
        else:
            raise ValueError("Usage: apk-version.py [--self-test | --build-label | --gradle PATH ...]")
    except (ValueError, OSError) as exc:
        sys.exit(str(exc))

if __name__ == "__main__":
    main()
