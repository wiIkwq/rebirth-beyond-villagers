"""Three server sessions in a fresh detached fs-restart-* checkout, after tools/prepare.py and lab EULA."""
from pathlib import Path
import argparse
import subprocess
import sys

root = Path.cwd()
def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--readback", action="store_true", help="observe the second ordinary seal in a third JVM")
readback = parser.parse_args().readback
head = git("rev-parse", "HEAD")
baseline = head == "150b43629d87ff53afcc9ba37f26f4cd58861b59"
if ((baseline and readback) or not root.name.startswith("fs-restart-") or not (root / ".git").is_file() or git("branch", "--show-current")
        or head not in {"150b43629d87ff53afcc9ba37f26f4cd58861b59", "944f3e58595cb67b89222bafab8b07304486e333"}
        or git("status", "--porcelain") or (root/"run/lab/world").exists()
        or not (root/"run/lab/.disposable").is_file() or not __debug__):
    raise SystemExit("Expected a fresh prepared disposable fs-restart-* checkout")
sys.path.insert(0, str(root/"tools"))
from engineering.execution import lease
import lab


def change(path, anchor, replacement):
    code = path.read_text()
    if code.count(anchor) != 1:
        raise ValueError(anchor)
    path.write_text(code.replace(anchor, replacement))


with lease("three-sessions", exclusive=True) as run:
    lab.trial_id = run["id"]
    (lab.root/"results"/lab.trial_id).mkdir(parents=True)
    config = (lab.root/"server.properties").read_text().splitlines()
    assert {"server-ip=127.0.0.1", "server-port=0"}.issubset(config)
    folder = Path("java/dev/rebirth/beyondvillagers")
    trial = root/"src/gametest"/folder/"GuardTrial.java"
    if any((lab.root/name).exists() for name in (".fs-last", ".fs-refuse")):
        raise RuntimeError("Leftover session marker")
    refusal = ""
    if readback:
        assert "restart=false stock=1" in lab.run("guardNormal", "first")
        assert "restart=true stock=2" in lab.run("guardRestart", "second")
        change(trial, "(restart?1:0)", "(restart?2:0)")
    if not baseline and not readback:
        change(root/"src/main"/folder/"JournalSpace.java", "disk.getUsableSpace()",
               '(Files.exists(Path.of(".fs-refuse")) ? 0L : disk.getUsableSpace())')
        refusal = """
            if(!last) {
                if(op==null) {
                    var target=a.body.blockPosition().south();
                    var step=new Step(Definition.BREAK_BLOCK,VoxelSensor.cell(target),new Ref(Kind.BLOCK,"minecraft:dirt"));
                    op=new BodyAction(a,AwakeTests.zone(a),step,null);
                    op.guard=OperationGuard.begin(op,WorldClock.of(l.getServer()).tick(),1,java.util.UUID.randomUUID()).guard();
                    Lab.require(op.guard!=null,"admission");
                    return;
                }
                if(op.guard.waiting()) return;
                Lab.require(op.guard.deferred(),"expected pre-INTENT refusal");
                if(closed==null) closed=op.guard.finish(false);
                if(!closed.isDone()) return;
                Lab.require(!closed.join() && a.journal.idle(),"refusal close");
            }
"""
    change(trial, "            l.setBlockAndUpdate(v.blockPosition().south(2),Blocks.OAK_LOG.defaultBlockState());",
           """            if(restart) {
                review=OperationGuard.review(v);
                return;
            }
            l.setBlockAndUpdate(v.blockPosition().south(2),Blocks.OAK_LOG.defaultBlockState());""")
    change(trial, "        if(mismatch) {", """        if(restart) {
            boolean last=Files.exists(Path.of(".fs-last"));
            if(!review.isDone() || ++observed<20) return;
            Lab.require(a.body.getInventory().countItem(Items.OAK_LOG)==1 && a.mind==null,"stock");
""" + refusal + """
            Lab.require(a.journal.valid()==review.join().clean(),"journal health");
            Lab.finish(l,"owner="+a.body.getUUID()+" stock=1 last="+last+" review="+review.join().summary()
                    +" refused="+(op!=null)+" valid="+a.journal.valid());
            return;
        }
        if(mismatch) {""")
    change(trial, "    static Residents a;", "    static Residents a; static int observed;")
    if readback:
        change(trial, '==1 && a.mind==null,"stock"', '==2 && a.mind==null,"stock"')
        change(trial, ' stock=1 last=', ' stock=2 last=')
    else:
        assert "restart=false stock=1" in lab.run("guardNormal", "first")
    file, = (lab.root/"world/data/rebirth_beyond_villagers").glob("*.pending")
    history = file.read_bytes()
    assert b"SEALED " in history
    if not readback:
        (lab.root/".fs-refuse").touch(exist_ok=False)
        mid = lab.run("guardRestart", "middle")
        refused = "false" if baseline else "true"
        assert file.read_bytes() == history
        assert f"owner={file.stem} stock=1 last=false review=CLEAN_MATCH refused={refused} valid=true" in mid
    (lab.root/".fs-last").touch(exist_ok=False)
    last = lab.run("guardRestart", "last")
    assert file.read_bytes() == history
    if readback:
        assert f"owner={file.stem} stock=2 last=true review=CLEAN_MATCH refused=false valid=true" in last
        print("FS04_READBACK unchanged=true", flush=True)
    else:
        # Reproducer: a confirmed mismatch counts as a defect, not a healthy restart.
        assert f"owner={file.stem} stock=1 last=true review=DEPENDENCY_MISMATCH refused=false valid=false" in last
        print("FS04_RESTART mismatch reproduced", "baseline" if baseline else "candidate", flush=True)
