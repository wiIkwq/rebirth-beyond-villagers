"""Run one FS01 window from a separate clean game checkout using its own meter."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import sys
import time

sys.path.insert(0, str(Path.cwd() / "tools"))
import benchmark
from engineering import evidence


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("n", type=int, choices=(100, 250, 500))
    parser.add_argument("out", type=Path)
    args = parser.parse_args()
    if args.out.exists() or benchmark.command("git", "status", "--porcelain"):
        raise SystemExit("Need a fresh output directory and clean checkout")
    args.out.mkdir(parents=True)
    driver = Path(__file__).resolve()
    with benchmark.lease("controlled-active", exclusive=True) as run:
        before = os.getloadavg()
        start = time.time()
        benchmark.LONG[args.n] = 60
        benchmark.measure(argparse.Namespace(profile="long", modes=["active"], sizes=[args.n],
                                             out=args.out), run["id"])
        data = args.out / "measurements.json"
        host = args.out / "host.json"
        host.write_text(json.dumps(dict(start=start, end=time.time(), before=before,
                                        after=os.getloadavg(), warmup_ticks=120,
                                        driver=hashlib.sha256(driver.read_bytes()).hexdigest())))
        row, = json.loads(data.read_text())
        ok = (row["wall_ns"] >= 60_000_000_000 and row["active"] == args.n
              and row["completed"] == row["goals"] == row["guardIntents"]
              == row["guardResults"] == row["stock"] == args.n // 10 and row["balance"] == 0)
        record = evidence.describe("150b436", evidence.FORGE_INPUTS)
        artifacts = [data, host, benchmark.ROOT / "console.log", *Path("build/libs").glob("*.jar")]
        record.update(task_id="FS01", evidence_id=args.out.name, run_id=run["id"],
                      command=f"python3 controlled.py {args.n} {args.out.name}",
                      environment="BenchTrial active, Forge 47.4.28", location=data.name,
                      limitations="One window. External driver digest in host.json",
                      result="PASS" if ok else "FAIL", artifact_sha256=evidence.artifacts(artifacts))
        receipt = args.out / "record.json"
        receipt.write_text(json.dumps(record, sort_keys=True))
        evidence.verify_receipt(receipt, artifacts)
        if not ok:
            raise RuntimeError("Incomplete physical workload or measurement")


if __name__ == "__main__":
    main()
