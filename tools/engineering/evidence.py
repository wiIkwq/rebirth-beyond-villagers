#!/usr/bin/env python3
"""Capture and recheck the revision and input files of a verification receipt."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import stat
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]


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


def capture(args):
    revision = git("rev-parse", "--verify", "--end-of-options", args.base + "^{commit}").decode().strip()
    tree_status = git("status", "--porcelain=v1", "-z", "--untracked-files=all")
    record = dict(
        schema=1, evidence_id=args.id, task_id=args.task, base_sha=revision,
        head_sha=git("rev-parse", "HEAD").decode().strip(),
        worktree=Path(git("rev-parse", "--absolute-git-dir").decode().strip()).name,
        working_tree_status=[os.fsdecode(line) for line in tree_status.split(b"\0") if line],
        dependency_roots=args.dependency, dependencies=inputs(args.dependency),
        command=args.command, environment=args.environment, result=args.result,
        artifact_sha256=artifacts(args.artifact), run_id=args.run_id,
        location=args.location, limitations=args.limit,
    )
    print(json.dumps(record, ensure_ascii=True, indent=2, sort_keys=True))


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
    args = parser.parse_args()
    (capture if args.operation == "capture" else check)(args)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, subprocess.CalledProcessError) as error:
        sys.exit(str(error))
