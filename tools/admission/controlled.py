"""Run one FS01 window from a separate clean game checkout using its own meter."""
import argparse
import hashlib
import json
import os
import re
import subprocess
import uuid
from pathlib import Path
import sys
import time

sys.path.insert(0, str(Path.cwd() / "tools"))
import benchmark
from engineering import evidence


def instrument():
    # A detached test source only. Never package the resulting checkout.
    if (not (Path.cwd()/".git").is_file() or benchmark.command("git", "branch", "--show-current")
            or not Path.cwd().name.startswith("jfr-")):
        raise SystemExit("Use a disposable detached jfr-* checkout")
    source = benchmark.BENCH_SOURCE.with_name("BenchTrial.java")
    code = source.read_text()
    for anchor, replacement in [
        ("class BenchTrial {", """class BenchTrial {
    static long warm;
    static jdk.jfr.Recording recording;"""),
        ("if(tick==1) {", """if(tick==1) {
            warm=System.nanoTime();
            try {
                recording=new jdk.jfr.Recording(jdk.jfr.Configuration.getConfiguration("profile"));
            } catch(Exception failure) { throw new IllegalStateException(failure); }"""),
        ("meter=new BenchMeter();", """recording.start();
            System.out.println("FS_WARM "+(System.nanoTime()-warm));
            meter=new BenchMeter();"""),
        ('Lab.require(bodies.size()==n', """recording.stop();
        try { recording.dump(java.nio.file.Path.of("game.jfr")); }
        catch(Exception failure) { throw new IllegalStateException(failure); }
        recording.close();
        Lab.require(bodies.size()==n""")]:
        if code.count(anchor) != 1:
            raise ValueError(anchor)
        code = code.replace(anchor, replacement)
    source.write_text(code)


def verified_pair(file):
    # OperationGuard.checkpoint emits SEALED only for a reusable idle journal.
    # A post-SYNC error can leave complete-looking CLOSED bytes without that seal.
    lines = file.read_bytes().decode("utf-8").splitlines(keepends=True)
    if len(lines) != 3 or any(not line.endswith("\n") for line in lines):
        raise ValueError("Expected one sealed pair in " + file.name)
    intent, close, seal = (line.split() for line in lines)
    if len(intent) != 11 or len(close) != 4 or len(seal) != 5:
        raise ValueError("Malformed journal " + file.name)
    operation = str(uuid.UUID(intent[4]))
    prefix = hashlib.sha256("".join(lines[:2]).encode()).hexdigest()
    if (intent[:2] != ["3", "INTENT"] or intent[2].split("/")[1:2] != [file.stem]
            or close[:2] != ["CLOSED", operation] or close[-1] != "COMPLETED"
            or seal[:2] != ["SEALED", intent[2]] or seal[3:] != [close[2], prefix]):
        raise ValueError("Unexpected journal " + file.name)
    return operation


def journals(expected):
    pairs = {}
    for file in (benchmark.ROOT / "world/data/rebirth_beyond_villagers").glob("*.pending"):
        operation = verified_pair(file)
        if operation in pairs:
            raise ValueError("Duplicate operation " + operation)
        pairs[operation] = hashlib.sha256(file.read_bytes()).hexdigest()
    if len(pairs) != expected:
        raise ValueError("Journal count")
    return pairs


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("n", type=int, choices=(100, 250, 500))
    parser.add_argument("out", type=Path)
    parser.add_argument("--jfr", action="store_true")
    args = parser.parse_args()
    if args.out.exists() or benchmark.command("git", "status", "--porcelain"):
        raise SystemExit("Need a fresh output directory and clean checkout")
    args.out.mkdir(parents=True)
    driver = Path(__file__).resolve()
    with benchmark.lease("controlled-active", exclusive=True) as run:
        if args.jfr:
            instrument()
        before = os.getloadavg()
        start = time.time()
        benchmark.LONG[args.n] = 60
        benchmark.measure(argparse.Namespace(profile="long", modes=["active"], sizes=[args.n],
                                             out=args.out), run["id"])
        data = args.out / "measurements.json"
        host = args.out / "host.json"
        pairs = args.out / "pairs.json"
        pairs.write_text(json.dumps(journals(args.n // 10), sort_keys=True))
        log = benchmark.ROOT / "console.log"
        extra = {}
        if args.jfr:
            extra["warmup_ns"] = int(re.search(r"FS_WARM (\d+)", log.read_text())[1])
            subprocess.run(["jfr", "summary", benchmark.ROOT / "game.jfr"], check=True,
                           stdout=subprocess.DEVNULL)
        host.write_text(json.dumps(dict(**extra, start=start, end=time.time(), before=before,
                                        after=os.getloadavg(), warmup_ticks=120,
                                        driver=hashlib.sha256(driver.read_bytes()).hexdigest())))
        row, = json.loads(data.read_text())
        ok = (row["wall_ns"] >= 60_000_000_000 and row["active"] == args.n
              and row["completed"] == row["goals"] == row["guardIntents"]
              == row["guardResults"] == row["stock"] == args.n // 10 and row["balance"] == 0)
        record = evidence.describe("150b436", evidence.FORGE_INPUTS)
        artifacts = [data, host, pairs, log, *Path("build/libs").glob("*.jar")]
        if args.jfr:
            artifacts.append(benchmark.ROOT / "game.jfr")
        record.update(task_id="FS01", evidence_id=args.out.name, run_id=run["id"],
                      command=f"python3 controlled.py {args.n} {args.out.name}" + (" --jfr" if args.jfr else ""),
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
