#!/usr/bin/env python3
"""Serialize managed fixture/build jobs and retain a receipt after interruption."""
import argparse
from contextlib import contextmanager
import fcntl
import hashlib
import json
import os
from pathlib import Path
import signal
import stat
import subprocess
import sys
from uuid import uuid4

ROOT = Path(__file__).resolve().parents[2]


def git(*args, cwd=ROOT):
    return subprocess.check_output(["git", *args], cwd=cwd, text=True).strip()


def state_root():
    common = Path(git("rev-parse", "--path-format=absolute", "--git-common-dir"))
    state = common / "rdi-execution"
    state.mkdir(exist_ok=True, mode=0o700)
    return state


def worktree_key(root):
    return hashlib.sha256(os.fsencode(root)).hexdigest()[:24]


@contextmanager
def locked(path, mode):
    with path.open("a") as fd:
        try:
            fcntl.flock(fd, mode | fcntl.LOCK_NB)
        except BlockingIOError as error:
            raise RuntimeError(f"RDI environment busy ({path.name})") from error
        yield


def validate_directories(root=ROOT):
    def cannot_read(error):
        raise RuntimeError(f"Cannot inspect execution directory: {error.filename}") from error

    mutated = [root / name for name in ("run", "build", ".gradle")]
    for target in mutated:
        try:
            mode = target.lstat().st_mode
        except FileNotFoundError:
            continue
        if stat.S_ISLNK(mode):
            raise RuntimeError(f"Refuse linked execution path: {target.relative_to(root)}")
        if not stat.S_ISDIR(mode):
            raise RuntimeError(f"Expected an execution directory: {target.relative_to(root)}")
        for folder, directories, files in os.walk(target, followlinks=False, onerror=cannot_read):
            for name in directories + files:
                path = Path(folder) / name
                if path.is_symlink():
                    raise RuntimeError(f"Refuse linked execution path: {path.relative_to(root)}")


@contextmanager
def lease(label, exclusive=False):
    if Path.cwd().resolve() != ROOT:
        raise RuntimeError("Run this tool at the worktree root")
    state = state_root()
    key = worktree_key(ROOT)
    with locked(state / "repository.lock", fcntl.LOCK_EX if exclusive else fcntl.LOCK_SH):
        with locked(state / f"{key}.lock", fcntl.LOCK_EX):
            # An abandoned exclusive trial also blocks other worktrees.
            abandoned = [state / f"{key}.pending", state / "exclusive.pending"]
            if exclusive:
                abandoned.extend(state.glob("*.pending"))
            for receipt in abandoned:
                if receipt.exists():
                    raise RuntimeError(f"RDI interrupted execution: inspect and archive {receipt}")
            validate_directories()
            receipt = state / ("exclusive.pending" if exclusive else f"{key}.pending")
            record = dict(id=uuid4().hex, pid=os.getpid(), checkout=str(ROOT),
                          sha=git("rev-parse", "HEAD"), label=label)
            with receipt.open("x", encoding="utf-8") as out:
                json.dump(record, out)
                out.flush()
                os.fsync(out.fileno())
            print(f"RDI_RUN {record['id']} {record['sha']} {label}", flush=True)
            with interrupt_on_terminate():
                yield record
                receipt.unlink()


def forge_completion_path():
    return state_root() / f"{worktree_key(ROOT)}.forge-success.json"


def record_forge_status(trial, *, receipt_digest=None):
    path = forge_completion_path()
    pending = path.with_name(f"{path.name}.{trial['id']}.tmp")
    with pending.open("x", encoding="utf-8") as out:
        json.dump({"run_id": trial["id"], "head_sha": trial["sha"],
                   "receipt_sha256": receipt_digest}, out)
        out.flush()
        os.fsync(out.fileno())
    pending.replace(path)


def record_forge_completion(trial):
    receipt = ROOT / "build/rdi-forge-check.json"
    raw = receipt.read_bytes()
    record = json.loads(raw)
    if (record.get("run_id"), record.get("head_sha"), record.get("result")) != (
        trial["id"], trial["sha"], "PASS"
    ):
        raise RuntimeError("Forge receipt does not belong to the completed managed execution")
    record_forge_status(trial, receipt_digest=hashlib.sha256(raw).hexdigest())


