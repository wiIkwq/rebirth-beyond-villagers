"""Dedicated Forge probes. Only operate in a marked disposable workspace on loopback."""
import shutil, subprocess, sys, time
from engineering.execution import lease, run_process
from pathlib import Path

root=Path("run/lab")
schedules=("resource","resourceFaults","routeNegative","routeProbe","fair64","hybrid64","fair100","hybrid100","rotateProbe64","needProbe64","rotate64","need64","rotate100","need100")

def run(mode, label):
    log=root/"results"/trial_id/f"{label}-{time.time_ns()}.log"
    with log.open("x") as out:
        result=run_process(["./gradlew","--no-daemon","--console","plain","-Plab="+mode,"gametestClasses","runServer"],
                              stdout=out, stderr=subprocess.STDOUT,timeout=420 if mode in (*schedules,"mixed","awake","reliability") else 240)
    text=log.read_text()
    if mode in ("before","after","saved","releaseCrash") or mode.startswith("guard") and mode not in ("guardCheck","guardFresh","guardNormal","guardRestart"):
        assert result.returncode and "LAB_FAULT_READY "+mode in text and "exit value 73" in text, log
    else:
        assert result.returncode==0 and "LAB_RESULT" in text, log
    for line in text.splitlines():
        if line.startswith(("LAB_","SAMPLE ","VISION,","RPE,","AWAKE,","WINDOW,","LOAD041,","SOAK,")): print(line,flush=True)
    return text

def archive(label):
    folder=root/"archive"/(label+"-"+str(time.time_ns()))
    folder.mkdir(parents=True)
    for p in [root/"world",root/"operation.intent",*root.glob(".inject-*")]:
        if p.exists(): p.rename(folder/p.name)

    return folder


def integrity():
    # Only copy the world we just produced. Archive each run, including the original.
    archive("before-integrity")
    initial=run("guardNormal","integrity-initial")
    restart=run("guardRestart","integrity-restart")
    assert "restart=false stock=1" in initial and "restart=true stock=2" in restart
    source=archive("integrity-source")/"world"
    world=root/"world"
    for case in ("missing","corrupt"):
        shutil.copytree(source,world)
        clock=world/"data/rebirth_beyond_villagers_clock.dat"
        pending=clock.parent/"rebirth_beyond_villagers"
        def journals():
            return {p.name:p.read_bytes() for p in pending.glob("*.pending")}
        before=journals()
        assert len(before)==1
        clock.rename(world/"clock-original.dat")
        if case=="corrupt":
            clock.write_bytes(b"invalid-clock")
        result=run("clockRejected","clock-"+case)
        assert "clock rejected active=false nbt=unchanged stock=2" in result
        assert (not clock.exists()) if case=="missing" else clock.read_bytes()==b"invalid-clock"
        assert journals()==before
        print("LAB_CHECK",case,"file=unchanged pending=unchanged",flush=True)
        archive("clock-"+case)

    pack=world/"datapacks/integrity"
    pack.mkdir(parents=True)
    (pack/".fixture").touch()
    (pack/"pack.mcmeta").write_text('{"pack":{"description":"Disposable integrity trial","pack_format":15}}')
    result=run("lootReload","loot-reload")
    assert "loot baseline=3 changed=2 dirt=unsupported failed_reload_retained=true" in result
    archive("loot-reload")


