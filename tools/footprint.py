"""Separate disruptive histogram pass on our disposable JVM. Do not use its timings."""
import csv
import re
import subprocess
from lab import root, archive
from engineering.execution import lease, process_group

def profile(trial_id):
    if not __debug__:
        raise RuntimeError("footprint safety checks require assertions")
    assert (root/'.disposable').is_file() and not root.is_symlink()
    assert "server-ip=127.0.0.1" in (root/'server.properties').read_text().splitlines()
    archive("memory")
    rows=[]
    pid=None
    with (root/f'memory-{trial_id}.log').open('x') as log, process_group(
            ['./gradlew','--no-daemon','--console','plain','-Plab=rpe','gametestClasses','runServer'],
            stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True) as server:
        for line in server.stdout:
            log.write(line)
            if re.fullmatch(r'LAB_PID [0-9]+\n',line):
                pid=line.split()[1]
            if not re.match(r'RPE,\d+,1,',line):
                continue
            assert pid is not None
            stand=subprocess.check_output(['jcmd',pid,'VM.system_properties'],text=True)
            assert 'rebirth.lab=rpe' in stand.splitlines() and 'user.dir='+str(root.resolve()) in stand.splitlines()
            count=int(line.split(',')[1])
            rss=int(subprocess.check_output(['ps','-o','rss=','-p',pid],text=True))*1024
            histogram=subprocess.check_output(['jcmd',pid,'GC.class_histogram'],text=True,timeout=30)
            total=active=0
            for entry in histogram.splitlines():
                fields=entry.split()
                if len(fields)<4 or not fields[0].endswith(':') or not fields[3].startswith('dev.rebirth.beyondvillagers.'):
                    continue
                total+=int(fields[2])
                if fields[3]=='dev.rebirth.beyondvillagers.Residents':
                    active=int(fields[1])
            assert active>=count and total>0
            rows.append((count,active,rss,total,total//active))
            print(rows[-1],flush=True)
        assert server.wait()==0 and len(rows)==5
    output=root.parent.parent/'docs/results/003/memory.csv'
    with output.open('w') as out:
        csv.writer(out,lineterminator='\n').writerows([('target','resident_instances','rss_bytes','rebirth_shallow_bytes','shallow_per_instance'),*rows])


if __name__ == "__main__":
    with lease("footprint", exclusive=True) as trial:
        profile(trial["id"])
