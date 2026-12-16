"""Summarise matched trials, including agents never served and unfinished assignments."""
import csv
import json
from pathlib import Path
import sys

def require(ok, why):
    if not ok:
        raise ValueError(why)

def fields(row):
    return {k:int(v) for k,v in (x.split("=",1) for x in row if "=" in x and x.split("=",1)[1].isdigit())}

def summary(path):
    lines=[s.split() for s in path.read_text().splitlines() if s.startswith("LAB_")]
    trials=[(r[1],int(r[2])) for r in lines if r[0]=="LAB_RESULT"]
    require(len(trials)==len(set(trials))>0,"missing or repeated trial")
    for mode,length in trials:
        def data(key):
            return [r[2:] for r in lines if r[0]=="LAB_"+key and r[1]==mode]
        n=64 if mode.endswith("64") else 100
        agents=data("AGENT")
        require([int(r[0]) for r in agents]==list(range(n)),mode+" missing agent")
        windows=data("WINDOW")
        require([int(r[0]) for r in windows]==list(range(1,length+1,80)),"window cadence")
        starts=[[] for _ in agents]
        for t,*members in windows:
            ids=json.loads(" ".join(members))
            require(len(set(ids))==len(ids)==4 and min(ids)>=0 and max(ids)<n,"quota")
            for i in ids:
                starts[i].append(int(t))
        for a,ticks in zip(agents,starts):
            require(int(a[1])==(ticks or [0])[0] and int(a[2])==len(ticks),"window service")
        goals=fields(data("GOALS")[-1][1:4])
        cost,=map(fields,data("COST"))
        require(goals["completed"]==cost["completed"]<=goals["assigned"]<=goals["offered"]==cost["requests"],"goals")
        pupils=agents[:16:2]
        use=data("USE")
        price=data("PRICE")
        if mode.startswith(("fair","hybrid")) or use:
            require([int(r[0]) for r in use]==list(range(8)),"incomplete transfer")
            require(not price or [int(r[0]) for r in price]==list(range(8)),"price coverage")
            for i,prior,actual,t,stock,block,loose in use:
                require(sum(map(int,(stock,block,loose)))==2 and (int(t)==0 or stock=="1"),"resource transfer")
        durations=[int(r[3]) for r in use if int(r[3])>0]
        tick,=[r for r in data("NS") if r[0]=="tick"]
        yield dict(series=path.stem,mode=mode,ticks=length,served=sum(bool(x) for x in starts),
            latest_first=max(int(a[1]) for a in agents),max_gap=max(int(a[3]) for a in agents),
            missed=sum(int(a[4]) for a in agents),outside=sum(int(a[5]) for a in agents),
            episodes=sum(int(a[6]) for a in pupils),usable=sum(a[9]=="OBSERVED" for a in pupils),
            pupil_ticks=sum(int(a[8]) for a in pupils),**goals,
            price_samples=len(price),observed_price=sum(r[1]=="OBSERVED" for r in price) if price else "",
            changed=sum(r[1]!=r[2] for r in use),finished=len(durations),
            mean_finish=round(sum(durations)/len(durations),2) if durations else "",
            p95_ms=round(int(tick[1])/1e6,3),p99_ms=round(int(tick[2])/1e6,3),
            cpu_s=round(cost["cpuNs"]/1e9,3),signal_ms=round(cost["signalNs"]/1e6,3),
            select_ms=round(cost["selectionNs"]/1e6,3),priority=cost["priority"],
            degraded=fields(data("AGE")[0])["degraded"] if mode.startswith("hybrid") else "")

if __name__=="__main__":
    rows=[trial for p in sys.argv[1:] for trial in summary(Path(p))]
    writer=csv.DictWriter(sys.stdout,fieldnames=rows[0],lineterminator="\n")
    writer.writeheader()
    writer.writerows(rows)
