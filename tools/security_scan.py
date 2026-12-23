#!/usr/bin/env python3
"""Fail-closed StreamCore secret gate. Never print raw matches or scanner output."""
import argparse
import collections
import glob
import gzip
import hashlib
import io
import ipaddress
import json
import os
from pathlib import Path
import re
import secrets
import string
import subprocess
import sys
import tarfile
import tempfile
import urllib.parse
import urllib.request
import zipfile
import zlib

VERSION = "8.30.1"
ARCHIVE_SHA256 = "551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb"
MAX_FILE = 128 * 1024**2
MAX_EXPANDED = 1024**3
MAX_MEMBERS = 50000
MAX_DEPTH = 5
SENSITIVE = re.compile(r"\.(?:p12|pfx|jks|keystore|pem|key|sqlite3?|db|m3u8?|har)$", re.I)
OTHER_ARCHIVE = re.compile(r"\.(?:tar|tgz|gz|bz2|xz|7z|rar|zst)$", re.I)
URL = re.compile(rb'https?://[^\x00-\x20\x7f-\xff"\x27<>\x60\\\[\](){},;]+', re.I)
AUTH_FIELDS = {"username", "password", "api_key", "apikey", "access_token", "token"}
# Explicit dummy credentials from existing example.test fixtures. Never exempt
# all URLs, all test files, or production/real hostnames.
FIXTURE_USERS = {"a+b", "u@mail", "u", "v", "%ZZ", "user"}
FIXTURE_PASSWORDS = {"x&y", "p&+", "p", "pass", "secret"}
FIXTURE_HOSTS = {"example.test", "images.example.test"}
# Historical CatalogIntegrationTest artwork encryption fixture (69bcc52).
# Exact bytes only: never exempt arbitrary tokens, image URLs, paths or hosts.
FIXTURE_ARTWORK_URL = b"https://images.example.test/second.jpg?" + b"token=synthetic"
ASCII = re.compile(rb"[\x20-\x7e]{8,}")
UTF16 = re.compile(rb"(?:[\x20-\x7e]\x00){8,}")


class ScanError(Exception):
    pass


