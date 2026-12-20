"""Crash a disposable, instrumented copy of the Java 17 file adapter, then verify with pristine code."""
from pathlib import Path
import hashlib
import shutil
import subprocess
import tempfile

package = "dev.rebirth.beyondvillagers"
source = Path("src/main/java", *package.split("."))
driver = r"""
package dev.rebirth.beyondvillagers;
import java.nio.file.*;
import java.util.UUID;

public final class PublicationTrial {
    static final String owner="world/body/dim", bag="a".repeat(64);
    static GuardFile.Snapshot proof(String token) { return new GuardFile.Snapshot(owner,token,bag); }
    public static void main(String[] args) throws Exception {
        Path path=Path.of(args[0],"resident.pending");
        String mode=args[1];
        var prior=proof("0".repeat(36));
        var next=proof("1".repeat(36));
        if(mode.equals("inspect")) {
            var old=GuardFile.review(path,prior);
            var current=GuardFile.review(path,next);
            System.out.println("old="+old.clean()+" new="+current.clean()+" "+current.summary());
            return;
        }
        boolean setup=mode.equals("setup");
        var snapshot=setup?proof(""):prior;
        var cursor=new GuardFile.Cursor();
        String id=UUID.randomUUID().toString();
        String line="3 INTENT "+owner+" goal "+id+" 1 dim/block 0 "+bag+" BREAK_BLOCK minecraft:dirt\n";
        if(!cursor.append(path,true,line,snapshot)) throw new IllegalStateException("admission");
        if(!cursor.append(path,false,"CLOSED "+id+" "+bag+" COMPLETED\n",snapshot))
            throw new IllegalStateException("completion");
        if(!GuardFile.checkpoint(path,setup?prior:next,cursor.fingerprint()))
            throw new IllegalStateException("publication");
        if(!setup) Runtime.getRuntime().halt(73);
    }
}
"""
points = [
    ("before_archive", "Files.writeString(archive,old,CREATE_NEW,SYNC);", True),
    ("archive_written", "Files.writeString(archive,old,CREATE_NEW,SYNC);", False),
    ("next_written", "Files.writeString(next,content,CREATE_NEW,SYNC);", False),
    ("before_move", "Files.move(next,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);", True),
    ("after_move", "Files.move(next,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);", False),
    ("before_seal", "return write(path,false,seal(history,saved),null);", True),
]
def main():
    with tempfile.TemporaryDirectory(prefix="rebirth-faults-") as root:
        tmp=Path(root)
        original=(source/"GuardFile.java").read_text()
        print("GuardFile SHA-256",hashlib.sha256(original.encode()).hexdigest())
        code=original
        for name, statement, before in points:
            if code.count(statement)!=1:
                raise ValueError("ambiguous injection site "+name)
            stop=f'if ("{name}".equals(System.getProperty("cut"))) Runtime.getRuntime().halt(73);'
            code=code.replace(statement,stop+statement if before else statement+stop)
        trial=tmp/"PublicationTrial.java"
        trial.write_text(driver)
        (tmp/"GuardFile.java").write_text(code)
        for target,adapter in [("clean",source/"GuardFile.java"),("probe",tmp/"GuardFile.java")]:
            subprocess.run(["javac","--release","17","-d",tmp/target,adapter,source/"JournalSpace.java",trial],check=True)
        def run(folder,operation,cut=None):
            target="probe" if cut else "clean"
            result=subprocess.run(["java","-cp",tmp/target,"-Dcut="+str(cut),package+".PublicationTrial",folder,operation],
                                  text=True,stdout=subprocess.PIPE)
            if result.returncode!=(73 if cut else 0):
                raise RuntimeError((operation,cut,result.returncode))
            return result.stdout.strip()
        fixture=tmp/"fixture"
        run(fixture,"setup")
        prior=(fixture/"resident.pending").read_bytes()
        for cut in [name for name,_,_ in points]+["after_seal"]:
            work=tmp/cut
            shutil.copytree(fixture,work)
            run(work,"append",cut)
            archived=work/"resident.pending.seg.0"
            if (archived if archived.exists() else work/"resident.pending").read_bytes()!=prior:
                raise RuntimeError("lost predecessor")
            review=run(work,"inspect")
            expected=f"old={str(cut=='before_archive').lower()} new={str(cut=='after_seal').lower()} "
            if not review.startswith(expected):
                raise RuntimeError((cut,review))
            print(cut,"halt=73 prior=identical",review)
        full=tmp/"full"
        shutil.copytree(work,full)
        partial=tmp/"partial"
        partial.mkdir()
        shutil.copy(work/"resident.pending",partial)
        for path,clean in [(full,True),(partial,False)]:
            review=run(path,"inspect")
            if not review.startswith("old=false new="+str(clean).lower()+" "):
                raise RuntimeError(review)
            print(path.name,review)

if __name__=="__main__":
    main()
