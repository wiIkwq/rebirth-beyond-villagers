"""CL-01/09/10/12. Recompute first use, frozen transfer and paired ablation from raw logs."""
import csv
from pathlib import Path
from statistics import mean, median
import sys


def report(path):
    lines = path.read_text().splitlines()
    rows = list(csv.DictReader(s for s in lines if s.startswith("CL,")))
    assert len(rows) == 66, f"{path}: {len(rows)} rows, incomplete"
    print(path.name)
    balances = [line.split(",") for line in lines if line.startswith("CL_BALANCE,")]
    if balances:
        assert len(balances) == len(rows)
        for (_, group, task, bag, gained, loose, solid), row in zip(balances, rows):
            assert (group, task, bag) == (row["group"], row["task"], row["stock"])
            assert bag == gained and sum(map(int, (bag, loose, solid))) == (1 if 0 <= int(task) < 4 else 2)
        print("conserved", len(balances), "whole pairs", sum(b[3] == "2" for b in balances))

    def done(r):
        return r["phase"] == "COMPLETED" and int(r["stock"]) >= 1

    def duration(r):
        return int(r["time"]) if done(r) else 200

    def errors(group):
        for row in group:
            for step in row["steps"].split("|"):
                if step.endswith(":true"):
                    action, state, prediction, actual, _ = step.split(":")
                    assert action == "MOVE_TO" and state == "COMPLETED"
                    yield abs(int(prediction) - int(actual))

    results = {}
    first = {}
    for name in "ABCDEF":
        group = sorted((r for r in rows if r["group"] == name), key=lambda r: int(r["task"]))
        assert [int(r["task"]) for r in group] == list(range(-1, 12 if name != "F" else 0))
        start = group[0]
        first[name] = duration(start)
        assert all(int(r["observed"]) == 0 and int(r["reports"]) == int(name in "BE") for r in group)
        assert int(start["own"]) == (6 if name == "D" else 0)
        assert int(start["questions"]) == int(name in "BCEF")
        assert int(start["delivered"]) == int(name in "BE") and int(start["rejected"]) == 0
        print(name, "initial", duration(start), start["prior"], start["priorTicks"], "->", start["source"],
              start["forecast"], start["basis"], "Q/R/X", start["questions"], start["delivered"],
              start["rejected"], "step errors", list(errors([start])), "ns", start["channelNs"])
        if name == "F":
            continue
        probes, choices = group[1:5], group[5:]
        assert all(int(r["own"]) == (6 if name in "DE" else 0) and r["questions"] == "0"
                   and r["delivered"] == "0" for r in group[1:])
        assert all(r["basis"] == "SUPPORTED" for r in group[1:] if name in "DE")
        err = list(errors(probes))
        times = list(map(duration, choices))
        picked = sum(r["source"] == "ITEM" for r in choices)
        switched = sum(r["source"] == "ITEM" and r["withoutCL"] == "BLOCK" for r in choices)
        success = sum(map(done, choices))
        print("  steps", len(err), "MAE", mean(err) if err else None, "picked/switched/done", picked, switched,
              success, "times", times, "mean", mean(times), "worker us", round(mean(int(r["workerNs"]) for r in choices)/1000, 2))
        results[name] = (len(err), mean(err) if err else None, picked, switched, success, mean(times))
    for row in rows:
        if not done(row) or int(row["failures"]):
            print("incident", row["group"], row["task"], row["phase"], row["reason"], row["failures"])
    print("peak queue", max(int(r["peak"]) for r in rows), "max persisted", max(int(r["bytes"]) for r in rows))
    profiles = [s.split(",") for s in lines if s.startswith("CL_CPU,")]
    if profiles:
        for i, mode in enumerate(("OFF", "FROZEN", "address")):
            data = [r for r in profiles if r[2] == str(i)]
            assert [int(r[1]) for r in data] == list(range(20, 120))
            for k, unit in [(3, "thread ns"), (4, "allocated bytes")]:
                values = [int(r[k]) for r in data]
                print(mode, unit, "mean/median/max", (mean(values), median(values), max(values)) if min(values) >= 0 else "unavailable")
    codec = [s.split(",") for s in lines if s.startswith("CL_CODEC,")]
    if codec:
        assert [int(r[1]) for r in codec] == list(range(20, 120))
        for k, unit in [(2, "thread ns"), (3, "allocated bytes")]:
            values = [int(r[k]) for r in codec]
            print("codec", unit, "mean/median/max", (mean(values), median(values), max(values)) if min(values) >= 0 else "unavailable")
    a, b = results["A"], results["B"]
    benefit = (a[0] == b[0] == 8 and b[1] < a[1] and b[2] > a[2] and b[3] > 0
               and b[4] >= a[4] and b[5] < a[5])
    print("paired benefit", benefit, "time reduction % initial", round(100*(1-first["B"]/first["A"]), 2),
          "repeat", round(100*(1-b[5]/a[5]), 2))
    return benefit


if __name__ == "__main__":
    outcomes = [report(Path(name)) for name in sys.argv[1:] or ["docs/results/040/full.csv"]]
    raise SystemExit(0 if all(outcomes) else 1)
