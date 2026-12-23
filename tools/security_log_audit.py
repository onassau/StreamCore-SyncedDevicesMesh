#!/usr/bin/env python3
"""Read-only, bounded incremental audit of completed GitHub Actions log attempts."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

import security_scan as scan

ID = re.compile(r"[0-9]+-[0-9]+")
REPO = "onassau/StreamCore-SyncedDevicesMesh"


def gh(*args, output=None):
    if output is None:
        p = subprocess.run(["gh", "api", *args], stdout=subprocess.PIPE,
                           stderr=subprocess.DEVNULL, timeout=180)
        if p.returncode:
            raise scan.ScanError("GitHub log inventory unavailable")
        return json.loads(p.stdout)
    with output.open("wb") as stream:
        return subprocess.run(["gh", "api", *args], stdout=stream, stderr=subprocess.DEVNULL,
                              timeout=300).returncode == 0


def load_ids(path):
    if not path.exists():
        return set()
    obj = json.loads(path.read_text())
    ids = obj["attempts"]
    if not isinstance(ids, list) or not all(isinstance(s, str) and ID.fullmatch(s) for s in ids):
        raise scan.ScanError("invalid log audit ledger")
    return set(ids)



def no_executed_steps(run, attempt):
    jobs = gh("--paginate", "--slurp",
              f"repos/{REPO}/actions/runs/{run}/attempts/{attempt}/jobs?per_page=100")
    entries = [job for page in jobs for job in page["jobs"]]
    if entries:
        return all(j["status"] == "completed" and not j.get("steps") for j in entries)
    # A missing log alone is never evidence. Require explicit GitHub metadata
    # proving this exact attempt failed before jobs started.
    metadata = gh(f"repos/{REPO}/actions/runs/{run}/attempts/{attempt}")
    return (metadata.get("run_attempt") == attempt and metadata.get("status") == "completed"
            and metadata.get("conclusion") == "startup_failure")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--previous", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--limit", type=int, default=60)
    args = parser.parse_args()
    if not 1 <= args.limit <= 100:
        raise scan.ScanError("invalid scan batch limit")
    if os.environ.get("GITHUB_REPOSITORY") != REPO:
        raise scan.ScanError("unexpected repository")
    os.umask(0o077)
    scan.self_test()
    baseline = load_ids(Path(__file__).with_name("security-log-baseline.json"))
    known = baseline | load_ids(args.previous)
    # Only use a historical baseline for the exact audited IDs, never a time or
    # run-number threshold. A rerun creates an independently scanned attempt.
    pages = gh("--paginate", "--slurp", f"repos/{REPO}/actions/runs?per_page=100")
    targets = [(f"{r['id']}-{n}", r["id"], n) for page in pages for r in page["workflow_runs"] if r["status"] == "completed"
               for n in range(1, r["run_attempt"] + 1)]
    pending = [(key, run, n) for key, run, n in reversed(targets) if key not in known]
    issues = []
    no_steps = []
    with tempfile.TemporaryDirectory(prefix="streamcore-log-audit-") as folder:
        work = Path(folder)
        # Fetch/install once per batch, not once per log archive.
        if pending:
            engine = scan.install_engine(work)
            scan.engine_self_test(engine, work)
            for key, run, attempt in pending[:args.limit]:
                with tempfile.TemporaryDirectory(dir=work) as temp:
                    archive = Path(temp) / "logs.zip"
                    try:
                        if not gh(f"repos/{REPO}/actions/runs/{run}/attempts/{attempt}/logs", output=archive):
                            if no_executed_steps(run, attempt):
                                known.add(key)
                                no_steps.append(key)
                            else:
                                issues.append({"attempt": key, "status": "download-unavailable"})
                            continue
                        counts, _ = scan.scan_files(engine, work, [archive])
                        if any(counts.values()):
                            issues.append({"attempt": key, "status": "flagged", "signals": dict(+counts)})
                        else:
                            known.add(key)
                    except (scan.ScanError, OSError, ValueError, RuntimeError, subprocess.TimeoutExpired):
                        issues.append({"attempt": key, "status": "scan-incomplete"})
    # Only successful scans are checkpointed. Nothing resembling raw logs or secrets
    # is uploaded. A failed batch has no trusted success ledger.
    args.output.mkdir(parents=True, exist_ok=True)
    (args.output / "ledger.json").write_text(json.dumps({"attempts": sorted(known)}, indent=2) + "\n")
    result = {"inventoried_attempts": len(targets), "covered": sum(k in known for k, _, _ in targets),
              "remaining": sum(k not in known for k, _, _ in targets),
              "no_executed_steps_this_batch": no_steps, "issues": issues}
    (args.output / "summary.json").write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, sort_keys=True))
    return 1 if issues else 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (scan.ScanError, OSError, ValueError, KeyError, TypeError, subprocess.TimeoutExpired):
        print("Log audit failed; no clean result established.", file=sys.stderr)
        sys.exit(2)
