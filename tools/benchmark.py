"""Opt-in dedicated benchmark. Run from project root. Never touches a player profile."""
from pathlib import Path
from engineering.execution import lease, process_group, run_process
from engineering.evidence import verify_forge_receipt
import argparse, csv, hashlib, json, os, platform, queue, re, shutil, subprocess, threading, time, zipfile

ROOT=Path("run/hardware")
SIZES=(1,10,50,100,250,500)
LONG=dict(zip(SIZES,(600,600,600,1800,1800,3600)))
MOD="rebirth_beyond_villagers"
BENCH_SOURCE=Path("src/gametest/java/dev/rebirth/beyondvillagers/BenchMeter.java")

def command(*args):
    return subprocess.check_output(args,text=True).strip()

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def cpu():
    if platform.system()=="Darwin":
        return command("sysctl","-n","machdep.cpu.brand_string")
    if Path("/proc/cpuinfo").exists():
        for line in Path("/proc/cpuinfo").read_text().splitlines():
            if line.startswith("model name"):
                return line.split(":",1)[1].strip()
    return platform.processor() or "unknown"

def metadata():
    jar,=Path("build/libs").glob("*.jar")
    return dict(cpu=cpu(),os=platform.system(),release=platform.release(),git=command("git","rev-parse","HEAD"),
                hardware_memory=os.sysconf("SC_PAGE_SIZE")*os.sysconf("SC_PHYS_PAGES") if hasattr(os,"sysconf") else None,
                minecraft="1.20.1",mod_sha256=digest(jar),forge="47.4.28")

def folder_size():
    return sum(p.stat().st_size for p in (ROOT/"world").rglob("*") if p.is_file())

def prepare(kind):
    if ROOT.exists():
        if ROOT.is_symlink() or not (ROOT/".disposable").is_file():
            raise RuntimeError("Refuse unmarked run/hardware")
        archive=Path("run/hardware-history")
        archive.mkdir(exist_ok=True)
        ROOT.rename(archive/str(time.time_ns()))
    ROOT.mkdir(parents=True)
    (ROOT/".disposable").touch()
    base=Path("run/vanilla" if kind=="vanilla" else "run/lab")
    eula=base/"eula.txt"
    if not eula.exists() or "eula=true" not in eula.read_text().splitlines():
        raise RuntimeError("Requires an existing license-approved disposable server in "+str(base))
    shutil.copyfile(eula,ROOT/"eula.txt")
    settings=dict(biome="minecraft:plains",layers=[dict(block="minecraft:"+b,height=h)
                  for b,h in [("bedrock",1),("dirt",2),("grass_block",1)]])
    (ROOT/"server.properties").write_text("server-ip=127.0.0.1\nserver-port=0\nlevel-type=minecraft:flat\n"
        "level-seed=23456\ngenerate-structures=false\nview-distance=3\nsimulation-distance=3\n"
        "spawn-protection=0\nsync-chunk-writes=true\ndifficulty=peaceful\nmax-players=1\n"
        "enable-jmx-monitoring=true\ngenerator-settings="+json.dumps(settings)+"\n")

