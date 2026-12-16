#!/usr/bin/env python3
"""Validate the current Master Plan structure, Skills, and local links."""
import hashlib
import subprocess
import re
from collections import Counter
from pathlib import Path
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
ORIGINAL = DOCS / "Rebirth_Master_Plan_v10.md"
BASE_SHA256 = "dbc11af9d4c7ca24ad6d2494ee3d35e56cadac8c3b14a9577655a0294e75197f"
SKILLS = ("rebirth-develop", "rebirth-debug", "rebirth-review")


def read(path):
    return path.read_text(encoding="utf-8")


def anchors(markdown):
    found = set(re.findall(r'<a id="([^"]+)"', markdown))
    counts = Counter()
    for heading in re.findall(r"(?m)^#{1,6} +(.+?) *#* *$", markdown):
        slug = re.sub(r"[^\w\- ]", "", heading.lower()).replace(" ", "-")
        seen = counts[slug]
        counts[slug] += 1
        found.add(f"{slug}-{seen}" if seen else slug)
    return found


def check_links(paths):
    errors = []
    total = 0
    for path in paths:
        for link in re.findall(r"(?<!!)\[[^\]\n]+\]\(([^\s\n)]+)\)", read(path)):
            parsed = urlsplit(link)
            if parsed.scheme or parsed.netloc:
                continue
            total += 1
            target = (path.parent / unquote(parsed.path)).resolve() if parsed.path else path
            if not target.exists():
                errors.append(f"{path.relative_to(ROOT)}: missing {link}")
            elif parsed.fragment and target.suffix == ".md" and unquote(parsed.fragment) not in anchors(read(target)):
                errors.append(f"{path.relative_to(ROOT)}: missing anchor {link}")
    assert not errors, "\n".join(errors)
    return total


def check_plan(plan, specifications, scenarios):
    index = read(plan)
    owners = {}
    identifiers = {"INV": set(), "Q": set(), "T": set()}
    for path in specifications:
        markdown = read(path)
        targets = anchors(markdown)
        for entry in re.findall(r"(?m)^## (R-\d+|\d+)\.", markdown):
            assert entry not in owners, f"Duplicate plan entry {entry}"
            owners[entry] = path
            options = (
                [entry.lower()] if entry.startswith("R-")
                else [f"section-{entry}", f"v10-{entry}"]
            )
            assert any(
                target in targets and (
                    path == plan or f"]({path.relative_to(DOCS).as_posix()}#{target})" in index
                )
                for target in options
            ), f"Missing plan route for {entry} in {path.name}"
        for key in re.findall(r"(?m)^\| ((?:INV|Q|T)-\d+) \|", markdown):
            group = identifiers[key.split("-")[0]]
            assert key not in group, f"Duplicate requirement {key}"
            group.add(key)

    assert "R-01" in owners and all(identifiers.values()), "Missing core plan structure"
    mapped = re.findall(r"(?m)^\|[^|\n]+\|([^|\n]+)\|", read(scenarios))
    covered = set(re.findall(r"\bT-\d+\b", " ".join(mapped)))
    tests = identifiers["T"]
    assert covered == tests, (
        f"Test mapping differs. Missing: {sorted(tests - covered)}. Unknown: {sorted(covered - tests)}"
    )
    return owners


def hygiene():
    # Only tracked inputs. Never echo file contents or matched credentials.
    records = subprocess.check_output(["git", "ls-files", "-s", "-z"], cwd=ROOT).split(b"\0")
    secret = re.compile(rb"-----BEGIN (?:RSA |OPENSSH |EC |DSA )?PRIVATE KEY-----|gh[pousr]_[A-Za-z0-9]{36,}|github_pat_[A-Za-z0-9_]{70,}|AKIA[A-Z0-9]{16}")
    for record in filter(None, records):
        meta, name = record.split(b"\t", 1)
        path = Path(name.decode())
        file = ROOT / path
        if meta.startswith(b"120000") or file.is_symlink() or ROOT not in file.resolve().parents:
            raise ValueError("tracked symlink or path escape")
        if path.parts[0] in {"run","build",".work",".gradle","saves","mods","logs"} or (
                path.suffix.lower() in {".pem",".keystore",".key",".p12",".jks",".hprof",".pending",".mca",".zip",".dat",".jar"}
                and name != b"gradle/wrapper/gradle-wrapper.jar") or path.name.startswith(".env"):
            raise ValueError(f"unsafe tracked path {path}")
        if file.is_file() and secret.search(file.read_bytes()):
            raise ValueError("potential credential in tracked data")


def main():
    hygiene()
    assert hashlib.sha256(ORIGINAL.read_bytes()).hexdigest() == BASE_SHA256, "v10 changed"
    plan = DOCS / "MASTER_PLAN.md"
    acceptance = DOCS / "testing/ACCEPTANCE.md"
    implementation = DOCS / "architecture/IMPLEMENTATION.md"
    modules = sorted(set((DOCS / "architecture").glob("*.md")) - {implementation})
    history = DOCS / "decisions/HISTORY.md"
    scenarios = DOCS / "testing/SCENARIOS.md"
    owners = check_plan(plan, [plan, acceptance, *modules], scenarios)
    skills = [ROOT / ".agents/skills" / name / "SKILL.md" for name in SKILLS]
    for name, path in zip(SKILLS, skills):
        assert re.match(rf"^---\nname: {name}\ndescription: [^\n]+\n---\n", read(path)), path
    paths = [
        ROOT / "README.md", ROOT / "GUIDE.md", ROOT / "AGENTS.md", *skills, plan, *modules,
        implementation, history, acceptance, scenarios,
        DOCS / "testing/MIGRATION.md", DOCS / "CURRENT_TASK.md", DOCS / "PROJECT_STATE.md",
        DOCS / "HANDOFF.md", DOCS / "LOG.md", DOCS / "OPEN.md", DOCS / "REPORT.md",
        DOCS / "proposals/MASTER_PLAN_V11_PROPOSED_CHANGES.md",
    ]
    links = check_links(list(dict.fromkeys([*paths, *sorted((DOCS / "results/041").glob("*.md")), *sorted((DOCS / "results/readiness").glob("*.md")), *sorted((DOCS / "results/cognitive").glob("*.md"))])))
    print(f"v10 unchanged; {len(owners)} plan entries; {links} local links; {len(skills)} skills")


if __name__ == "__main__":
    main()
