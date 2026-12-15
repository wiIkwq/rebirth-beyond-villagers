"""Verify coverage and summarize the four bounded OL trials, using lab output."""
import ast
import math
from pathlib import Path
import sys


def report(lines, mode, size):
    def records(tag):
        return [line.split()[2:] for line in lines if line.startswith(f"LAB_{tag} {mode} ")]

    starts = [[] for _ in range(size)]
    windows = records("WINDOW")
    assert len(windows) == 50
    for index, (tick, *members) in enumerate(windows):
        ids = ast.literal_eval(" ".join(members))
        assert int(tick) == index * 80 + 1 and len(set(ids)) == len(ids) == 4
        for member in ids:
            assert 0 <= member < size
            starts[member].append(int(tick))
    assert records("RESULT") == [["4000"]]
    agents = records("AGENT")
    assert len(agents) == size
    firsts, gaps, episodes, learners = [], [], [], []
    misses = outside = ever = usable = 0
    for i, row in enumerate(agents):
        agent, first, visits, gap, skipped, regular, count, learned, available = map(int, row[:-1])
        assert agent == i and len(starts[i]) == visits and first == next(iter(starts[i]), 0)
        edges = [-79, *starts[i], 4001]
        assert gap == max(b-a-80 for a, b in zip(edges, edges[1:]))
        assert 0 <= skipped <= visits*80 and 0 <= regular <= 4000-visits*80
        assert 0 <= available <= 4000 and (available > 0) == (learned > 0)
        assert not learned or (count and learned <= 4000)
        if first:
            firsts.append(first-1)
        gaps.append(gap)
        misses += skipped
        outside += regular
        episodes.append(count)
        ever += bool(learned)
        usable += row[-1] == "OBSERVED"
        if i < 16 and i % 2 == 0:
            learners.append((count, learned, row[-1]))
    cost, = records("COST")
    c = {k: int(v) for k, v in (x.split("=") for x in cost)}
    assert c["requests"] == (size-16)*5 and 0 <= c["completed"] <= c["requests"]
    time = {key: [round(int(x)/1e6, 3) for x in values[:2]] for key, *values in records("NS")}
    assert set(time) == {"tick", "cycle", "fast"}
    firsts.sort()
    print(mode, "served", len(firsts), "firstWait p95/max", firsts[math.ceil(.95*len(firsts))-1], max(firsts),
          "maxGap", max(gaps), "miss", misses, "outside", outside, "episodes", sum(episodes),
          "withEpisode", sum(bool(e) for e in episodes), "ever/end", ever, usable)
    print("pupils (episodes, firstApplicable, end)", learners)
    print("goals", c["completed"], "/", c["requests"], "priority", c["priority"], "pressure3", c["hot"],
          "p95/p99 ms", time, "cores", round(c["cpuNs"]/c["durationNs"], 3),
          "signal+selection us/tick", round((c["signalNs"]+c["selectionNs"])/4e6, 3))


if __name__ == "__main__":
    if not __debug__:
        sys.exit("Assertions required")
    data = Path(sys.argv[1]).read_text().splitlines()
    for n in (64, 100):
        for policy in ("rotate", "need"):
            report(data, policy+str(n), n)
