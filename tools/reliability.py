"""Validate the paired lab windows and count observed outcomes without inferring missing causes."""
import csv
from collections import Counter
from pathlib import Path

root = Path("docs/results/011")
sizes = (1, 10, 50, 100)


def summarize(path):
    cases, windows = {}, {}
    for row in csv.reader(path.read_text().splitlines()):
        key = tuple(map(int, row[1:4]))
        if row[0] == "WINDOW":
            assert key not in windows and len(row) == 8
            windows[key] = row[4:]
        else:
            assert row[0] == "CASE" and len(row) == 17
            group = cases.setdefault(key, {})
            agent = int(row[4])
            assert agent not in group
            group[agent] = row
    assert set(cases) == set(windows) == {(r,n,t) for r in (3,6) for n in sizes for t in (200,400)}
    for key, agents in cases.items():
        radius, n, tick = key
        assert set(agents) == set(range(n))
        assert sum(row[5] == "COMPLETED" for row in agents.values()) == int(windows[key][0])
        for i, row in agents.items():
            if row[5] == "COMPLETED":
                assert int(row[9]) >= 1 and 0 < int(row[14]) <= tick
                assert cases[radius,n,400][i][14] == row[14]
    for r in (3,6):
        for t in (200,400):
            rows = [a for n in sizes for a in cases[r,n,t].values()]
            metrics = [windows[r,n,t] for n in sizes]
            statuses = Counter(a[5] for a in rows)
            left = [a for a in rows if a[5] != "COMPLETED"]
            assert set(statuses) <= {"COMPLETED","ACTIVE","SUSPENDED"}
            outcomes = Counter(a[7] for a in left)
            end = lambda a: cases[r,int(a[2]),400][int(a[4])][5]
            yield [path.stem,r,t,len(rows),statuses["COMPLETED"],statuses["ACTIVE"],statuses["SUSPENDED"],
                   sum(a[5]=="ACTIVE" and end(a)=="COMPLETED" for a in left),
                   sum(a[5]=="SUSPENDED" and end(a)=="COMPLETED" for a in left),
                   *(outcomes[k] for k in ("outside","removed","visible","unexposed","unbound","unbroken")),
                   sum(int(a[12]) for a in rows),max(int(w[1]) for w in metrics),max(int(w[2]) for w in metrics),
                   min(float(w[3]) for w in metrics)]


if __name__ == "__main__":
    results = [row for name in ("baseline","final") for row in summarize(root/(name+".csv"))]
    with (root/"summary.csv").open("w") as f:
        out = csv.writer(f,lineterminator="\n")
        out.writerow("version radius ticks n completed active suspended activeThenDone suspendedThenDone outside removed visible unexposed unbound unbroken stale queuePeak oldest minTPS".split())
        out.writerows(results)