@contextmanager
def interrupt_on_terminate():
    def interrupted(_signum, _frame):
        raise KeyboardInterrupt

    previous = {signum: signal.signal(signum, interrupted) for signum in (signal.SIGTERM, signal.SIGHUP)}
    try:
        yield
    finally:
        for signum, handler in previous.items():
            signal.signal(signum, handler)


def kill_group(process):
    try:
        os.killpg(process.pid, signal.SIGKILL)
    except ProcessLookupError:
        return False
    return True


@contextmanager
def process_group(args, **kwargs):
    """Require the foreground command and its process group to finish together."""
    with subprocess.Popen(args, start_new_session=True, **kwargs) as process:
        try:
            yield process
            if process.poll() is None:
                raise RuntimeError("Managed process did not exit")
        except BaseException:
            kill_group(process)
            process.wait()
            raise
        if kill_group(process):
            raise RuntimeError("Managed command left running descendants")


def run_process(args, *, timeout=None, check=False, **kwargs):
    with process_group(args, **kwargs) as process:
        stdout, stderr = process.communicate(timeout=timeout)
        result = subprocess.CompletedProcess(args, process.returncode, stdout, stderr)
    if check:
        result.check_returncode()
    return result


def verify_removable(path, integrated):
    path = Path(path).resolve()
    listed = git("worktree", "list", "--porcelain", "-z").split("\0")
    worktrees = [value.removeprefix("worktree ") for value in listed if value.startswith("worktree ")]
    if str(path) not in worktrees[1:] or path == ROOT:
        raise RuntimeError("Expected an assigned secondary Git worktree")
    state = state_root()
    key = worktree_key(path)
    with locked(state / "repository.lock", fcntl.LOCK_EX):
        target_sha = git("rev-parse", "--verify", "--end-of-options", f"{integrated}^{{commit}}")
        if (state / f"{key}.pending").exists() or (state / "exclusive.pending").exists():
            raise RuntimeError("Outstanding execution receipt")
        if git("status", "--porcelain", "--untracked-files=all", "--ignored", cwd=path):
            raise RuntimeError("Worktree contains staged, local, ignored or generated files")
        for marker in ("MERGE_HEAD", "CHERRY_PICK_HEAD", "REVERT_HEAD", "BISECT_START", "rebase-merge", "rebase-apply", "sequencer"):
            metadata = Path(git("rev-parse", "--path-format=absolute", "--git-path", marker, cwd=path))
            if metadata.exists():
                raise RuntimeError(f"Worktree operation in progress: {marker}")
        subprocess.run(["git", "merge-base", "--is-ancestor", "HEAD", target_sha],
                       cwd=path, check=True)
        print("Clean and integrated. Review the path again before git worktree remove.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="operation", required=True)
    trial = sub.add_parser("run")
    trial.add_argument("--exclusive", action="store_true")
    trial.add_argument("--label", required=True)
    trial.add_argument("command", nargs=argparse.REMAINDER)
    cleanup = sub.add_parser("cleanup-check")
    cleanup.add_argument("path")
    cleanup.add_argument("integrated")
    args = parser.parse_args()
    if args.operation == "cleanup-check":
        verify_removable(args.path, args.integrated)
        return
    command = args.command
    if command[:1] == ["--"]:
        command = command[1:]
    if not command:
        parser.error("expected a command after --")

    forge = args.label == "forge-check" and command[:2] == ["bash", "tools/engineering/forge-check.sh"]
    with lease(args.label, args.exclusive) as trial:
        environment = dict(os.environ, REBIRTH_TRIAL_ID=trial["id"])
        if forge:
            record_forge_status(trial)
            sys.path.insert(0, str(ROOT / "tools"))
            from prepare import prepare_fixture
            prepare_fixture(ROOT / "run/rdi-gametest" / trial["id"], "gameTestServer")
        run_process(command, check=True, env=environment)
        if forge:
            record_forge_completion(trial)


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, subprocess.CalledProcessError, KeyboardInterrupt) as exc:
        print(str(exc) or "RDI execution interrupted", file=sys.stderr)
        sys.exit(1)
