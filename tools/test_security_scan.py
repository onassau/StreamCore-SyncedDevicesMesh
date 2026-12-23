#!/usr/bin/env python3
"""Local regression tests; CI additionally uses the authentic checksum-pinned engine."""
import io
import gzip
import re
from pathlib import Path
import tempfile
import subprocess
import unittest
from unittest.mock import patch
import zipfile

import security_scan as scan
import security_log_audit as logs


def zip_bytes(name, data):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as archive:
        archive.writestr(name, data)
    return buffer.getvalue()


class SecurityPolicyTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.work = Path(self.temp.name)
        self.addCleanup(self.temp.cleanup)

    def test_policy_fixtures(self):
        scan.self_test()

    def test_documented_actions_allowlist_matches_workflows(self):
        # The repository setting is managed by the owner; test exact documented
        # action paths so updates do not silently drift from workflow references.
        root = Path(__file__).resolve().parents[1]
        doc = (root / "docs/continuous-security.md").read_text()
        block = doc.split("<!-- actions-allowlist:start -->", 1)[1].split(
            "<!-- actions-allowlist:end -->", 1)[0]
        entries = [line.strip().rstrip(",") for line in block.splitlines()
                   if line.strip() and not line.startswith("```")]
        self.assertEqual(len(entries), len(set(entries)))
        uses = set()
        for workflow in sorted((root / ".github/workflows").glob("*.y*ml")):
            for ref in re.findall(r"^\s*(?:-\s*)?uses:\s*([^\s#]+)", workflow.read_text(), re.M):
                self.assertRegex(ref, r"^[^@\s]+@[0-9a-f]{40}$",
                                 f"Unpinned action in {workflow.name}")
                uses.add(ref)
        self.assertTrue(uses, "No workflow actions discovered")
        self.assertSetEqual(set(entries), uses)


    def test_nested_apk_and_secret_name(self):
        path = self.work / "outer.zip"
        path.write_bytes(zip_bytes("nested.apk", zip_bytes("unsafe." + "p12", b"fixture")))
        with patch.object(scan, "engine_scan", return_value=0):
            counts, members = scan.scan_files(None, self.work, [path])
        self.assertEqual(counts["sensitive-file-name"], 1)
        self.assertEqual(members, 3)

    def test_raw_and_utf16_provider_credentials(self):
        path = self.work / "binary.dat"
        value = "https://" + "provider.invalid" + "/live/synthetic/credential/1"
        path.write_bytes(b"\0" + value.encode() + b"\0" + value.encode("utf-16le"))
        with patch.object(scan, "engine_scan", return_value=2):
            counts, _ = scan.scan_files(None, self.work, [path])
        self.assertEqual(counts["provider-path"], 2)
        self.assertEqual(counts["gitleaks"], 2)

    def test_fixture_with_unapproved_credential_not_exempt(self):
        url = b"https://" + b"example.test" + b"/get.php?username=u&" + b"pass" + b"word=not-a-known-fixture"
        self.assertEqual(scan.url_signals(url)["credential-url"], 1)

    def test_historical_artwork_encryption_fixture_is_exact(self):
        root = b"https://" + b"images.example.test"
        query = b"?" + b"token=synthetic"
        self.assertFalse(scan.url_signals(root + b"/second.jpg" + query))
        for candidate in (
            root + b"/other.jpg" + query,
            root + b"/second.jpg?" + b"token=not-synthetic",
            root + b"/second.jpg" + query + b"&" + b"password=extra",
            root + b"/second.jpg" + query + b"#fragment",
            b"https://" + b"example.test" + b"/second.jpg" + query,
            b"https://" + b"provider.invalid" + b"/second.jpg" + query,
            b"http://" + b"images.example.test" + b"/second.jpg" + query,
            b"https://" + b"user:pass@images.example.test" + b"/second.jpg" + query,
        ):
            with self.subTest(candidate_type="non-exact fixture"):
                self.assertEqual(scan.url_signals(candidate)["credential-url"], 1)

    def test_nested_gzip_content_is_scanned(self):
        path = self.work / "candidate.apk"
        value = b"https://" + b"provider.invalid" + b"/live/synthetic/credential/1"
        path.write_bytes(zip_bytes("resource.gz", gzip.compress(value)))
        with patch.object(scan, "engine_scan", return_value=0):
            counts, members = scan.scan_files(None, self.work, [path])
        self.assertEqual(counts["provider-path"], 1)
        self.assertEqual(members, 3)

    def test_gzip_magic_without_extension_is_scanned(self):
        path = self.work / "resource.dat"
        value = b"https://" + b"provider.invalid" + b"/live/synthetic/credential/1"
        path.write_bytes(gzip.compress(value))
        with patch.object(scan, "engine_scan", return_value=0):
            counts, members = scan.scan_files(None, self.work, [path])
        self.assertEqual(counts["provider-path"], 1)
        self.assertEqual(members, 2)

    def test_gzip_fail_closed_for_corruption_and_wrong_type(self):
        for name, data in (("invalid.gz", b"not gzip"),
                           ("truncated.gz", gzip.compress(b"ordinary")[:-3]),
                           ("crc.gz", gzip.compress(b"ordinary")[:-8] + bytes(8)),
                           ("wrong.apk", gzip.compress(b"ordinary")),
                           ("unsupported.tar.gz", gzip.compress(b"ordinary"))):
            path = self.work / name
            path.write_bytes(data)
            with self.subTest(name=name), patch.object(scan, "engine_scan", return_value=0), self.assertRaises(scan.ScanError):
                scan.scan_files(None, self.work, [path])

    def test_gzip_bounded_expansion_and_depth(self):
        path = self.work / "large.gz"
        path.write_bytes(gzip.compress(bytes(512)))
        with patch.object(scan, "MAX_FILE", 256), self.assertRaises(scan.ScanError):
            scan.scan_files(None, self.work, [path])
        with patch.object(scan, "MAX_EXPANDED", 256), self.assertRaises(scan.ScanError):
            scan.scan_files(None, self.work, [path])
        with patch.object(scan, "MAX_DEPTH", 0), self.assertRaises(scan.ScanError):
            scan.scan_files(None, self.work, [path])

    def test_corrupt_apk_fails_closed(self):
        path = self.work / "bad.apk"
        path.write_text("not an APK")
        with self.assertRaises(scan.ScanError):
            scan.scan_files(None, self.work, [path])

    def test_size_limit_fails_closed(self):
        path = self.work / "file.txt"
        path.write_bytes(b"abc")
        with patch.object(scan, "MAX_FILE", 2), self.assertRaises(scan.ScanError):
            scan.scan_files(None, self.work, [path])

    def test_symlink_refused(self):
        target = self.work / "target.txt"
        target.write_text("test")
        alias = self.work / "link.txt"
        alias.symlink_to(target)
        with self.assertRaises(scan.ScanError):
            scan.collect_paths([str(alias)])

    def test_intermediate_git_commit_remains_detectable(self):
        repo = self.work / "repo"
        repo.mkdir()
        def git(*args):
            subprocess.run(["git", "-C", str(repo), *args], check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        git("init")
        git("config", "user.email", "fixture@example.test")
        git("config", "user.name", "Fixture")
        path = repo / "fixture.txt"
        path.write_text("https://" + "provider.invalid" + "/live/synthetic/credential/1")
        git("add", "fixture.txt")
        git("commit", "-m", "synthetic fixture")
        path.write_text("removed")
        git("add", "fixture.txt")
        git("commit", "-m", "delete fixture")
        self.assertEqual(scan.custom_history(repo)["provider-path"], 1)

    def test_no_jobs_requires_confirmed_startup_failure(self):
        with patch.object(logs, "gh", side_effect=[[{"jobs": []}],
                {"run_attempt": 2, "status": "completed", "conclusion": "startup_failure"}]):
            self.assertTrue(logs.no_executed_steps(123, 2))
        with patch.object(logs, "gh", side_effect=[[{"jobs": []}],
                {"run_attempt": 2, "status": "completed", "conclusion": "success"}]):
            self.assertFalse(logs.no_executed_steps(123, 2))
        with patch.object(logs, "gh", return_value=[{"jobs": [{"status": "completed", "steps": [{"name": "build"}]}]}]):
            self.assertFalse(logs.no_executed_steps(123, 2))

    def test_malformed_engine_report_fails_closed(self):
        # A mocked process exit without a matching report is not a pass.
        with patch.object(scan.subprocess, "run") as run:
            run.return_value.returncode = 0
            with self.assertRaises(scan.ScanError):
                scan.engine_scan(Path("/bin/false"), self.work, "dir", self.work)


if __name__ == "__main__":
    unittest.main()
