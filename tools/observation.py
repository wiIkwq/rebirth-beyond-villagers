"""OL-07/08. Recalculate the registered five-arm comparison from a GameTest log."""
import csv
from pathlib import Path
from statistics import mean, median
import sys


def report(path):
    lines = path.read_text().splitlines()
    rows = list(csv.DictReader(line for line in lines if line.startswith("OL,")))
    assert len(rows) == 60, f"{len(rows)} rows, incomplete trial"
    results = {}
    print(path.name)
    for name in "ABCDE":
        group = sorted((r for r in rows if r["group"] == name), key=lambda r: int(r["task"]))
        assert [int(r["task"]) for r in group] == list(range(12))
        assert len({(r["own"], r["observed"]) for r in group}) == 1
        probes, choices = group[:4], group[4:]
        errors = []
        for r in probes:
            for step in r["steps"].split("|"):
                if step.endswith(":true"):
                    action, state, forecast, ticks, _ = step.split(":")
                    assert action == "MOVE_TO" and state == "COMPLETED"
                    errors.append(abs(int(forecast)-int(ticks)))
        def success(row):
            return row["phase"] == "COMPLETED" and int(row["stock"]) >= 1
        times = [int(r["time"]) if success(r) else 200 for r in choices]
        switches = sum(r["source"] == "ITEM" and r["withoutOL"] == "BLOCK" for r in choices)
        picked = sum(r["source"] == "ITEM" for r in choices)
        done = sum(map(success, choices))
        mae = mean(errors) if errors else None
        training, = [line.split(",") for line in lines if line.startswith("OL_TRAIN,"+name+",")]
        _, _, own, observed, frames, cost, el_bytes, ol_bytes = training
        assert own == group[0]["own"] and observed == group[0]["observed"]
        print(name, "EL/OL", own, observed, "bytes", el_bytes, ol_bytes,
              "frames", frames, "study us/frame", round(int(cost)/max(1, int(frames))/1000, 3))
        print("  comparable steps", len(errors), "MAE", mae, "pick", picked, "switch vs EL-only", switches,
              "done", done, "ticks", times, "mean", mean(times))
        print("  mean us per choice", {k: round(mean(int(r[k]) for r in choices)/1000, 2)
                                       for k in ("workerNs", "routeNs", "motorNs")})
        for r in group:
            if not success(r) or int(r["failures"]):
                print("  incident", name, r["task"], r["phase"], r["reason"], r["failures"])
        results[name] = (int(own), int(observed), mae, picked, switches, done, mean(times))
    profiles = [line.split(",") for line in lines if line.startswith("OL_CPU,")]
    if profiles:
        for mode in ("OFF", "ON"):
            data = [row for row in profiles if row[2] == mode]
            assert [int(r[1]) for r in data] == list(range(24, 124))
            for i, unit in ((3, "thread ns"), (4, "allocated bytes")):
                values = [int(r[i]) for r in data]
                print("stationary RPE", mode, unit, "mean/median/max",
                      (mean(values), median(values), max(values)) if min(values) >= 0 else "unavailable")
    a, b, c, d, e = results.values()
    valid = (a[:2] == (0, 0) == c[:2] and b[0] == 0 and b[1] >= 3 and d[0] >= 4 and d[1] == 0
             and e[0] >= 4 and e[1] >= 3 and None not in (a[2], b[2]))
    benefit = valid and b[2] < a[2] and b[3] > a[3] and b[4] > 0 and b[5] >= a[5] and b[6] < a[6]
    print("paired benefit", benefit, "time reduction %", round(100*(1-b[6]/a[6]), 2))
    return benefit


if __name__ == "__main__":
    outcomes = [report(Path(name)) for name in sys.argv[1:] or ["docs/results/030/full.csv"]]
    raise SystemExit(0 if all(outcomes) else 1)