def main(ident):
    global root, trial_id
    trial_id = ident
    if not __debug__:
        raise RuntimeError("lab safety checks require assertions")
    if sys.argv[1:]==["terrain"]:
        root=Path("run/terrain")
    assert (root/".disposable").is_file() and not root.is_symlink()
    config = (root/"server.properties").read_text().splitlines()
    assert {"server-ip=127.0.0.1", "server-port=0"}.issubset(config)
    (root/"results"/trial_id).mkdir(parents=True)
    if root.name=="terrain":
        archive("terrain")
        run("terrain","terrain")
        return
    for mode in sys.argv[1:]:
        if mode=="integrity":
            integrity()
            continue
        if mode=="release":
            archive("pre-release")
            assert "loan stopped" in run("vetoMoved","release-source")
            source=archive("release-source")/"world"
            for scenario in ("releaseReturn","releaseThrow","releaseDeath","releaseCrash"):
                shutil.copytree(source,root/"world")
                journal,=(root/"world/data/rebirth_beyond_villagers").glob("*.pending")
                before=journal.read_bytes()
                audit=journal.with_name(journal.name+"-custody")
                evidence=audit.read_bytes()
                assert b"minecraft:iron_pickaxe" in evidence and b"minecraft:flint" in evidence
                assert b"UNCERTAIN " in before and b"RELEASE " not in before
                if scenario=="releaseCrash":
                    (root/".inject-releaseCrash").touch()
                output=run(scenario,scenario)
                records=journal.read_bytes()
                assert records.startswith(before)
                if scenario=="releaseDeath":
                    assert "death no release" in output and before==records
                else:
                    assert records.count(b"4 RELEASE ")==1
                    if scenario=="releaseCrash":
                        assert b"RELEASED " not in records and "no replay after crash" in run("releaseReplay","releaseReplay")
                    elif scenario=="releaseThrow":
                        assert b"RELEASE_UNCERTAIN " in records and "partial pick=1 flint=2 isolated" in output
                    else:
                        assert b"RELEASED " in records and "verify=false" in output
                        assert "verify=true" in run("releaseVerify","releaseVerify")
                    assert records==journal.read_bytes()
                assert audit.read_bytes()==evidence
                print("LAB_RELEASE",scenario,"prior",len(before),"after",len(records),flush=True)
                archive(scenario)
            continue
        if mode in ("loan","veto","vetoMoved"):
            archive(mode)
            assert "loan stopped" in run(mode,mode)
            journals=list((root/"world/data/rebirth_beyond_villagers").glob("*.pending"))
            assert len(journals)==1
            before=journals[0].read_bytes()
            lines=before.decode().splitlines()
            assert len(lines)==2 and lines[0].startswith("3 INTENT ") and lines[1].startswith("UNCERTAIN ")
            assert lines[0].split()[4]==lines[1].split()[1] and lines[1].endswith(" OUTCOME_UNCERTAIN")
            assert "loan blocked" in run(mode+"Restart",mode+"Restart")
            assert before==journals[0].read_bytes()
            print("LAB_CHECK one INTENT, one matching UNCERTAIN, restart bytes identical")
            continue
        if mode=="conceptReview":
            archive(mode)
            run("conceptTrain","conceptTrain")
            source=archive("review-source")/"world"
            shutil.copytree(source,root/"world")
            run(mode,mode)
            archive(mode)
            continue
        if mode=="conceptTrain":
            archive(mode)
            run(mode,mode)
            source=archive("concept-source")/"world"
            for arm in ['conceptOff', 'conceptFrozen', 'conceptPair', 'conceptBoth', 'conceptShiftOff', 'conceptShift', 'conceptOther', 'conceptRevise']:
                shutil.copytree(source,root/"world")
                run(arm,arm)
                archive(arm)
            continue
        if mode=="routeStudy":
            archive(mode)
            run(mode,mode)
            source=archive("study-source")/"world"
            for arm in ("routeRestart","routeControl","routeTransfer","routeMirror"):
                shutil.copytree(source,root/"world")
                run(arm,arm)
                archive(arm)
            for arm in ("routePlain","routeStock"):
                shutil.copytree(source,root/"world")
                run(arm,arm)
                archive(arm)
            continue
        if mode=="maintenance":
            archive(mode)
            assert "bounded maintenance" in run(mode,mode)
            assert "explicit regrant spent" in run("maintenanceRestart","maintenanceRestart")
            continue
        if mode=="dependencyCheck":
            archive(mode)
            assert "restart=false stock=1" in run("guardNormal","dependency-initial")
            journal,=(root/"world/data/rebirth_beyond_villagers").glob("*.pending")
            before=journal.read_bytes()
            assert b"SEALED " in before and "DEPENDENCY_MISMATCH stock=1 actions=0" in run(mode,mode)
            assert journal.read_bytes()==before
            continue
        if mode=="guardNormal":
            archive(mode)
            assert "restart=false stock=1" in run(mode,mode)
            journal,=(root/"world/data/rebirth_beyond_villagers").glob("*.pending")
            initial=journal.read_bytes()
            assert initial.splitlines()[-1].startswith(b"SEALED ")
            assert "restart=true stock=2" in run("guardRestart","guardRestart")
            final=journal.read_bytes()
            prefix,seal=final.rsplit(b"SEALED ",1)
            import hashlib
            assert final!=initial and len(seal.splitlines())==1
            assert seal.split()[-1].decode()==hashlib.sha256(prefix).hexdigest()
            print("LAB_SEAL",journal.name,"final",hashlib.sha256(final).hexdigest(),flush=True)
            continue
        assert mode in {"before","after","saved","unload","load","vision","rpe","motion","soak","windows","maintenance",*schedules,"optics","mixed","awake","reliability","guardBefore","guardAfter","guardSaved","guardPublished",'guardUncertain','guardEmpty', 'guardClosed', 'guardClosedSaved', 'guardSplitBlock', 'guardSplitDrop', 'guardSplitOwner'}
        archive(mode)
        if mode in ("unload","load","vision","rpe","motion","soak","windows","maintenance",*schedules,"optics","mixed","awake","reliability"):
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


if __name__ == "__main__":
    with lease("lab") as trial:
        main(trial["id"])
