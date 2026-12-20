"""Set up empty local test directories. Do not accept a licence or install a server."""
from pathlib import Path
from engineering.execution import lease
import json

layers=[{"block":"minecraft:"+block,"height":n} for block,n in
        [("bedrock",1),("dirt",2),("grass_block",1)]]
properties="""server-ip=127.0.0.1
server-port=0
level-type=minecraft:flat
level-seed=23456
generate-structures=false
view-distance=3
simulation-distance=3
spawn-protection=0
sync-chunk-writes=true
difficulty=peaceful
max-players=1
"""
def main():
    for name in ("lab","vanilla","control","forge","server","gameTestServer","terrain"):
        base=Path("run")/name
        if base.exists():
            print("Preserved existing",base)
            continue
        base.mkdir(parents=True)
        (base/"defaultconfigs").mkdir()
        (base/"defaultconfigs"/"forge-server.toml").write_text("[server]\nadvertiseDedicatedServerToLan = false\n")
        settings=json.dumps(dict(biome="minecraft:plains",layers=layers))
        (base/"server.properties").write_text(properties+"generator-settings="+settings+
            "\nenable-jmx-monitoring="+str(name not in ("server","lab","gameTestServer")).lower()+"\n")
        if name=="terrain":
            (base/"server.properties").write_text(properties.replace("minecraft:flat","minecraft:normal").replace("generate-structures=false","generate-structures=true"))
        if name in ("lab","terrain"):
            (base/".disposable").touch()

if __name__ == "__main__":
    with lease("prepare"):
        main()
