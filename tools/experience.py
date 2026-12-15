"""Summarise every predeclared row of a 0.2.0 ExperienceTrial CSV or Forge log."""
import csv
from pathlib import Path
from statistics import mean
import sys


def summary(path):
    with path.open() as log:
        rows = list(csv.DictReader(line for line in log if line.startswith("EL,")))
    assert [int(r["row"]) for r in rows] == list(range(28)), "missing or duplicated trial"
    train, transfer, choices = rows[:4], rows[4:12], rows[12:]
    assert all(r["mode"] == "ON" for r in train)
    assert all(r["n"] == train[-1]["n"] for r in transfer + choices)
    for i in range(12):
        assert sorted(r["mode"] for r in rows if int(r["pair"]) == i) == ["FROZEN", "OFF"]

    def completed(r):
        return r["phase"] == "COMPLETED" and int(r["stock"]) == 1

    print(path.name, "training observations", [int(r["n"]) for r in train],
          "bytes", [int(r["bytes"]) for r in train])
    print("mean record ns/training goal", mean(int(r["recordNs"]) for r in train))
    for r in rows:
        if not completed(r) or int(r["failures"]):
            print("incident", r["row"], r["phase"], r["reason"], r["failures"], r["steps"])
    # Same completed physical steps for both forecasts. Use the forecast actually
    # issued in FROZEN, including fallback, never an estimate fitted after the run.
    steps = [s.split(":") for r in transfer if r["mode"] == "FROZEN"
             for s in r["steps"].split("|") if s.endswith(":true")]
    print("transfer steps", len(steps), "MAE prior/issued",
          *[mean(abs(int(s[j])-int(s[5])) for s in steps) if steps else "unknown" for j in (3, 4)])
    print("ablation BLOCK to ITEM", sum(r["prior"] == "BLOCK" and r["adapted"] == "ITEM"
                                        for r in choices), "/", len(choices))
    for mode in ("OFF", "FROZEN"):
        group = [r for r in choices if r["mode"] == mode]
        times = [int(r["time"]) if completed(r) else 200 for r in group]
        print(mode, "finished", sum(map(completed, group)), "of", len(group),
              "ITEM", sum(r["first"] == "ITEM" for r in group),
              "ticks", times, "mean", mean(times), "mean worker ns",
              mean(int(r["workerNs"]) for r in group))


if __name__ == "__main__":
    for name in sys.argv[1:] or ["docs/results/020/primary.csv"]:
        summary(Path(name))
