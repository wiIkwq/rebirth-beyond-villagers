#!/usr/bin/env python3
"""Exercise RDI boundaries in temporary Git repositories, without game data."""
import json
import os
from pathlib import Path
import shlex
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
import time
import unittest

ROOT = Path(__file__).resolve().parents[2]
PYTHON = sys.executable
WRAPPER = "tools/engineering/execution.py"
EVIDENCE = "tools/engineering/evidence.py"


class RdiProbes(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory(prefix="rebirth-rdi-")
        self.addCleanup(temporary.cleanup)
        self.home = Path(temporary.name).resolve()
        self.repo = self.home / "repository"
        self.repo.mkdir()
        self.git(self.repo, "init", "-b", "integration")
        self.git(self.repo, "config", "user.name", "RDI fixture")
        self.git(self.repo, "config", "user.email", "rdi@example.invalid")
        (self.repo / "tools/engineering").mkdir(parents=True)
        for entry in (WRAPPER, EVIDENCE):
            shutil.copyfile(ROOT / entry, self.repo / entry)
        for file in ("a.txt", "b.txt", "conflict.txt"):
            (self.repo / file).write_text("base\n", encoding="utf-8")
        (self.repo / ".gitignore").write_text("run/\n", encoding="utf-8")
        self.git(self.repo, "add", ".")
        self.git(self.repo, "commit", "-m", "fixture")

    def command(self, cwd, *args, success=True, stdin=None):
        result = subprocess.run(args, cwd=cwd, input=stdin, text=True, capture_output=True, timeout=15)
        self.assertEqual(result.returncode == 0, success, result.stdout + result.stderr)
        return result

    def git(self, cwd, *args, **kwargs):
        return self.command(cwd, "git", *args, **kwargs)

    def worktree(self, name):
        path = self.home / name
        self.git(self.repo, "worktree", "add", "-b", name, str(path))
        return path

    def commit(self, path, file, content):
        (path / file).write_text(content, encoding="utf-8")
        self.git(path, "add", file)
        self.git(path, "commit", "-m", file)

    def test_parallel_worktree_and_cleanup(self):
        one, two = self.worktree("one"), self.worktree("two")
        self.commit(one, "a.txt", "one")
        self.commit(two, "b.txt", "two")
        self.assertEqual((two / "a.txt").read_text(), "base\n")
        self.assertEqual((one / "b.txt").read_text(), "base\n")
        cleanup = (PYTHON, WRAPPER, "cleanup-check", str(one), "integration")
        self.command(self.repo, *cleanup, success=False)  # unintegrated commit
        self.command(self.repo, *cleanup[:-1], "HEAD", success=False)
        self.git(self.repo, "merge", "--ff-only", "one")
        self.git(self.repo, "merge", "--no-edit", "two")
        self.assertEqual((self.repo / "a.txt").read_text(), "one")
        self.assertEqual((self.repo / "b.txt").read_text(), "two")
        (one / "run/world").mkdir(parents=True)
        (one / "run/world/fixture").write_text("preserve")
        report = self.command(self.repo, *cleanup, success=False)
        self.assertIn("ignored or generated", report.stderr)
        (one / "run/world").rename(self.home / "saved-world")
        (one / "run").rmdir()
        (one / "unsaved.txt").write_text("keep")
        self.command(self.repo, *cleanup, success=False)
        (one / "unsaved.txt").rename(self.home / "saved-work")
        self.command(self.repo, *cleanup)
        self.assertTrue((self.home / "saved-world/fixture").is_file())
        self.git(self.repo, "worktree", "remove", str(one))
        self.commit(two, "conflict.txt", "two change")
        self.commit(self.repo, "conflict.txt", "integration change")
        self.git(self.repo, "cherry-pick", "two", success=False)
        self.assertIn("UU conflict.txt", self.git(self.repo, "status", "--porcelain").stdout)
        self.git(self.repo, "cherry-pick", "--abort")
        self.assertEqual((self.repo / "conflict.txt").read_text(), "integration change")
        self.assertEqual((two / "conflict.txt").read_text(), "two change")

    def test_execution_collision_and_interruption(self):
        other = self.worktree("other")
        entered, release = (self.home / name for name in ("entered", "release"))
        wrapper = (PYTHON, WRAPPER, "run", "--label", "fixture")
        simple = (PYTHON, "-c", "pass")
        payload = (
            "from pathlib import Path; import sys,time\n"
            "Path(sys.argv[1]).touch()\n"
            "for _ in range(80):\n"
            "    if Path(sys.argv[2]).exists(): break\n"
            "    time.sleep(0.1)\n"
            "else: raise SystemExit(1)\n"
        )
        with subprocess.Popen([*wrapper, "--", PYTHON, "-c", payload, entered, release],
                              cwd=self.repo, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True) as running:
            try:
                deadline = time.monotonic() + 5
                while not entered.exists() and time.monotonic() < deadline:
                    time.sleep(0.02)
                self.assertTrue(entered.exists())
                same = self.command(self.repo, *wrapper, "--", *simple, success=False)
                self.assertIn("environment busy", same.stderr)
                exclusive = self.command(other, *wrapper, "--exclusive", "--", *simple, success=False)
                self.assertIn("environment busy", exclusive.stderr)
                self.command(other, *wrapper, "--", *simple)
                denied_cleanup = self.command(self.repo, PYTHON, WRAPPER, "cleanup-check",
                                              str(other), "HEAD", success=False)
                self.assertIn("environment busy", denied_cleanup.stderr)
            finally:
                release.touch()
            output, errors = running.communicate(timeout=10)
            self.assertEqual(running.returncode, 0, errors)
            self.assertIn("RDI_RUN", output)
        crash = self.home / "crash"
        with subprocess.Popen([*wrapper, "--exclusive", "--", PYTHON, "-c", payload, crash, release.with_name("never")],
                              cwd=self.repo, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True) as running:
            try:
                deadline = time.monotonic() + 5
                while not crash.exists() and time.monotonic() < deadline:
                    time.sleep(0.02)
                self.assertTrue(crash.exists())
            finally:
                running.terminate()
            running.communicate(timeout=10)
            self.assertNotEqual(running.returncode, 0)
        retry = self.command(other, *wrapper, "--", *simple, success=False)
        self.assertIn("interrupted execution", retry.stderr)
        self.assertTrue((self.repo / ".git/rdi-execution/exclusive.pending").is_file())

    def test_nested_link_refused(self):
        outside = self.home / "outside"
        outside.mkdir()
        stand = self.repo / "run/lab"
        stand.mkdir(parents=True)
        (stand / "results").symlink_to(outside, target_is_directory=True)
        trial = self.command(self.repo, PYTHON, WRAPPER, "run", "--label", "fixture", "--",
                             PYTHON, "-c", "open('run/lab/results/modified','w').close()", success=False)
        self.assertIn("Refuse linked execution path", trial.stderr)
        self.assertEqual(list(outside.iterdir()), [])

    def test_evidence_rejects_dirty_and_new_revision(self):
        manifest = self.home / "evidence.json"
        receipt = self.command(self.repo, PYTHON, EVIDENCE, "capture", "RDI-P5", "EV-TEST", "HEAD",
                               "--command", "fixture", "--environment", os.name, "--result", "PASS",
                               "--limit", "test", "--location", "test", "--dependency", "a.txt")
        manifest.write_text(receipt.stdout, encoding="utf-8")
        command = (PYTHON, EVIDENCE, "check", str(manifest))
        self.command(self.repo, *command)
        (self.repo / "a.txt").write_text("edited")
        self.assertIn("Dependency set or content changed",
                      self.command(self.repo, *command, success=False).stderr)
        self.git(self.repo, "restore", "a.txt")
        self.command(self.repo, *command)
        (self.repo / "a.txt").chmod(0o755)
        self.assertIn("Dependency set or content changed",
                      self.command(self.repo, *command, success=False).stderr)
        (self.repo / "a.txt").chmod(0o644)
        self.command(self.repo, *command)
        self.commit(self.repo, "b.txt", "new revision")
        self.assertIn("HEAD changed", self.command(self.repo, *command, success=False).stderr)

    def test_forge_producer_rejects_drift_and_unmanaged_claim(self):
        build = self.repo / "build"
        build.mkdir()
        for folder in ("src", "gradle"):
            (self.repo / folder).mkdir()
            (self.repo / folder / "fixture").write_text("fixture")
        for file in ("gradlew", "gradle.properties", "build.gradle", "settings.gradle"):
            (self.repo / file).write_text("fixture")
        self.git(self.repo, "add", "src", "gradle", "gradlew", "gradle.properties", "build.gradle", "settings.gradle")
        self.git(self.repo, "commit", "-m", "forge fixtures")
        jar, log = build / "mod.jar", build / "check.log"
        jar.write_text("fixture artifact", encoding="utf-8")
        log.write_text("fixture log", encoding="utf-8")
        trial = "a" * 32
        preflight = self.home / "before.json"
        preflight.write_text(self.command(self.repo, PYTHON, EVIDENCE, "forge-start", trial,
                                          "tools/check").stdout)
        finish = (PYTHON, EVIDENCE, "forge-finish", str(preflight), trial, str(log), str(jar))
        (self.repo / "src/fixture").write_text("edited while compiling")
        stale = self.command(self.repo, *finish, success=False)
        self.assertIn("Dependency set or content changed", stale.stderr)
        self.git(self.repo, "restore", "src/fixture")
        receipt = build / "rdi-forge-check.json"
        receipt.write_text(self.command(self.repo, *finish).stdout)
        verify = ("import sys; from pathlib import Path; sys.path.insert(0, 'tools'); "
                  "from engineering.evidence import verify_forge_receipt; "
                  "verify_forge_receipt(*map(Path, sys.argv[1:]))")
        denied = self.command(self.repo, PYTHON, "-B", "-c", verify, str(receipt), str(log), str(jar), success=False)
        self.assertIn("No completed managed Forge execution", denied.stderr)

    def test_hook_has_bounded_stable_input(self):
        config = json.loads((ROOT / ".codex/hooks.json").read_text())
        command = config["hooks"]["SessionStart"][0]["hooks"][0]["command"]
        hook = (PYTHON, *shlex.split(command)[1:])
        nested = self.repo / "nested"
        nested.mkdir()
        self.git(nested, "init")
        redirect = nested / ".codex/hooks"
        redirect.mkdir(parents=True)
        (redirect / "session_start.py").write_text("raise RuntimeError('wrong handler')")
        for source in ("startup", "resume", "compact"):
            data = json.dumps(dict(hook_event_name="SessionStart", source=source, cwd=str(ROOT),
                                   transcript_path="synthetic instructions"))
            first = self.command(nested, *hook, stdin=data)
            self.assertEqual(first.stdout, self.command(ROOT, *hook, stdin=data).stdout)
            context = json.loads(first.stdout)["hookSpecificOutput"]["additionalContext"]
            self.assertIn("docs/engineering/task.json", context)
            self.assertNotIn("synthetic", context)
        for invalid in ("{", "x" * 16385, '{"source":[]}', data.replace("SessionStart", "PreToolUse")):
            self.assertEqual(self.command(ROOT, *hook, stdin=invalid).stdout, "")


if __name__ == "__main__":
    unittest.main(verbosity=2)