def vanilla(n,seconds):
    jar=Path("run/vanilla/server.jar").resolve()
    with zipfile.ZipFile(jar) as distribution:
        if json.loads(distribution.read("version.json"))["id"]!="1.20.1": raise ValueError("wrong Vanilla build")
    classes=ROOT/"classes"
    classes.mkdir()
    subprocess.run(["javac","--release","17","-d",classes,BENCH_SOURCE],check=True)
    manifest=ROOT/"meter.mf"
    manifest.write_text("Premain-Class: dev.rebirth.beyondvillagers.BenchMeter\n")
    subprocess.run(["jar","cfm",ROOT/"meter.jar",manifest,"-C",classes,"."],check=True)
    lines=queue.Queue()
    with (ROOT/"console.log").open("w") as out, process_group(
        ["java","-Duser.language=en","-Xms1G","-Xmx2G",f"-javaagent:meter.jar={seconds}","-jar",jar,"nogui"],cwd=ROOT,
        stdout=subprocess.PIPE,stdin=subprocess.PIPE,stderr=subprocess.STDOUT,text=True) as process:
        def pump():
            for line in process.stdout:
                out.write(line)
                out.flush()
                lines.put(line)
            lines.put(None)
        threading.Thread(target=pump,daemon=True).start()
        def wait_for(token,limit=120):
            deadline=time.monotonic()+limit
            while True:
                line=lines.get(timeout=max(.05,deadline-time.monotonic()))
                if line is None or time.monotonic()>deadline: raise RuntimeError("Missing "+token)
                if token in line: return line
        def send(message):
            print(message,file=process.stdin,flush=True)
        def population():
            send("execute if entity @e[type=minecraft:villager,tag=cfbench]")
            counted=wait_for("Test passed")
            if not re.search(rf"count: {n}\D*$",counted): raise RuntimeError(counted)
        def save():
            send("save-all flush")
            wait_for("Saved the game")
            return folder_size()
        try:
            wait_for("Starting minecraft server version 1.20.1")
            wait_for("Done (")
            send("gamerule doMobSpawning false")
            send("forceload add 1584 1584 1663 1663")
            time.sleep(3)
            for edge in (1585,1662):
                send(f"fill {edge} -60 1585 {edge} -59 1662 stone")
                send(f"fill 1586 -60 {edge} 1661 -59 {edge} stone")
            for i in range(4): wait_for("Successfully filled")
            for i in range(n):
                x,z=[(1590,1590),(1589,1593)][i] if i<2 else (1588+(i-2)%25*3,1600+(i-2)//25*3)
                send(f'summon minecraft:villager {x}.5 -60 {z}.5 {{Silent:1b,Tags:["cfbench"]}}')
            for i in range(n): wait_for("Summoned new")
            time.sleep(3)
            population()
            start=save()
            (ROOT/".measure").touch()
            wait_for("BENCH vanilla ",seconds+60)
            population()
            end=save()
            send("stop")
            if process.wait(timeout=60): raise RuntimeError("Vanilla shutdown")
            return dict(world_start=start,world_end=end,server_sha256=digest(jar))
        finally:
            if process.poll() is None: process.terminate()

def fields(line):
    record={}
    for pair in line.split():
        key,value=pair.split("=",1)
        record[key]=int(value) if re.fullmatch("-?[0-9]+",value) else value
    return record

def parse(text,kind):
    prefix="BENCH "+kind+" "
    lines=[line.partition("[STDOUT]: ")[2] if "[STDOUT]: " in line else line for line in text.splitlines()]
    row,=[fields(line[len(prefix):]) for line in lines if line.startswith(prefix)]
    if kind!="vanilla":
        tag="BENCH_SMOKE " if kind=="gametest" else "QUALITY "
        quality,=[fields(line[len(tag):]) for line in lines if line.startswith(tag)]
        row.update(quality)
    if row["ticks"]<50 or not 0<row["p50_ns"]<=row["p95_ns"]<=row["p99_ns"]:
        raise ValueError("missing timing samples")
    row.update(profile=kind,tps=round(row["ticks"]*1e9/row["wall_ns"],3),
               cpu_cores=round(row["cpu_ns"]/row["wall_ns"],3))
    for k in ["p50","p95","p99"]:
        row[k+"_ms"]=round(row[k+"_ns"]/1e6,4)
    if "world_start" in row: row["world_growth"]=row["world_end"]-row["world_start"]
    return row

def client(source,environment,out):
    """Export measured game frames per elapsed second, grouped by external JVM."""
    meta=json.loads(environment.read_text())
    for key in ("cpu","arch","os","jvm","flags","seed","world","forge","mod_sha256"):
        if key not in meta or meta[key] is None: raise ValueError(key)
    groups={}
    for fields in csv.reader(source.read_text().splitlines()):
        if len(fields)<4 or fields[3]!="WALK_CLOCK": continue
        scenario,cap,delay,_,leg,actual,count,elapsed=fields
        if actual!=delay or min(int(elapsed),int(count))<=0: raise ValueError(fields)
        group=groups.setdefault((scenario,int(cap),int(delay)),{})
        if int(leg) in group: raise ValueError("duplicate leg")
        group[int(leg)]=(int(count),int(elapsed))
    if not groups: raise ValueError("missing WALK_CLOCK")
    rows=[]
    for (scenario,cap,delay),values in groups.items():
        if set(values)!={1,2,3,4}: raise ValueError("missing leg")
        frames,wall=map(sum,zip(*values.values()))
        rows.append(dict(meta,scenario=scenario,n=3 if scenario=="crowd" else 1,cap=cap,
                         delay_ms=delay,frames=frames,wall_ns=wall,fps=round(frames*1e9/wall,2)))
    save(rows,out)

def save(rows,out):
    out.mkdir(exist_ok=True,parents=True)
    keys=list(dict.fromkeys(k for r in rows for k in r))
    with (out/"measurements.csv").open("w",newline="") as dest:
        w=csv.DictWriter(dest,keys,lineterminator="\n")
        w.writeheader()
        w.writerows(rows)
    (out/"measurements.json").write_text(json.dumps(rows,indent=2,ensure_ascii=False)+"\n")

def export(rows,out):
    save(rows,out)
    table=["# Сравнение аппаратных профилей","","| CPU | Профиль | Жители | TPS | MSPT p50 / p95 / p99 | CPU, ядра | Heap peak MiB | GC, мс | Цели | Баланс |",
           "|---|---|---|---|---|---|---|---|---|---|"]
    for r in sorted(rows,key=lambda r:(r["n"],r["profile"])):
        timing=" / ".join(str(r[k+"_ms"]) for k in ("p50","p95","p99"))
        goals=f'{r["completed"]}/{r["goals"]}' if r.get("goals") else "—"
        table.append(f'| {r["cpu"]} | {r["profile"]} | {r["n"]} | {r["tps"]} | {timing} | {r["cpu_cores"]} | {r["heap_peak"]//1048576} | {r["gc_ms"]} | {goals} | {r.get("balance","—")} |')
    (out/"comparison.md").write_text("\n".join(table)+"\n")

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("profile",choices=("short","long","ci","combine","client","routes","concept","sustain","integrity"))
    parser.add_argument("--sizes",type=int,nargs="+",choices=SIZES,default=SIZES)
    parser.add_argument("--modes",nargs="+",choices=("vanilla","idle","active"),default=("vanilla","idle","active"))
    parser.add_argument("--out",type=Path,required=True)
    parser.add_argument("--inputs",nargs="+",type=Path)
    args=parser.parse_args()
    if (args.out/"measurements.json").exists(): raise FileExistsError(args.out)
    if args.profile=="client":
        source,environment=args.inputs
        client(source,environment,args.out)
        return
    if args.profile=="combine":
        if not args.inputs: parser.error("combine requires --inputs")
        export([row for p in args.inputs for row in json.loads(p.read_text())],args.out)
        return
    with lease("benchmark-"+args.profile, exclusive=args.profile in ("long", "sustain")) as trial:
        measure(args, trial["id"])

def measure(args, trial_id):
    if args.profile!="ci":
        run_process(["./gradlew","--no-daemon","--console","plain","assemble","gametestClasses"],check=True)
    machine=dict(metadata(), trial_id=trial_id)
    if args.profile=="ci":
        receipt_file = Path("build/rdi-forge-check.json")
        trial = json.loads(receipt_file.read_text())["run_id"]
        if not re.fullmatch(r"[a-f0-9]{32}", trial):
            raise ValueError("Invalid Forge producer trial ID")
        log = Path("run/rdi-gametest") / trial / "check.log"
        jar, = Path("build/libs").glob("*.jar")
        receipt = verify_forge_receipt(receipt_file, log, jar, log.parent / "junit")
        row=parse(log.read_text(),"gametest")
        row["producer_trial_id"] = receipt["run_id"]
        row.update(machine,world="GameTest isolated 9x9",paced=False)
        print("BENCHMARK_JSON",json.dumps(row,separators=(",",":")))
        export([row],args.out)
        return
    rows=[]
    for n in args.sizes:
        seconds=LONG[n] if args.profile in ("long","sustain") else 23 if args.profile=="routes" else 10
        modes=args.modes
        if args.profile=="concept":
            seconds=16
            series=("bare","trial","class","joint")
            modes=series+series[::-1]
        if args.profile=="integrity":
            seconds=16
            modes=("bare","joint","joint","bare")
        if args.profile=="sustain":
            modes=("joint",)
        if args.profile=="routes":
            modes=("off","on") if SIZES.index(n)%2==0 else ("on","off")
        for kind in modes:
            prepare(kind)
            extra={}
            print("Running",kind,n,seconds,flush=True)
            if kind=="vanilla":
                extra=vanilla(n,seconds)
            else:
                with (ROOT/"console.log").open("w") as dest:
                    run_process(["./gradlew","--no-daemon","--console","plain","-Plab=bench"+kind.title(),f"-Ppopulation={n}",
                                    f"-Pseconds={seconds}","gametestClasses","runServer"],stdout=dest,
                                    stderr=subprocess.STDOUT,check=True,timeout=seconds+240)
            text=(ROOT/"console.log").read_text()
            if kind!="vanilla" and "LAB_RESULT bench "+str(n) not in text: raise RuntimeError("incomplete trial")
            row=parse(text,kind)
            if args.profile=="sustain":
                samples=[fields(line.removeprefix("PROGRESS ")) for line in text.splitlines() if line.startswith("PROGRESS ")]
                args.out.mkdir(exist_ok=True,parents=True)
                (args.out/f"progress-{n}.json").write_text(json.dumps(samples,indent=2)+"\n")
            if row.get("n",n)!=n: raise ValueError("population mismatch")
            row.update(machine,**extra,n=n,seed=23456,world="flat plains 4 layers, peaceful, no structures, view=3 simulation=3",
                       requested_s=seconds,paced=True)
            if kind=="vanilla":
                row.update(forge=None,mod_sha256=None,active=0,world_growth=row["world_end"]-row["world_start"])
            print(kind,n,row["tps"],row["p95_ms"],"balance",row.get("balance"),flush=True)
            rows.append(row)
            export(rows,args.out)
            if row.get("balance",0)!=0: raise RuntimeError("fixture imbalance")

if __name__=="__main__":
    main()
