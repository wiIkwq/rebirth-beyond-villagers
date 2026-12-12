"""Summarize measured tick work in milliseconds. Kept separate from elapsed /perf tick spacing."""
import csv, re, json, math, statistics
from pathlib import Path

out=Path("docs/results")
out.mkdir(exist_ok=True)
def stats(values, allow_zero=False):
    a=sorted(values)
    assert len(a)==100 and min(a)>=(0 if allow_zero else 1)
    return [round(a[i]/1e6,5) for i in (49,94,98,99)]

with (out/"control.csv").open("w") as f:
    w=csv.writer(f,lineterminator='\n')
    w.writerow("server trial cpu_cores heap_bytes gc p50 p95 p99 max".split())
    for server in ("vanilla","control","forge"):
        for trial in range(1,4):
            log=Path(f"run/{server}/b{trial}.log").read_text()
            cpu,heap,gc,vals=re.search(r"BASELINE (\S+) (\d+) (\d+) (\[.*\])",log).groups()
            w.writerow([server,trial,cpu,heap,gc,*stats(json.loads(vals))])

with (out/"population.csv").open("w") as f:
    w=csv.writer(f,lineterminator='\n')
    w.writerow(("agents trial tps cpu_cores heap_bytes jvm_nonheap_bytes gc completed refused peak_pending max_age_ticks starved "
              "p50 p95 p99 max gateway50 gateway95 gateway99 gatewayMax gatewayShare").split())
    rows=[line for line in Path("run/lab/load.log").read_text().splitlines() if line.startswith("SAMPLE ")]
    assert len(rows)==18
    for line in rows:
        prefix,raw,extra=line.split("[")
        base=json.loads("["+raw.strip())
        end=json.loads("["+extra.strip())
        total=[a+b for a,b in zip(base,end)]
        w.writerow([*prefix.split()[1:],*stats(total),*stats(end,True),round(sum(end)/sum(total),6)])
