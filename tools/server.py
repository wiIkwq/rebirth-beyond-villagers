"""Run a private, local dedicated server. Only disposable run/ fixtures are used."""
from pathlib import Path
import subprocess, time, sys, threading, queue

def serve(kind, commands, label):
    directory = Path("run") / kind
    config = (directory/"server.properties").read_text().splitlines()
    if "server-ip=127.0.0.1" not in config:
        raise RuntimeError("Use a loopback test server")
    args = ["java", "-Xms1G", "-Xmx2G", "-javaagent:../sample.jar"]
    args += ["-jar","server.jar"] if kind=="vanilla" else [
        "@libraries/net/minecraftforge/forge/1.20.1-47.4.28/unix_args.txt"]
    q = queue.Queue()
    with (directory/(label+".log")).open("w") as log, subprocess.Popen(
            args+["nogui"], cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, text=True) as p:
        def capture():
            for s in p.stdout:
                log.write(s)
                log.flush()
                q.put(s)
            q.put(None)
        threading.Thread(target=capture,daemon=True).start()
        try:
            deadline=time.monotonic()+120
            while True:
                line=q.get(timeout=max(0.1,deadline-time.monotonic()))
                if line is None: raise RuntimeError("Startup failed, see "+log.name)
                if 'Done (' in line: break
            for wait, command in commands:
                time.sleep(wait)
                print(command,file=p.stdin,flush=True)
            print("stop",file=p.stdin,flush=True)
            if p.wait(timeout=60): raise RuntimeError(log.name)
        finally:
            if p.poll() is None: p.terminate()

if __name__=="__main__":
    serve(sys.argv[1],[(19,"save-all flush")],sys.argv[2])