def url_signals(data):
    counts = collections.Counter()
    for match in URL.finditer(data):
        try:
            u = urllib.parse.urlsplit(match.group().decode("ascii"))
            host = u.hostname or ""
            auth = [(k.lower(), v) for k, v in urllib.parse.parse_qsl(u.query, keep_blank_values=True)
                    if k.lower() in AUTH_FIELDS and v]
            user = urllib.parse.unquote(u.username or "")
            password = urllib.parse.unquote(u.password or "")
            path = u.path.split("/")
            parts = [(path[i + 1], path[i + 2]) for i in range(len(path) - 3)
                     if path[i].lower() in {"movie", "series", "live"} and path[i + 1] and path[i + 2] and path[i + 3]]
            # Only known, deliberately synthetic values on our reserved hosts.
            fixture = (host in FIXTURE_HOSTS and (not user or user in FIXTURE_USERS)
                       and (not password or password in FIXTURE_PASSWORDS)
                       and all((k == "username" and v in FIXTURE_USERS)
                               or (k == "password" and v in FIXTURE_PASSWORDS) for k, v in auth)
                       and all(a in FIXTURE_USERS and b in FIXTURE_PASSWORDS for a, b in parts))
            fixture = fixture or match.group() == FIXTURE_ARTWORK_URL
            if not fixture:
                if user and password or auth:
                    counts["credential-url"] += 1
                if parts:
                    counts["provider-path"] += 1
            try:
                address = ipaddress.ip_address(host)
                if ((address.version == 4 and any(address in ipaddress.ip_network(n)
                    for n in ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")))
                    or (address.version == 6 and address in ipaddress.ip_network("fc00::/7"))):
                    counts["private-network-url"] += 1
            except ValueError:
                pass
        except (ValueError, UnicodeError):
            # Malformed credential-looking URLs must not silently evade scrutiny.
            if re.search(rb"(?:[?&](?:username|password|api_?key|access_token|token)=|://[^/]+@)", match.group(), re.I):
                counts["malformed-credential-url"] += 1
    return counts


def install_engine(work):
    url = f"https://github.com/gitleaks/gitleaks/releases/download/v{VERSION}/gitleaks_{VERSION}_linux_x64.tar.gz"
    try:
        # Save only the authenticated archive within the current runner/job.
        # Every invocation verifies its digest again; never trust a cached executable.
        runner = os.environ.get("RUNNER_TEMP")
        cache = Path(runner) / f"streamcore-gitleaks-{VERSION}.tar.gz" if runner else None
        if cache and cache.is_symlink():
            raise ScanError("invalid scanner archive cache")
        if cache and cache.exists():
            if cache.stat().st_size > 64 * 1024**2:
                raise ScanError("engine archive size limit reached")
            data = cache.read_bytes()
        else:
            with urllib.request.urlopen(url, timeout=60) as response:
                data = response.read(64 * 1024**2 + 1)
        if len(data) > 64 * 1024**2 or hashlib.sha256(data).hexdigest() != ARCHIVE_SHA256:
            raise ScanError("engine archive digest mismatch")
        if cache and not cache.exists():
            cache.write_bytes(data)
        with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as archive:
            members = [m for m in archive.getmembers() if m.name in ("gitleaks", "./gitleaks") and m.isfile()]
            if len(members) != 1 or members[0].size > 64 * 1024**2:
                raise ScanError("invalid engine archive")
            binary = work / "gitleaks"
            with archive.extractfile(members[0]) as source:
                binary.write_bytes(source.read())
            binary.chmod(0o700)
        return binary
    except (OSError, tarfile.TarError, ValueError):
        raise ScanError("engine installation failed") from None


def engine_scan(engine, work, mode, target, extra=()):
    config = work / "default.toml"
    config.write_text("[extend]\nuseDefault = true\n")
    ignore = work / ".gitleaksignore"
    ignore.write_text("")
    report = work / "report.json"
    report.unlink(missing_ok=True)
    env = {k: os.environ[k] for k in ("PATH", "HOME", "LANG", "LC_ALL", "TMPDIR") if k in os.environ}
    command = [str(engine), mode, str(target), "--config", str(config),
               "--gitleaks-ignore-path", str(ignore), "--ignore-gitleaks-allow",
               "--redact=100", "--max-decode-depth=2", "--max-archive-depth=2",
               "--report-format=json", "--report-path", str(report), "--exit-code=1", *extra]
    try:
        result = subprocess.run(command, cwd=work, env=env, stdout=subprocess.DEVNULL,
                                stderr=subprocess.DEVNULL, timeout=600)
        findings = json.loads(report.read_text())
        if findings is None:
            findings = []
        if not isinstance(findings, list) or result.returncode not in (0, 1):
            raise ScanError("engine execution/report failed")
        if (result.returncode == 0) != (len(findings) == 0):
            raise ScanError("engine exit/report disagree")
        return len(findings)
    except (OSError, ValueError, subprocess.TimeoutExpired):
        raise ScanError("engine execution/report failed") from None


def engine_self_test(engine, work):
    with tempfile.TemporaryDirectory(dir=work) as folder:
        fixture = Path(folder)
        # Random, non-functional, correctly shaped token, never committed or printed.
        (fixture / "fixture.txt").write_text("token = " + "gh" + "p_" + "".join(secrets.SystemRandom().sample(string.ascii_letters + string.digits, 36)))
        if engine_scan(engine, work, "dir", fixture) < 1:
            raise ScanError("Gitleaks positive control failed")
        (fixture / "fixture.txt").write_text("ordinary synthetic text")
        if engine_scan(engine, work, "dir", fixture):
            raise ScanError("Gitleaks negative control failed")


def custom_history(repo):
    counts = collections.Counter()
    # Scan added lines including intermediate commits, not only the final snapshot.
    cmd = ["git", "-C", str(repo), "log", "HEAD", "--full-history", "--root",
           "--format=", "--no-ext-diff", "--no-renames", "-m", "-p"]
    with subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL) as proc:
        for line in proc.stdout:
            if line.startswith(b"+") and not line.startswith(b"+++"):
                counts.update(url_signals(line[1:]))
        if proc.wait():
            raise ScanError("Git history traversal failed")
    return counts


def scan_source(engine, work, repo):
    try:
        shallow = subprocess.check_output(["git", "-C", str(repo), "rev-parse", "--is-shallow-repository"],
                                          stderr=subprocess.DEVNULL).strip()
        count = int(subprocess.check_output(["git", "-C", str(repo), "rev-list", "--count", "HEAD"],
                                           stderr=subprocess.DEVNULL))
    except (OSError, ValueError, subprocess.CalledProcessError):
        raise ScanError("Git checkout validation failed") from None
    if shallow != b"false" or count < 1:
        raise ScanError("complete Git history required")
    counts = custom_history(repo)
    counts["gitleaks"] = engine_scan(engine, work, "git", repo,
                                     ("--log-opts=--full-history HEAD",))
    return counts, count


def collect_paths(patterns):
    selected = set()
    for pattern in patterns:
        for name in glob.glob(pattern, recursive=True):
            path = Path(name)
            if path.is_symlink() or any(parent.is_symlink() for parent in path.parents):
                raise ScanError("symbolic link in artifact input")
            if path.is_dir():
                for member in path.rglob("*"):
                    if member.is_symlink():
                        raise ScanError("symbolic link in artifact input")
                    if member.is_file():
                        selected.add(member)
            elif path.is_file():
                selected.add(path)
            else:
                raise ScanError("unsupported artifact input")
    return sorted(selected)


def scan_files(engine, work, files):
    counts = collections.Counter()
    total = 0
    members = 0
    with tempfile.TemporaryDirectory(dir=work) as folder:
        inputs = Path(folder)

        def visit(name, data, depth):
            nonlocal total, members
            members += 1
            total += len(data)
            if depth > MAX_DEPTH or members > MAX_MEMBERS or len(data) > MAX_FILE or total > MAX_EXPANDED:
                raise ScanError("artifact inspection limit reached")
            if SENSITIVE.search(name):
                counts["sensitive-file-name"] += 1
            lower_name = name.lower()
            if lower_name.endswith(".gz") or data.startswith(b"\x1f\x8b"):
                # APK dependencies may contain gzip-compressed resources (e.g.
                # OkHttp's public suffix data). Inspect, never skip, their content.
                if (not data.startswith(b"\x1f\x8b") or
                        lower_name.endswith((".apk", ".zip", ".jar", ".aar")) or
                        (OTHER_ARCHIVE.search(name) and not lower_name.endswith(".gz"))):
                    raise ScanError("unsupported or corrupt archive")
                if depth >= MAX_DEPTH or members >= MAX_MEMBERS:
                    raise ScanError("artifact inspection limit reached")
                remaining = min(MAX_FILE, MAX_EXPANDED - total)
                try:
                    with gzip.GzipFile(fileobj=io.BytesIO(data), mode="rb") as compressed:
                        decoded = compressed.read(remaining + 1)
                except (OSError, EOFError, zlib.error):
                    raise ScanError("corrupt gzip archive") from None
                if len(decoded) > remaining:
                    raise ScanError("archive member inspection limit reached")
                child_name = name[:-3] if lower_name.endswith(".gz") else name + ".decoded"
                visit(child_name, decoded, depth + 1)
                return
            if zipfile.is_zipfile(io.BytesIO(data)):
                with zipfile.ZipFile(io.BytesIO(data)) as archive:
                    for member in archive.infolist():
                        if member.is_dir():
                            continue
                        if member.file_size > MAX_FILE or total + member.file_size > MAX_EXPANDED:
                            raise ScanError("archive member inspection limit reached")
                        if member.flag_bits & 1:
                            raise ScanError("encrypted archive member")
                        visit(member.filename, archive.read(member), depth + 1)
                return
            if name.lower().endswith((".apk", ".zip", ".jar", ".aar")) or OTHER_ARCHIVE.search(name):
                raise ScanError("unsupported or corrupt archive")
            counts.update(url_signals(data))
            (inputs / f"{members:06d}.raw.txt").write_bytes(data)
            if b"\0" in data:
                with (inputs / f"{members:06d}.txt").open("wb") as strings:
                    for m in ASCII.finditer(data):
                        strings.write(m.group() + b"\n")
                    for m in UTF16.finditer(data):
                        decoded = m.group().replace(b"\0", b"")
                        counts.update(url_signals(decoded))
                        strings.write(decoded + b"\n")

        for file in files:
            if file.stat().st_size > MAX_FILE:
                raise ScanError("artifact file inspection limit reached")
            visit(file.name, file.read_bytes(), 0)
        if not members:
            raise ScanError("empty artifact")
        counts["gitleaks"] = engine_scan(engine, work, "dir", inputs)
    return counts, members


def summary(scope, counts, inspected):
    result = {"scope": scope, "inspected": inspected, "signals": dict(+counts)}
    print(json.dumps(result, sort_keys=True))
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as out:
            out.write("### Security gate\n\n```json\n" + json.dumps(result, sort_keys=True) + "\n```\n")
    return 1 if any(counts.values()) else 0


def self_test():
    host = b"example" + b".test"
    url = b"https://" + host
    assert not url_signals(url + b"/movie/u/p/42")
    assert not url_signals(url + b"/get.php?username=a%2Bb&password=x%26y")
    assert url_signals(url + b"/get.php?username=u&" + b"pass" + b"word=not-a-known-fixture")["credential-url"]
    assert url_signals(b"https://" + b"provider.invalid" + b"/live/synthetic/credential/1")["provider-path"]
    assert url_signals(b"https://" + b"192.168.1.1")["private-network-url"]
    assert SENSITIVE.search("signing." + "p12")
    # Archive-specific regression tests live in tools/test_security_scan.py;
    # every CI invocation also checks the real Gitleaks engine, above.


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="mode", required=True)
    sub.add_parser("self-test")
    git = sub.add_parser("source")
    git.add_argument("--repo", type=Path, default=Path.cwd())
    artifact = sub.add_parser("artifacts")
    artifact.add_argument("--allow-empty", action="store_true")
    artifact.add_argument("paths", nargs="+")
    args = parser.parse_args()
    os.umask(0o077)
    self_test()
    if args.mode == "self-test":
        print("Security policy fixtures passed")
        return 0
    files = collect_paths(args.paths) if args.mode == "artifacts" else []
    if args.mode == "artifacts" and not files:
        if args.allow_empty:
            print("No artifact files exist; upload must be skipped or empty.")
            return 0
        raise ScanError("required artifact missing")
    with tempfile.TemporaryDirectory(prefix="streamcore-security-") as folder:
        work = Path(folder)
        engine = install_engine(work)
        engine_self_test(engine, work)
        if args.mode == "source":
            counts, inspected = scan_source(engine, work, args.repo.resolve())
        else:
            counts, inspected = scan_files(engine, work, files)
        return summary(args.mode, counts, inspected)


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (ScanError, OSError, RuntimeError, ValueError, zipfile.BadZipFile) as exc:
        # Never disclose archive member names, URLs, exception parameters or raw secrets.
        print("Security gate failed: " + (str(exc) if isinstance(exc, ScanError) else type(exc).__name__),
              file=sys.stderr)
        sys.exit(2)
