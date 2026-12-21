"""Run the original production sources against a copy of the same sealed lab world."""
import subprocess,shutil,sys
from pathlib import Path
from engineering.execution import git, lease, run_process, validate_directories

def main(base,world):
    if git("rev-parse", "--path-format=absolute", "--git-common-dir", cwd=base) != git(
        "rev-parse", "--path-format=absolute", "--git-common-dir"
    ):
        raise ValueError("Control checkout must share the Rebirth Git common directory")
    with lease("concept-control", exclusive=True):
        validate_directories(base.resolve())
        run_control(base, world)


def run_control(base,world):
    root=Path("run/lab")
    if not __debug__: raise RuntimeError("assertions required")
    assert world.resolve().parent.parent==(root/"archive").resolve()
    assert world.name=="world" and world.parent.name.startswith("concept-source-")
    assert (root/".disposable").is_file() and "server-ip=127.0.0.1" in (root/"server.properties").read_text().splitlines()
    assert base.resolve().is_relative_to(Path(".work").resolve())
    assert subprocess.check_output(["git","rev-parse","HEAD"],cwd=base,text=True).strip()=="e57bee42c3cac45e9886ff76fb996076df40540b"
    assert not subprocess.check_output(["git","status","--porcelain"],cwd=base)
    dest=base/root
    dest.mkdir(parents=True)
    for name in ("eula.txt","server.properties",".disposable"): shutil.copyfile(root/name,dest/name)
    shutil.copytree(world,dest/"world")
    g=Path("src/gametest/java/dev/rebirth/beyondvillagers")
    shutil.copyfile(g/"ConceptTrial.java",base/g/"ConceptTrial.java")
    (base/g/"ConceptTrace.java").write_text("""package dev.rebirth.beyondvillagers;
final class ConceptTrace {
    static void configure(Residents a) {}
    static void trace(Residents a) {}
}
""")
    p=base/"build.gradle"
    p.write_text(p.read_text().replace("'routeProbe',","'conceptOff','routeProbe',"))
    p=base/g/"Lab.java"
    p.write_text(p.read_text().replace('        if(mode.startsWith("route") && RouteStudy.restart',
        '        if(mode.equals("conceptOff") && e.getEntity() instanceof net.minecraft.world.entity.npc.Villager cv && cv.getTags().stream().anyMatch(s->s.startsWith("concept"))) cv.setNoAi(true);\n        if(mode.startsWith("route") && RouteStudy.restart')
        .replace('        if(mode.equals("routeProbe"))','        if(mode.equals("conceptOff")) { ConceptTrial.tick(level,t); return; }\n        if(mode.equals("routeProbe"))'))
    log=dest/"control.log"
    with log.open("w") as out:
        run_process(["./gradlew","--no-daemon","--console","plain","-Plab=conceptOff","gametestClasses","runServer"],
                        cwd=base,stdout=out,stderr=subprocess.STDOUT,check=True,timeout=240)
    for line in log.read_text().splitlines():
        if line.startswith("LAB_"): print(line)
    assert "LAB_RESULT conceptOff" in log.read_text()

if __name__=="__main__": main(*map(Path,sys.argv[1:]))
