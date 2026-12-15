"""Enforce the acyclic domain package graph in imports and compiled classes."""
from pathlib import Path
import re
import subprocess

root = "dev.rebirth.beyondvillagers."
allowed = {"foundation": set(), "perception": {"foundation"}, "awake": {"foundation", "perception"}}


def check(source, target):
    if source != target and target not in allowed[source]:
        raise ValueError(f"forbidden domain dependency {source} -> {target}")


for path in Path("src/domain/java").rglob("*.java"):
    text = path.read_text()
    package = re.search(r"^package (.+);", text, re.M)[1].removeprefix(root)
    if package not in allowed:
        raise ValueError(path)
    for target in re.findall(r"^import (?:static )?dev\.rebirth\.beyondvillagers\.(\w+)", text, re.M):
        check(package, target)

output = subprocess.check_output(["jdeps", "-verbose:package", "-filter:package", "build/classes/java/domain"], text=True)
edges = [(s, t) for s, t in re.findall(r"^\s+(\S+)\s+->\s+(\S+)", output, re.M) if t.startswith(root)]
if not edges:
    raise ValueError("empty dependency report")
for source, target in edges:
    check(source.removeprefix(root), target.removeprefix(root))
print(f"domain dependency graph OK ({len(edges)} edges)")
