"""Instrument only a fresh detached disposable checkout. Keep the checkout and its log."""
from pathlib import Path
import subprocess
import argparse
import re

parser = argparse.ArgumentParser(description=__doc__)
mode = parser.add_mutually_exclusive_group()
mode.add_argument('--group', choices=('core', 'late'), help='split historical suite across fresh worlds for disk quota')
mode.add_argument('--lifecycle', action='store_true', help='rejected executor and delayed revoke close')
mode.add_argument('--sustained', action='store_true', help='run only the 600-second FS03 scenario')
opts = parser.parse_args()
sustained, lifecycle = opts.sustained, opts.lifecycle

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
if sustained:
    # Observe the original due time and the actual worker verdict without changing eligibility.
    inject("OperationGuard.java", "journal.nextRecovery=tick+RECOVERY_PERIOD;",
           "long due=journal.nextRecovery; journal.nextRecovery=tick+RECOVERY_PERIOD;")
    inject("OperationGuard.java", "journal.delivery=new Delivery(",
           "Cuts.submitted(path,tick-due); journal.delivery=new Delivery(")
    verdict = "valid()?GuardFile.publishTransfer(file,request,result):Publication.STALE"
    inject("OperationGuard.java", verdict, "Cuts.verdict(file,"+verdict+")")
for path in tests.glob("*.java"):
    if not sustained and not lifecycle and opts.group != "late" and path.name == "ReviewBusyTests.java":
        continue
    code = path.read_text()
    if "@GameTest(" in code:
        path.write_text(code.replace("@GameTest(", "// @GameTest("))
(main/"Cuts.java").write_bytes((here/"Cuts.java").read_bytes())
admission = (here/"AdmissionTests.java").read_text()
if sustained or lifecycle:
    admission = admission.replace("@GameTest(", "// @GameTest(")
