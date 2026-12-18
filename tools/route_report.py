"""Check identity, temporal order, measured gains and ablations of a saved study."""
from pathlib import Path
import re
import sys
from collections import Counter, defaultdict

def require(ok,why):
    if not ok:
        raise ValueError(why)

def check(path):
    rows=path.read_text().splitlines()
    def records(name):
        return [r.split()[1:] for r in rows if r.startswith("LAB_"+name+" ")]
    groups=dict(A=range(3),B=range(3,6),SHORT=[6],C0=range(3),C1=range(3,6),D0=range(3),
                D1=range(3,6),CX=range(6),T0=range(3),T1=range(3,6),TX=range(6))
    moves=records("MOVE")
    require(Counter((r[0],int(r[1])) for r in moves)==Counter((g,i) for g in groups for i in groups[g]),"groups")
    arms=["routeStudy","routeRestart","routeControl","routeTransfer","routeMirror"]
    if records("PREFIX"):
        arms.extend(["routePlain","routeStock"])
        starts=records("PREFIX_START")
        require(len(starts)==6 and Counter(tuple(s[1:]) for s in starts if s[0]=="routePlain")==
                Counter(tuple(s[1:]) for s in starts if s[0]=="routeStock"),"stock start")
        require(len(records("PREFIX"))==6 and all(r[2:4]==["COMPLETED","1"] for r in records("PREFIX")),"stock")
    require(records("RESULT")==[[m] for m in arms],"runs")
    require(records("INTERRUPTED")==[["TRIAL","0","false"]],"interruption")
    ids={}
    times={}
    starts={}
    for arm,stage,agent,*pose in records("START"):
        k=(arm,stage,agent)
        require(k not in starts,"duplicate pose")
        starts[k]=pose
    trials=defaultdict(list)
    seen=set()
    for r in records("TRIAL"):
        text=" ".join(r[1:])
        for uid in re.findall(r"[0-9a-f-]{36}",text):
            require(uid not in seen,"duplicate trial or operation")
            seen.add(uid)
        fields=re.search(r'b=(true|false), operations=\[(.+?)\], ticks=(\d+), distance=([.\d]+), end=(\d+)',text)
        b,ops,duration,distance,end=fields.groups()
        require(float(distance)>0 and int(duration)>0 and ops,"physical trial")
        trials[r[0]].append((b=="true",int(duration),int(end)))
    designs=records("DESIGN")
    require(Counter(r[0] for r in designs)==Counter(r[-1] for r in moves),"designs")
    declined=records("DECLINE")
    if declined:
        require(len(declined)==1 and int(declined[0][1])<0,"uneconomic")
    for r in moves:
        group,index,agent,mode,state,reason,claim,b,*rest=r
        i=int(index)
        run,elapsed,study,active,back,wait,prep,job,plan,start,count=map(int,rest[:-2])
        digest,uid=rest[-2:]
        require(state=="DONE" and reason=="ARRIVED" and 0<plan<start and 0<run<=elapsed<=1600,"goal or timing")
        require(ids.setdefault(i,(agent,digest))==(agent,digest),"owner or memory changed")
        times[group,i]=run
        samples=trials[uid]
        require(count==len(samples) and active==sum(s[1] for s in samples),"trial duration")
        if group=="SHORT" and declined:
            require(declined[0][0]==uid and mode=="ON" and not count and not study and not back and claim=="UNKNOWN","refusal")
        elif group in ("B","SHORT"):
            require(mode=="ON" and count in (4,8) and study+run==elapsed and study>=active+back>active,"cost")
            require([x[0] for x in samples]==[False,True,True,False]*(count//4),"order")
            last=plan
            for _,duration,end in samples:
                require(last<=end-duration,"prediction or overlap")
                last=end
            delta=[(y[1]-x[1]) if x[0] else (x[1]-y[1]) for x,y in zip(samples[::2],samples[1::2])]
            require(min(delta)>=2 if group=="B" else max(delta)<=-2,"effect")
        else:
            require(not count and not study and not back,"new research")
        changed=group in ("B","C1","D1","T1")
        require((b=="true")==changed and (claim=="SUPPORTED")==changed,"choice")
        if group not in ("B","SHORT"):
            require(mode==("FROZEN" if changed else "OFF"),"mode")
    require(len(set(ids.values()))==7,"distinct agents")
    restored=records("RESTORE")
    require(Counter(int(r[0]) for r in restored)==Counter({i:4 for i in range(8)}),"restore coverage")
    for index,agent,digest,pairs in restored:
        i=int(index)
        require((i==7 or ids[i]==(agent,digest)) and (int(pairs)==0 if i<3 or i==7 or i==6 and declined else int(pairs)>=2),"restore")
    for test,control,arm,other in (("C1","CX","routeRestart","routeControl"),("T1","TX","routeTransfer","routeMirror")):
        for i in range(3,6):
            actor=ids[i][0]
            require(starts[arm,"0",actor]==starts[other,"0",actor],"pose")
            require(times[control,i]-times[test,i]>=2,"paired benefit")
            print(test,i,times[control,i],times[test,i],"saved",times[control,i]-times[test,i])
    for i in range(3):
        require(times["C0",i]-times["C1",i+3]>=2 and times["D0",i]-times["D1",i+3]>=2,"transfer")
    print("complete",len(moves),"goals",len(seen),"distinct trial/operation ids")

if __name__=="__main__":
    check(Path(sys.argv[1]))
