#!/usr/bin/env python3
"""Check the v10 → v11 migration and local documentation links."""
import hashlib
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


def sections(markdown):
    return {
        match[1]: match[0].rstrip().removesuffix("\n---").rstrip()
        for match in re.finditer(r"(?ms)^## (\d\d)\..*?(?=^## |\Z)", markdown)
    }


def contracts(markdown, heading):
    return re.findall(
        rf"(?ms)^{heading} (R-\d{{2}})\.(.*?)(?=^#{{1,3}} |^<a id=|\Z)",
        markdown,
    )


def rows(markdown, prefix):
    return re.findall(rf"(?m)^\| {prefix}-\d+ \|.*$", markdown)


def replace_paragraph(text, start):
    return re.sub(rf"(?m)^{re.escape(start)}[^\n]*", "<revised>", text, count=1)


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


def main():
    assert hashlib.sha256(ORIGINAL.read_bytes()).hexdigest() == BASE_SHA256, "v10 changed"
    source = sections(read(ORIGINAL))
    plan = DOCS / "MASTER_PLAN.md"
    acceptance = DOCS / "testing/ACCEPTANCE.md"
    modules = sorted((DOCS / "architecture").glob("*.md"))
    modules.remove(DOCS / "architecture/IMPLEMENTATION.md")
    history = DOCS / "decisions/HISTORY.md"
    index = read(plan)
    plan_sections = {}
    for path in [plan, acceptance, *modules, history]:
        markdown = read(path)
        for key, block in sections(markdown).items():
            assert key not in plan_sections, f"Duplicate section {key}"
            assert f'<a id="v10-{key}"></a>' in markdown, f"Missing stable anchor {key}"
            if path != plan and path != history:
                route = f"]({path.relative_to(DOCS)}#v10-{key})"
                assert route in index, f"Section {key} is missing from the plan's map"
            plan_sections[key] = re.sub(r'\s*<a id="[^"]+"></a>\s*$', "", block).rstrip()

    required = {f"{n:02}" for n in range(1, 25)} | {"26"}
    assert required == plan_sections.keys(), "Section inventory differs"
    for key in sorted(required):
        old, new = source[key], plan_sections[key]
        if key == "22":
            old = replace_paragraph(old, "🟢 Phase 00")
            new = replace_paragraph(new, "🟢 Phase 00")
        assert old == new, f"Content differs in section {key}"

    old_contracts = dict(contracts(source["00"], "###"))
    pairs = []
    for path in [*modules, acceptance]:
        for key, body in contracts(read(path), "##"):
            route = f"]({path.relative_to(DOCS)}#{key.lower()})"
            assert route in index, f"Contract {key} is missing from the plan's map"
            pairs.append((key, body))
    new_contracts = dict(pairs)
    assert set(new_contracts) == set(old_contracts) and len(pairs) == 17
    for key in sorted(old_contracts):
        old, new = old_contracts[key].strip(), new_contracts[key].strip()
        if key == "R-01":
            old = replace_paragraph(old, "Приоритет при чтении")
            new = replace_paragraph(new, "После утверждения v11")
        if key == "R-15":
            old = old.replace(" Сейчас реализация не начата.", "")
        if key == "R-16":
            old = old.replace("Все тесты ниже запланированы; запусков игрового кода ещё не было. ", "")
        if key == "R-17":
            old = replace_paragraph(old, "Документация: один")
            new = replace_paragraph(new, "У каждого требования один владелец")
            old = old.removesuffix("\n\n---").rstrip()
        assert old == new, f"Content differs in contract {key}"

    for prefix, count in (("INV", 12), ("Q", 30), ("T", 30)):
        before = rows(source["00"], prefix)
        after = [row for path in [*modules, acceptance] for row in rows(read(path), prefix)]
        assert len(before) == count and sorted(before) == sorted(after), f"{prefix} inventory differs"
    decisions = set(re.findall(r"D-\d{3}", plan_sections["23"]))
    assert {f"D-{n:03}" for n in range(1, 111)} <= decisions
    scenarios = DOCS / "testing/SCENARIOS.md"
    assert set(re.findall(r"T-\d{2}", read(scenarios))) == {f"T-{n:02}" for n in range(1, 31)}
    skills = [ROOT / ".agents/skills" / name / "SKILL.md" for name in SKILLS]
    for name, path in zip(SKILLS, skills):
        assert re.match(rf"^---\nname: {name}\ndescription: [^\n]+\n---\n", read(path)), path
    paths = [
        ROOT / "README.md", ROOT / "AGENTS.md", *skills, plan, *modules,
        DOCS / "architecture/IMPLEMENTATION.md", history, acceptance, scenarios,
        DOCS / "testing/MIGRATION.md", DOCS / "CURRENT_TASK.md", DOCS / "PROJECT_STATE.md",
        DOCS / "HANDOFF.md", DOCS / "LOG.md", DOCS / "OPEN.md", DOCS / "REPORT.md",
        DOCS / "proposals/MASTER_PLAN_V11_PROPOSED_CHANGES.md",
    ]
    links = check_links(paths)
    print(f"v10 unchanged; 17 contracts, 22 chapters, 12 INV, 110 D, 30 Q, 30 T; {links} local links; 3 skills")


if __name__ == "__main__":
    main()
