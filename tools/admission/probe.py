"""Instrument only a fresh detached disposable checkout. Keep the checkout and its log."""
from pathlib import Path
import subprocess

here = Path(__file__).resolve().parent
root = Path.cwd()
def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True, check=True).stdout.strip()

if (root == here.parents[1] or not (root / ".git").is_file() or git("branch", "--show-current")
        or git("status", "--porcelain", "--ignored") or root.name[:9] != "fa2-test-"):
    raise SystemExit("Use an empty detached linked worktree named fa2-test-<trial>")
package = Path("java/dev/rebirth/beyondvillagers")
main = root/"src/main"/package
tests = root/"src/gametest"/package
def inject(name, anchor, replacement):
    path = main/name
    code = path.read_text()
    if code.count(anchor) != 1:
        raise ValueError(anchor)
    path.write_text(code.replace(anchor, replacement))

border = "level.getWorldBorder().isWithinBounds(target)"
inject("BodyAction.java", border, border+' && (target.equals(v.blockPosition()) || !Cuts.outside.contains(v.getUUID()+".pending"))')
snapshot = "+snapshot(action.body).inventory()"
inject("OperationGuard.java", snapshot, "+Cuts.serialization(file)"+snapshot)
inject("OperationGuard.java", "private Snapshot previous;", """private Snapshot previous;
        CompletableFuture<Publication> seedReceipt(Path file, Snapshot proof, String intent, String terminal, String evidence) {
            previous=proof;
            publish(file,intent,null,false);
            return publish(file,terminal,evidence,true);
        }""")
inject("JournalSpace.java", "disk.getUsableSpace()", "Cuts.space(path,disk.getUsableSpace())")
inject("Residents.java", "return a.ticking &&", "return a.ticking && !Cuts.paused.contains(a.body.getUUID()) &&")
anchor = "Files.writeString(path,line,first?CREATE_NEW:APPEND,SYNC,LinkOption.NOFOLLOW_LINKS);"
inject("GuardFile.java", anchor, anchor+" Cuts.after(path,line);")
for path in tests.glob("*.java"):
    if path.name == "ReviewBusyTests.java":
        continue
    code = path.read_text()
    if "@GameTest(" in code:
        path.write_text(code.replace("@GameTest(", "// @GameTest("))
for src, dst in [(here/"Cuts.java", main), (here/"AdmissionTests.java", tests),
                 (here.parents[1]/"src/gametest"/package/"ReviewBusyTests.java", tests)]:
    (dst/src.name).write_bytes(src.read_bytes())
subprocess.run(["python3", "tools/prepare.py"], check=True)
subprocess.run(["python3", "tools/engineering/execution.py", "run", "--label", "admission",
                "--", "./gradlew", "--offline", "--no-daemon", "--console", "plain",
                "gametestClasses", "runGameTestServer"], check=True)
