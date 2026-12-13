"""Verify the actual remapped archive, including absence of any other source set."""
import hashlib
import json
from pathlib import Path
import re
import tomllib
import zipfile

props = dict(line.split("=", 1) for line in Path("gradle.properties").read_text().splitlines() if "=" in line)
mod, version = props["mod_id"], props["mod_version"]
assert re.fullmatch(r"(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)-alpha(?:\.(0|[1-9]\d*))?", version)
jar = Path("build/libs", f"{mod}-{version}.jar")
assert list(jar.parent.glob("*.jar")) == [jar]
expected = set()
for folder in ("build/classes/java/domain", "build/classes/java/main", "build/resources/main"):
    root = Path(folder)
    expected.update(p.relative_to(root).as_posix() for p in root.rglob("*") if p.is_file())
prefix = "dev/rebirth/beyondvillagers/"
required = {"META-INF/mods.toml", "pack.mcmeta", f"data/{mod}/fkb/catalog.json"}
assert {name for name in expected if not name.endswith(".class")} == required
with zipfile.ZipFile(jar) as z:
    actual = [n for n in z.namelist() if not n.endswith("/")]
    assert len(actual) == len(set(actual)) and z.testzip() is None
    assert set(actual) == expected | {"META-INF/MANIFEST.MF"}, set(actual) ^ expected
    mod_data = tomllib.loads(z.read("META-INF/mods.toml").decode())
    assert len(mod_data["mods"]) == 1 and mod_data["mods"][0]["modId"] == mod
    assert mod_data["mods"][0]["version"] == version and mod_data["license"] == "All Rights Reserved"
    assert f"Implementation-Version: {version}" in z.read("META-INF/MANIFEST.MF").decode().splitlines()
    assert json.loads(z.read("pack.mcmeta"))["pack"]["pack_format"] == 15
    catalog = json.loads(z.read(f"data/{mod}/fkb/catalog.json"))
    assert catalog["version"] == 1 and catalog["items"]
    assert len(set(catalog["items"])) == len(catalog["items"])
    for name in ("RebirthBeyondVillagers", "client/ObserverClient", "foundation/AgentView", "perception/Avs"):
        assert prefix + name + ".class" in actual
    assert re.search(rb'm_\d+_', z.read(prefix + "Fundamentals.class")), "missing SRG remapping"
    for name in actual:
        if not name.endswith(".class"):
            continue
        data = z.read(name)
        assert name.startswith(prefix) and not re.search(r'(Smoke|Tests|Trial|ProbeMob|LauncherTest|Lab)\b', name)
        assert b'rebirth.lab' not in data and b'.inject-' not in data
        if not name.startswith(prefix + "client/"):
            assert b"net/minecraft/client/" not in data and (prefix+"client/").encode() not in data, name
        if name.startswith((prefix+"foundation/", prefix+"perception/")):
            assert b"net/minecraft" not in data, name
digest = hashlib.sha256(jar.read_bytes()).hexdigest()
line = f"{digest}  {jar.name}\n"
jar.with_suffix(".jar.sha256").write_text(line)
print(line, end="")
