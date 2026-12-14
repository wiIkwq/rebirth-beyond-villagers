"""Validate disposable server output and preserve raw Awakening measurements."""
import csv
from pathlib import Path
from itertools import product

destination = Path("docs/results/010")
destination.mkdir(exist_ok=True, parents=True)
log = Path("run/lab/awake.log").read_text().splitlines()
assert "LAB_RESULT Awakening trials" in log
columns = ("round,mode,agents,tps,cpuCores,heapBytes,gc,vanillaP50ns,vanillaP95ns,vanillaP99ns,"
           "vanillaMaxNs,queueMax,oldestTicks,fastGapTicks,cancels,stale,goapNodes,rapNodes,planningNs,"
           "actions,items,attempts,failures,completed,maxTicks,rapNs,p50ns,p95ns,p99ns,worstNs")
rows = [line[6:] for line in log if line.startswith("AWAKE,")]
tests = list(csv.DictReader([columns] + rows))
expected = set(product((1, 2), ("full", "rpe"), (1, 10, 50, 100))) | {(1, "idle", 0), (2, "idle", 0)}
assert len(tests) == len(expected)
for row in tests:
    assert None not in row and None not in row.values()
    n = int(row["agents"])
    expected.remove((int(row["round"]), row["mode"], n))
    assert int(row["queueMax"]) <= 32
    assert int(row["completed"]) <= int(row["items"]) <= n
    assert int(row["rapNs"]) <= int(row["planningNs"])
    assert int(row["goapNodes"]) + int(row["rapNodes"]) <= int(row["attempts"]) * 512
    assert int(row["p50ns"]) <= int(row["p95ns"]) <= int(row["p99ns"]) <= int(row["worstNs"])
miss = [line for line in log if line.startswith("MISS,")]
assert len(miss) == sum(int(r["agents"]) - int(r["completed"]) for r in tests if r["mode"] == "full")
(destination / "load.csv").write_text("\n".join([columns] + rows) + "\n")
(destination / "unfinished.csv").write_text("kind,roundZeroBased,agents,phase,reason,attempts\n" + "\n".join(miss) + "\n")
soak = Path("run/lab/soak.log").read_text().splitlines()
assert "LAB_RESULT 24 stock cycles" in soak
cycles = [line[5:] for line in soak if line.startswith("SOAK,")]
assert [int(line.split(",")[0]) for line in cycles] == list(range(1, 25))
for row in cycles:
    i, peak, oldest, cells, structures, heap, gc = map(int, row.split(","))
    assert peak <= 1 and cells <= 768 and structures <= 128
(destination / "soak.csv").write_text("cycle,peakJobs,oldestTicks,deltaCells,structures,heapBytes,gc\n" + "\n".join(cycles) + "\n")
print(f"Verified {len(tests)} trials, {len(miss)} unfinished within window, {len(cycles)} refill cycles")
