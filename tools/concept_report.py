"""Require complete physical comparisons on counterfactual copies of one trained world."""
from pathlib import Path
import statistics, sys, re
from collections import Counter

def require(test,reason):
    if not test: raise ValueError(reason)

def check(text):
    def rows(name):
        return [s.split()[1:] for s in text.splitlines() if s.startswith("LAB_"+name+" ")]
    arms=["Train","Off","Frozen","Pair","Both","ShiftOff","Shift","Other","Revise"]
    require(rows("RESULT")==[["concept"+a] for a in arms],"runs")
    actors={r[2] for r in rows("INPUT")}
    require(len(actors)==3,"population")
    keys={("concept"+arm,str(stage),agent) for arm in arms for agent in actors
          for stage in range(2 if arm=="Train" else 1)}
    inputs,goals,states=({}, {}, {})
    for table,tag in [(inputs,"INPUT"),(goals,"GOAL"),(states,"CLASS")]:
        for arm,stage,agent,*body in rows(tag):
            k=arm,stage,agent
            require(k not in table,"duplicate "+tag)
            table[k]=body
        require(set(table)==keys,"missing "+tag)
    for k in sorted(keys):
        arm,stage,agent=k
        digest,success,ticks,source,gain,left,loose,*rest=goals[k]
        ex,mode,reason,basis,ns,pairs,n,status,cid,rev,exceptions=states[k]
        require(success=="COMPLETED" and 0<int(ticks)<=1600 and int(gain)>0,"physical goal")
        require(sum(map(int,(gain,left,loose)))==(3 if arm.startswith("conceptShift") else 2),"balance")
        base="conceptTrain","1",agent
        require(cid==states[base][8] and n==rev,"lineage")
        if arm=="conceptTrain":
            require(ex==mode=="ON" and reason=="INTEGRATED" and basis=="COMPARE","training")
            require(int(gain)==2 and source==("BLOCK" if stage=="0" else "ITEM"),"order")
            require(n==pairs==("2" if stage=="0" else "4"),"pair count")
            require(status==("HYPOTHESIS" if stage=="0" else "SUPPORTED"),"formation")
            if stage=="1": require(inputs[k][0]==goals[arm,"0",agent][0],"training continuity")
            continue
        require(inputs[k][0]==goals[base][0],"save")
        reference="conceptShiftOff" if arm.startswith("conceptShift") else "conceptOff"
        if arm!="conceptOther": require(inputs[k]==inputs[reference,"0",agent],"start")
        require(ex==("FROZEN" if arm in ("conceptPair","conceptBoth") else "OFF"),"experimental")
        require(mode==("ON" if arm=="conceptRevise" else "OFF" if arm in ("conceptOff","conceptShiftOff","conceptPair") else "FROZEN"),"concept")
        if arm=="conceptRevise":
            require(status=="CONFLICT" and rev=="5" and exceptions=="1" and digest!=inputs[k][0],"revision")
        else:
            require(status=="SUPPORTED" and digest==inputs[k][0],"mutation")
        if arm in ("conceptOff","conceptShiftOff"): require(source=="BLOCK","baseline")
        elif arm=="conceptOther": require(basis not in ("PAIRED","CONCEPT","AGREEMENT"),"incompatible")
        else:
            expected={"conceptPair":"PAIRED","conceptBoth":"AGREEMENT"}.get(arm,"CONCEPT")
            require(source=="ITEM" and basis==expected and left=="1","application")
    require(len({r[8] for r in states.values()})==3,"concept identity")
    observed=set()
    for row in rows("FACTS"):
        for op in re.findall(r'operation=([a-f0-9-]{36})'," ".join(row)):
            require(op not in observed,"duplicate operation")
            observed.add(op)
    require(len(observed)>=15,"missing receipts")
    for arm in ["Frozen","Pair","Both","Shift"]:
        base="ShiftOff" if arm=="Shift" else "Off"
        savings=[]
        for agent in sorted(actors):
            a,b=(int(goals["concept"+group,"0",agent][2]) for group in (base,arm))
            savings.append(a-b)
            print(arm,agent,a,b,a-b)
        require(statistics.median(savings)>=2,"benefit "+arm)
    print("complete",len(keys),"goals",len(observed),"operations")

if __name__=="__main__":
    check(Path(sys.argv[1]).read_text())
