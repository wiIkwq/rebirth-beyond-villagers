#!/usr/bin/env python3
"""Capture and recheck the revision and input files of a verification receipt."""
import argparse
import hashlib
import json
import os
import re
from pathlib import Path
import stat
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
FORGE_INPUTS = ("src", "tools", "gradle", "gradlew", "gradle.properties", "build.gradle", "settings.gradle")
FORGE_ENVIRONMENT = "Java 17, Forge 47.4.28"


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT)


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def inputs(paths):
    if not paths:
        raise ValueError("At least one dependency is required")
    dependencies = {}
    for raw in sorted(set(paths)):
        path = Path(raw)
        if path.is_absolute() or ".." in path.parts or raw.startswith(":"):
            raise ValueError(f"Expected a literal repository-relative path: {raw}")
        spec = f":(literal){path.as_posix()}"
        names = git("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", spec)
        names = sorted(set(filter(None, names.split(b"\0"))))
        if not names:
            raise ValueError(f"No tracked or non-ignored sources under {raw}")
        for name in names:
            relative = Path(os.fsdecode(name))
            full = ROOT / relative
            if full.resolve() != full:
                raise ValueError(f"Linked dependency: {relative}")
            if full.exists() and not full.is_file():
                raise ValueError(f"Not a regular dependency: {relative}")
            dependencies[relative.as_posix()] = {
                "sha256": digest(full),
                "executable": bool(full.stat().st_mode & stat.S_IXUSR),
            } if full.exists() else None
    return dependencies


def artifacts(paths):
    results = {}
    for path in paths:
        if path.name in results:
            raise ValueError(f"Duplicate artifact basename: {path.name}")
        results[path.name] = digest(path)
    return results


def describe(base, dependency_roots):
    revision = git("rev-parse", "--verify", "--end-of-options", base + "^{commit}").decode().strip()
    tree_status = git("status", "--porcelain=v1", "-z", "--untracked-files=all")
    return dict(
        schema=1, base_sha=revision,
        head_sha=git("rev-parse", "HEAD").decode().strip(),
        worktree=Path(git("rev-parse", "--absolute-git-dir").decode().strip()).name,
        working_tree_status=[os.fsdecode(line) for line in tree_status.split(b"\0") if line],
        dependency_roots=list(dependency_roots), dependencies=inputs(dependency_roots),
    )


def emit(record):
    print(json.dumps(record, ensure_ascii=True, indent=2, sort_keys=True))


def capture(args):
    record = describe(args.base, args.dependency)
    record.update(evidence_id=args.id, task_id=args.task, command=args.command,
                  environment=args.environment, result=args.result,
                  artifact_sha256=artifacts(args.artifact), run_id=args.run_id,
                  location=args.location, limitations=args.limit)
    emit(record)


def check_forge_sources():
    # Java and Gradle discover sources independently of Git's ignore rules.
    if git("ls-files", "--others", "--ignored", "--exclude-standard", "-z", "--", "src"):
        raise ValueError("Ignored files under the Forge source tree")


def forge_start(args):
    check_forge_sources()
    record = describe("HEAD", FORGE_INPUTS)
    record.update(evidence_id="GAME-REGRESSION", task_id="FORGE-CHECK", command=args.command,
                  environment=FORGE_ENVIRONMENT, result="PENDING", artifact_sha256={},
                  run_id=args.run_id, location=f"run/rdi-gametest/{args.run_id}/check.log",
                  limitations="Managed Forge check in the recorded workspace")
    emit(record)


def validate_forge_producer(record, expected_result):
    if (record["evidence_id"] != "GAME-REGRESSION" or record["task_id"] != "FORGE-CHECK"
            or record["result"] != expected_result
            or record["dependency_roots"] != list(FORGE_INPUTS)
            or not re.fullmatch(r"[a-f0-9]{32}", record["run_id"] or "")):
        raise ValueError("Incomplete or unsuccessful managed Forge producer receipt")


def forge_artifacts(log, jar, junit):
    reports = sorted(junit.glob("TEST-*.xml"))
    if not reports:
        raise ValueError("Missing JUnit reports from this Forge trial")
    return [log, jar, *reports]


def forge_finish(args):
    check_forge_sources()
    record = verify_receipt(args.record, [])
    validate_forge_producer(record, "PENDING")
    if record["run_id"] != args.run_id:
        raise ValueError("Forge receipt belongs to another trial")
    artifact_sha256 = artifacts(forge_artifacts(args.log, args.jar, args.junit))
    if artifact_sha256[args.log.name] != args.log_sha256:
        raise ValueError("Forge log changed during validation")
    record.update(result="PASS", artifact_sha256=artifact_sha256)
    emit(record)


def verify_forge_receipt(path, log, jar, junit):
    from engineering.execution import forge_completion_path

    check_forge_sources()
    record = verify_receipt(path, forge_artifacts(log, jar, junit))
    validate_forge_producer(record, "PASS")
    try:
        stamp = json.loads(forge_completion_path().read_text(encoding="utf-8"))
    except FileNotFoundError as error:
        raise ValueError("No completed managed Forge execution for this worktree") from error
    if stamp != {"run_id": record["run_id"], "head_sha": record["head_sha"],
                 "receipt_sha256": digest(path)}:
        raise ValueError("Forge receipt does not match the completed managed execution")
    return record


def verify_receipt(path, artifact_paths):
    record = json.loads(path.read_text(encoding="utf-8"))
    if record["schema"] != 1:
        raise ValueError("Unsupported evidence schema")
    stale = []
    if record["head_sha"] != git("rev-parse", "HEAD").decode().strip():
        stale.append("HEAD changed")
    actual = inputs(record["dependency_roots"])
    if record["dependencies"] != actual:
        stale.append("Dependency set or content changed")
    if record["artifact_sha256"] != artifacts(artifact_paths):
        stale.append("Artifact changed, missing, or unrecorded")
    if stale:
        raise ValueError("; ".join(stale))
    return record


def check(args):
    record = verify_receipt(args.record, args.artifact)
    print(f"Current revision and declared inputs: {record['evidence_id']}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="operation", required=True)
    create = commands.add_parser("capture")
    create.add_argument("task")
    create.add_argument("id")
    create.add_argument("base")
    for key in ("command", "environment", "result", "location", "limit"):
        create.add_argument(f"--{key}", required=True)
    create.add_argument("--dependency", action="append", required=True)
    create.add_argument("--artifact", type=Path, action="append", default=[])
    create.add_argument("--run-id")
    verify = commands.add_parser("check")
    verify.add_argument("record", type=Path)
    verify.add_argument("--artifact", type=Path, action="append", default=[])
    start = commands.add_parser("forge-start")
    start.add_argument("run_id")
    start.add_argument("command")
    finish = commands.add_parser("forge-finish")
    finish.add_argument("record", type=Path)
    finish.add_argument("run_id")
    finish.add_argument("log", type=Path)
    finish.add_argument("jar", type=Path)
    finish.add_argument("--log-sha256", required=True)
    finish.add_argument("--junit", type=Path, required=True)
    args = parser.parse_args()
    handlers = {"capture": capture, "check": check, "forge-start": forge_start, "forge-finish": forge_finish}
    handlers[args.operation](args)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, subprocess.CalledProcessError) as error:
        sys.exit(str(error))
