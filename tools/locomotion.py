"""Compare all recorded trajectories, including the initial common-batch run."""
from pathlib import Path
from statistics import mean, median
import csv

ROOT = Path(__file__).resolve().parents[1] / "docs/results/021"


def read(name):
    with (ROOT / (name + ".csv")).open() as stream:
        rows = list(csv.DictReader(stream))
    assert [int(r["row"]) for r in rows] == list(range(24))
    return rows


def stats(rows):
    def values(field):
        return [float(r[field]) for r in rows]
    result = dict(completed=sum(r["phase"] == "COMPLETED" and r["stock"] == "1" for r in rows),
                  failures=sum(values("failures")), stops=sum(values("stops")), peak=max(values("peak")),
                  maxError=max(values("error")))
    for key in ("length", "travel", "elapsed", "error", "nodes", "paths"):
        result[key] = mean(values(key))
    for part in ("worker", "route", "motor"):
        ns = values(part + "Ns")
        result[part+"Us"] = mean(ns)/1000
        result[part+"MedianUs"] = median(ns)/1000
    return result


if __name__ == "__main__":
    baseline = read("baseline")
    for name in ("base", "baseline", "first", "second", "motor", "probes", "full"):
        rows = read(name)
        assert [(r["x"], r["z"]) for r in rows] == [(r["x"], r["z"]) for r in baseline]
        print(name, {k: round(v, 4) for k, v in stats(rows).items()})
        for r in rows:
            if r["phase"] != "COMPLETED" or int(r["failures"]) or int(r["elapsed"]) > 80:
                print("  incident", r["row"], r["phase"], r["reason"], r["elapsed"], r["stock"])
    before, after = stats(baseline), stats(read("full"))
    for metric in ("length", "travel", "elapsed", "workerUs", "routeUs", "motorUs"):
        print(metric, f"{100 * (after[metric]/before[metric]-1):+.2f}%")
