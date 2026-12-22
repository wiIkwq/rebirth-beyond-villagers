"""From a new detached fs02-<trial> linked worktree, invoke this external driver once."""
import json
from pathlib import Path
import re
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = Path.cwd()
REVISIONS = {
    "944f3e58595cb67b89222bafab8b07304486e333",
    "150b43629d87ff53afcc9ba37f26f4cd58861b59",
    "579d9e2d89b5b7005812918d7a0714d76119ecf2",
    "fd4671cf4e3cfcca1652a2e520f4b71a9b222884",
}
QUANTITY = {"exactSupply", "stackCrossesMinimum", "crossingCell", "farEdgeUnderLog"}
CONTROLS = {"lostSight", "lostReach", "replacedItem", "corner"}


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def inject(path, anchor, replacement):
    code = path.read_text()
    if code.count(anchor) != 1:
        raise ValueError(anchor)
    path.write_text(code.replace(anchor, replacement))


def instrument():
    package = Path("java/dev/rebirth/beyondvillagers")
    main, tests = (ROOT / "src" / source / package for source in ("main", "gametest"))
    # Limit registration in the disposable copy. Keep the original batch, deadlines and assertions.
    for path in tests.glob("*.java"):
        code = path.read_text()
        if path.name == "QuantityTests.java":
            code = re.sub(r"@GameTest\([^\n]+\)(?=\s+public static void (\w+))",
                          lambda m: m[0] if m[1] in QUANTITY else "", code)
            path.write_text(code)
        elif "@GameTestHolder(" in code:
            path.write_text(code.replace("@GameTestHolder(", "// @GameTestHolder("))
    for filename, folder in (("PickupTrace.java", main), ("PickupControls.java", tests)):
        (folder / filename).write_bytes((HERE / filename).read_bytes())
    if "static boolean settled(" in (tests / "AwakeTests.java").read_text():
        inject(tests / "PickupControls.java", '            System.out.println("FS02_END ',
               '            if(m.phase==Awakening.Phase.COMPLETED && !settled(h,a)) return;\n'
               '            System.out.println("FS02_END ')
    inject(tests / "QuantityTests.java", "if(staged) log(h,columns.get(2));", """
        if(staged) System.out.println("FS02_EXACT actor="+a.body.getUUID());
        if(staged) log(h,columns.get(2));""")
    awake = main / "Awakening.java"
    inject(awake, "WorkSight sight,waitingOn;", "WorkSight sight,waitingOn; PickupTrace fs02;")
    proposal = "var proposal=answer.value().plan();"
    inject(awake, proposal, proposal + """
        fs02=proposal.source()==null ? null : PickupTrace.accepted(t,latest.bindings().get(proposal.source()));""")
    inject(main / "BodyAction.java", "case PICKUP_ITEM -> pickup();", """case PICKUP_ITEM -> {
                    String sample=PickupTrace.before(this,tick);
                    var result=pickup();
                    System.out.println(sample+" result="+result+(result==FAILED ? " rejection="+rejection : "")+" gained="+gained);
                    yield result;
                }""")


def main():
    if (len(sys.argv) != 1 or not ROOT.name.startswith("fs02-") or not (ROOT / ".git").is_file()
            or git("branch", "--show-current") or git("rev-parse", "HEAD") not in REVISIONS
            or git("status", "--porcelain", "--ignored", "--untracked-files=all")):
        raise SystemExit("Expected fresh detached fs02-<trial> linked worktree at a pinned SHA")
    sys.path.insert(0, str(ROOT / "tools"))
    from engineering import evidence, execution
    from prepare import prepare_fixture

    with execution.lease("FS02", exclusive=True) as trial:
        instrument()
        out = Path("run/rdi-gametest") / trial["id"]
        prepare_fixture(out, "gameTestServer")
        log = out / "fs02.log"
        cmd = ["./gradlew", "--offline", "--no-daemon", "--console", "plain",
               "-PrdiGameTestTrial=" + trial["id"], "gametestClasses", "runGameTestServer"]
        record = evidence.describe("150b436", evidence.FORGE_INPUTS)
        print(log, flush=True)
        with log.open("xb") as stream:
            result = execution.run_process(cmd, stdout=stream, stderr=subprocess.STDOUT)
        output = log.read_text(errors="replace")
        passed = sorted(re.findall(r"^GT_PASS,(.+)$", output, re.M))
        actor = re.search(r"FS02_EXACT actor=([0-9a-f-]+)", output)
        ok = (result.returncode == 0 and passed == sorted(name.lower() for name in QUANTITY | CONTROLS)
              and actor is not None and any("FS02_PICK " in row and actor[1] in row
                  and "observed=PickupTrace[" in row for row in output.splitlines()))
        record.update(task_id="FS02", evidence_id=ROOT.name, run_id=trial["id"], command=" ".join(cmd),
                      environment=evidence.FORGE_ENVIRONMENT, location=str(log), passed=passed,
                      limitations="Instrumented subset. Synthetic corner and adapter controls are separate from exactSupply.",
                      result="PASS" if ok else "FAIL", driver_sha256=evidence.digest(Path(__file__)),
                      artifact_sha256=evidence.artifacts([log]))
        receipt = out / "record.json"
        receipt.write_text(json.dumps(record, sort_keys=True))
        evidence.verify_receipt(receipt, [log])
        print(record["result"], passed, record["artifact_sha256"])
    if not ok:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
