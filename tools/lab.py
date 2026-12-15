"""Dedicated Forge probes. Only operate in a marked disposable workspace on loopback."""
import subprocess, sys, time
from pathlib import Path

root=Path("run/lab")

def run(mode, label):
    log=root/(label+".log")
    with log.open("w") as out:
        result=subprocess.run(["./gradlew","--console","plain","-Plab="+mode,"gametestClasses","runServer"],
                              stdout=out, stderr=subprocess.STDOUT,timeout=420 if mode in ("mixed","awake","reliability") else 240)
    text=log.read_text()
    if mode in ("before","after","saved") or mode.startswith("guard") and mode not in ("guardCheck","guardFresh","guardNormal","guardRestart"):
        assert result.returncode and "LAB_FAULT_READY "+mode in text and "exit value 73" in text, log
    else:
        assert result.returncode==0 and "LAB_RESULT" in text, log
    for line in text.splitlines():
        if line.startswith(("LAB_","SAMPLE ","VISION,","RPE,","AWAKE,","LOAD041,","SOAK,")): print(line,flush=True)
    return text

def archive(label):
    folder=root/"archive"/(label+"-"+str(time.time_ns()))
    folder.mkdir(parents=True)
    for p in [root/"world",root/"operation.intent",*root.glob(".inject-*")]:
        if p.exists(): p.rename(folder/p.name)

if __name__=="__main__":
    if sys.argv[1:]==["terrain"]:
        root=Path("run/terrain")
    assert (root/".disposable").is_file() and not root.is_symlink()
    assert "server-ip=127.0.0.1" in (root/"server.properties").read_text().splitlines()
    if root.name=="terrain":
        archive("terrain")
        run("terrain","terrain")
        sys.exit()
    for mode in sys.argv[1:]:
        if mode=="guardNormal":
            archive(mode)
            assert "restart=false stock=1" in run(mode,mode)
            assert "restart=true stock=2" in run("guardRestart","guardRestart")
            continue
        assert mode in {"before","after","saved","unload","load","vision","rpe","motion","soak","mixed","awake","reliability","guardBefore","guardAfter","guardSaved","guardPublished",'guardUncertain','guardEmpty', 'guardClosed', 'guardClosedSaved', 'guardSplitBlock', 'guardSplitDrop', 'guardSplitOwner'}
        archive(mode)
        if mode in ("unload","load","vision","rpe","motion","soak","mixed","awake","reliability"):
            run(mode,mode)
            continue
        (root/(".inject-"+mode)).touch()
        run(mode,mode)
        recovery=run("guardFresh" if mode=="guardEmpty" else "guardCheck" if mode.startswith("guard") else "recover","check-"+mode)
        if mode=="guardEmpty":
            assert "NO_PRIOR_INTENT" in recovery and "drops=0 stock=0" in recovery
            continue
        assert "NEEDS_RECONCILIATION retry=false" in recovery
        if mode.startswith("guardSplit"):
            assert {"guardSplitBlock":"air} drops=0 stock=0","guardSplitDrop":"dirt} drops=1 stock=0",
                    "guardSplitOwner":"air} drops=1 stock=1"}[mode] in recovery
        elif mode.startswith("guard"): assert " stock=0" in recovery
        if mode=="saved": assert "placed=true hand=1" in recovery
        if mode=="before": assert "placed=false hand=2" in recovery