if lifecycle:
    awake = tests/"AwakeTests.java"
    code, n = re.subn(r'// (@GameTest\([^\n]+\)\s+public static void revoke\(GameTestHelper h\) \{\s+var a=start\(h\);)', r'\1' + """
        var cut=new Cuts();
        cut.hold=true;
        Cuts.paths.put(AdmissionTests.path(a),cut);
        boolean[] delayed={false};""", awake.read_text())
    if n != 1:
        raise ValueError("revoke")
    start = code.index("public static void revoke")
    end = code.index("// @GameTest(", start)
    case = code[start:end]
    if case.count("a.disable();") != 1:
        raise ValueError("disable")
    case = case.replace("a.disable();", """a.disable();
                if(!delayed[0]) {
                    delayed[0]=true;
                    var state=OperationGuard.gate(v);
                    System.out.println("FS02_REVOKE gate="+state+" tick="+h.getTick());
                    h.assertTrue(state==OperationGuard.Gate.WRITING || state==OperationGuard.Gate.QUEUED,"delay absent");
                    h.runAfterDelay(3,cut.resume::countDown);
                }""").replace("var again=Residents.enable(v);", """var again=Residents.enable(v);
                cut.resume.countDown();
                System.out.println("FS02_RESTORE tick="+h.getTick()+" active="+(again!=null)+" timeout="+cut.timeout);
                h.assertTrue(!cut.timeout,"late worker");""")
    awake.write_text(code[:start]+case+code[end:])
    pool = "},net.minecraft.Util.ioPool()).exceptionally(error->Publication.UNKNOWN);\n            return tail;"
    inject("OperationGuard.java", pool, pool.replace("net.minecraft.Util.ioPool()", "Cuts.executor(path)"))
    cuts = main/"Cuts.java"
    cuts.write_text(cuts.read_text().replace("final class Cuts {", """final class Cuts {
    static Path reject;
    static Path postpone;
    static volatile Runnable queued;
    static int submissions;
    static int rejected;
    static Executor executor(Path file) {
        if(file.equals(postpone) && ++submissions==2) return task->queued=task;
        if(rejected>0 || !file.equals(reject)) return net.minecraft.Util.ioPool();
        return task->{ rejected++; throw new RejectedExecutionException("controlled"); };
    }"""))
    admission = admission.replace("public class AdmissionTests {", """public class AdmissionTests {
    @GameTest(template="lab",batch="rejection",timeoutTicks=200)
    public static void rejectedSubmission(GameTestHelper h) {
        var a=start(h);
        Cuts.reject=path(a);
        drop(h,a);
        a.mind=new Awakening(a,zone(a),LOG,1);
        h.runAfterDelay(160,()->{
            resources(h);
            System.out.println("FS04_REJECT count="+Cuts.rejected+" gate="+OperationGuard.gate(a.body)
                    +" free=64 reservations=0 stock="+a.mind.count()+" reason="+a.mind.reason);
            h.assertTrue(Cuts.rejected==1 && OperationGuard.gate(a.body)==OperationGuard.Gate.QUARANTINED
                    && Files.notExists(path(a)) && a.mind.count()==0
                    && h.getLevel().getEntitiesOfClass(ItemEntity.class,a.body.getBoundingBox().inflate(4))
                        .stream().mapToInt(i->i.getItem().is(Items.OAK_LOG)?i.getItem().getCount():0).sum()==1,
                    "rejection handling");
            a.disable();
            h.succeed();
        });
    }""")
    if "static boolean settled(" in code:
        admission = admission.replace("public class AdmissionTests {", """public class AdmissionTests {
    @GameTest(template="lab",batch="retired",timeoutTicks=220)
    public static void retiredClose(GameTestHelper h) {
        var a=start(h);
        Cuts.postpone=path(a);
        drop(h,a);
        a.mind=new Awakening(a,zone(a),LOG,1);
        h.runAfterDelay(120,()->{
            h.assertTrue(Cuts.queued!=null && a.mind.count()==1
                    && OperationGuard.gate(a.body)==OperationGuard.Gate.QUEUED,"close not held");
            try {
                a.disable();
                a.body.discard();
                boolean refused=false;
                try { AwakeTests.settled(h,a); }
                catch(RuntimeException e) { refused=e.getMessage().contains("retired journal owner"); }
                h.assertTrue(refused && !a.journal.current(),"owner lost");
            } finally { net.minecraft.Util.ioPool().execute(Cuts.queued); }
        });
        h.runAfterDelay(170,()->{
            resources(h);
            h.assertTrue(!a.journal.idle() && read(path(a)).lines().count()==1,"stale close");
            System.out.println("FS04_RETIRED rejected=true stale=true permits=64");
            h.succeed();
        });
    }
    @GameTest(template="lab",batch="postSync",timeoutTicks=220)
    public static void lastCloseUnknown(GameTestHelper h) {
        var a=start(h);
        var cut=new Cuts();
        cut.failClose=true;
        Cuts.paths.put(path(a),cut);
        drop(h,a);
        a.mind=new Awakening(a,zone(a),LOG,1);
        h.runAfterDelay(160,()->{
            resources(h);
            h.assertTrue(cut.published==2 && a.mind.count()==1 && read(path(a)).lines().count()==2
                    && OperationGuard.gate(a.body)==OperationGuard.Gate.QUARANTINED,"post-SYNC fixture");
            boolean refused=false;
            try { AwakeTests.settled(h,a); }
            catch(RuntimeException e) { refused=e.getMessage().contains("unexpected journal gate QUARANTINED"); }
            h.assertTrue(refused,"false success");
            System.out.println("FS04_UNKNOWN file="+path(a).getFileName()+" stock=1 writes=2 rejected=true");
            a.disable();
            h.succeed();
        });
    }""")
elif sustained:
    (tests/"Sustained.java").write_bytes((here/"Sustained.java").read_bytes())
else:
    # A world accrues a recovery allowance for every owner. Never alter JournalSpace.
    if opts.group:
        late = {"nextLast", "delayedReview"}
        admission = re.sub(r"@GameTest\([^\n]+\)(?=\s+public static void (\w+))",
                           lambda m: m[0] if (m[1] in late) == (opts.group == "late") else "",
                           admission)
if not sustained and not lifecycle and opts.group != "late":
    review = "ReviewBusyTests.java"
    (tests/review).write_bytes((here.parents[1]/"src/gametest"/package/review).read_bytes())
(tests/"AdmissionTests.java").write_text(admission)
subprocess.run(["python3", "tools/prepare.py"], check=True)
subprocess.run(["python3", "tools/engineering/execution.py", "run", "--label", "sustained" if sustained else "lifecycle" if lifecycle else "admission",
                "--", "./gradlew", "--offline", "--no-daemon", "--console", "plain",
                "gametestClasses", "runGameTestServer"], check=True)
