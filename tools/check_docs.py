#!/usr/bin/env python3
"""Validate the current Master Plan structure, Skills, and local links."""
import hashlib
import json
import shlex
import tomllib
import subprocess
import re
from collections import Counter
from pathlib import Path
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
ORIGINAL = DOCS / "Rebirth_Master_Plan_v10.md"
BASE_SHA256 = "dbc11af9d4c7ca24ad6d2494ee3d35e56cadac8c3b14a9577655a0294e75197f"
ENGINEERING = DOCS / "engineering"
REQUIRED_SKILLS = {"rebirth-develop", "rebirth-debug", "rebirth-review"}
STATES = {"CONCEPT_APPROVED", "SPECIFIED", "IMPLEMENTED", "VERIFIED", "PARTIAL", "BLOCKED", "UNVERIFIED"}
TASK_SCALARS = {"id", "level", "base_sha", "objective", "role", "status", "next_step"}
TASK_LISTS = {
    "scope", "context", "allowed_changes", "constraints", "dependencies", "acceptance",
    "verification", "resources", "deliverables", "stop_conditions", "changed_files",
    "decisions", "results", "open_issues", "blockers",
}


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


def check_rdi():
    names = {"default", "worker", "explorer"}
    files = sorted((ROOT / ".codex/agents").glob("*.toml"))
    assert files, "Missing RDI agent configurations"
    for path in files:
        agent = tomllib.loads(read(path))
        assert agent.keys() == {"name", "description", "developer_instructions"}, path
        assert all(isinstance(value, str) and value.strip() for value in agent.values()), path
        name = agent["name"]
        assert name == path.stem and re.fullmatch(r"[a-z][a-z0-9-]+", name), path
        assert name not in names, f"Conflicting agent name {name}"
        assert f"`{name}`" in read(ENGINEERING / "AGENT_REGISTRY.md"), name
        names.add(name)
    assert tomllib.loads(read(ROOT / ".codex/config.toml")) == {"agents": {"enabled": True}}
    hooks = json.loads(read(ROOT / ".codex/hooks.json"))["hooks"]
    assert list(hooks) == ["SessionStart"], "Review changes to the hook surface"
    matcher, = hooks["SessionStart"]
    handler, = matcher["hooks"]
    assert matcher["matcher"] == "startup|resume|compact"
    assert handler["type"] == "command" and handler["timeout"] == 3
    shell = shlex.split(handler["command"])
    assert len(shell) == 4 and shell[:3] == ["python3", "-I", "-c"]
    assert shlex.join(shell) == handler["command"], "Expected a single inline hook command"
    compile(shell[-1], "SessionStart hook", "exec")
    check_tasks(json.loads(read(ENGINEERING / "task.json")))
    check_identifiers(ENGINEERING / "CONTRACTS.md", "RDI-C", 5, r"^## ")
    check_identifiers(ENGINEERING / "ACCEPTANCE.md", "RDI-AB-T", 16, r"^\| ")
    check_identifiers(ENGINEERING / "ACCEPTANCE.md", "RDI-AUD-", 15, r"^\| ")
    return len(files)


def check_identifiers(path, prefix, count, lead):
    actual = re.findall(rf"(?m){lead}({prefix}\d{{2}})\b", read(path))
    expected = [f"{prefix}{number:02d}" for number in range(1, count + 1)]
    assert sorted(actual) == expected, f"Missing or duplicate IDs in {path.name}: {prefix}"


def check_tasks(record):
    assert record["schema"] == 1
    tasks = {}
    for task in record["tasks"]:
        task_id = task["id"]
        assert re.fullmatch(r"RDI-[A-Z0-9-]+", task_id) and task_id not in tasks, task_id
        assert task.keys() == TASK_SCALARS | TASK_LISTS | {"parent"}, task_id
        assert all(isinstance(task[key], str) and task[key].strip() for key in TASK_SCALARS), task_id
        for key in TASK_LISTS:
            value = task[key]
            assert isinstance(value, list) and all(isinstance(item, str) and item.strip() for item in value), (task_id, key)
        assert re.fullmatch(r"[0-9a-f]{40}", task["base_sha"]), task_id
        assert task["status"] in STATES, task_id
        assert task["level"] in {"initiative", "milestone", "work-package", "task", "subtask", "verification"}, task_id
        tasks[task_id] = task
    assert sum(task["parent"] is None for task in tasks.values()) == 1
    visited, active = set(), set()

    def visit(task_id):
        assert task_id in tasks and task_id not in active, f"Missing task or cycle at {task_id}"
        if task_id in visited:
            return
        active.add(task_id)
        task = tasks[task_id]
        related = task["dependencies"] + ([task["parent"]] if task["parent"] is not None else [])
        assert len(related) == len(set(related)), task_id
        for reference in related:
            visit(reference)
        active.remove(task_id)
        visited.add(task_id)

    for task_id in tasks:
        visit(task_id)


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
    skills = sorted((ROOT / ".agents/skills").glob("*/SKILL.md"))
    assert REQUIRED_SKILLS <= {path.parent.name for path in skills}, "Missing required Rebirth skills"
    agents = check_rdi()
    for path in skills:
        name = path.parent.name
        assert re.match(rf"^---\nname: {name}\ndescription: [^\n]+\n---\n", read(path)), path
    paths = [
        *sorted(ENGINEERING.rglob("*.md")), ROOT / "README.md", ROOT / "GUIDE.md", ROOT / "AGENTS.md", *skills, plan, *modules,
        implementation, history, acceptance, scenarios,
        DOCS / "testing/MIGRATION.md", DOCS / "CURRENT_TASK.md", DOCS / "PROJECT_STATE.md",
        DOCS / "HANDOFF.md", DOCS / "LOG.md", DOCS / "OPEN.md", DOCS / "REPORT.md",
        DOCS / "proposals/MASTER_PLAN_V11_PROPOSED_CHANGES.md",
    ]
    links = check_links(list(dict.fromkeys([*paths, *sorted((DOCS / "results/041").glob("*.md")), *sorted((DOCS / "results/readiness").glob("*.md")), *sorted((DOCS / "results/cognitive").glob("*.md"))])))
    print(f"v10 unchanged; {len(owners)} plan entries; {links} local links; {len(skills)} skills; {agents} custom agents")


if __name__ == "__main__":
    main()
