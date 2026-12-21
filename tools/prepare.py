"""Set up empty local test directories. Do not accept a licence or install a server."""
from pathlib import Path
import json
import sys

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
def prepare_fixture(base, name):
    base.mkdir(parents=True)
    (base/"defaultconfigs").mkdir()
    (base/"defaultconfigs"/"forge-server.toml").write_text("[server]\nadvertiseDedicatedServerToLan = false\n")
    settings=json.dumps(dict(biome="minecraft:plains",layers=layers))
    config=properties+"generator-settings="+settings+(
        "\nenable-jmx-monitoring="+str(name not in ("server","lab","gameTestServer")).lower()+"\n")
    if name=="terrain":
        config=properties.replace("minecraft:flat","minecraft:normal").replace("generate-structures=false","generate-structures=true")
    (base/"server.properties").write_text(config)
    if name in ("lab","terrain","gameTestServer"):
        (base/".disposable").touch()


def main():
    for name in ("lab","vanilla","control","forge","server","gameTestServer","terrain"):
        base=Path("run")/name
        if base.exists():
            print("Preserved existing",base)
            continue
        prepare_fixture(base, name)


if __name__ == "__main__":
    from engineering.execution import lease

    if sys.argv[1:]:
        raise SystemExit("Use python3 tools/prepare.py at the checkout root")
    with lease("prepare"):
        main()
