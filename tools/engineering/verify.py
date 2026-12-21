#!/usr/bin/env python3
"""Exercise RDI boundaries in temporary Git repositories, without game data."""
import hashlib
import json
import os
from pathlib import Path
import shlex
import signal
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
        for entry in (WRAPPER, EVIDENCE, "tools/prepare.py", "tools/check", "tools/engineering/forge-check.sh",
                      "tools/verify_results.py", "tools/required.txt"):
            shutil.copy2(ROOT / entry, self.repo / entry)
        for file in ("a.txt", "b.txt", "conflict.txt"):
            (self.repo / file).write_text("base\n", encoding="utf-8")
        (self.repo / ".gitignore").write_text("run/\n__pycache__/\n", encoding="utf-8")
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
        self.git(one, "bisect", "start")
        blocked = self.command(self.repo, *cleanup, success=False)
        self.assertIn("BISECT_START", blocked.stderr)
        self.git(one, "bisect", "reset")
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
            try:
                running.communicate(timeout=4)
            finally:
                release.with_name("never").touch()
            self.assertNotEqual(running.returncode, 0)
        retry = self.command(other, *wrapper, "--", *simple, success=False)
        self.assertIn("interrupted execution", retry.stderr)
        self.assertTrue((self.repo / ".git/rdi-execution/exclusive.pending").is_file())

    def test_success_with_live_child_retains_lease_receipt(self):
        entered, released = self.home / "child-entered", self.home / "child-released"
        child = ("import sys,time; from pathlib import Path\n"
                 "Path(sys.argv[1]).touch()\n"
                 "for _ in range(100):\n"
                 "    if Path(sys.argv[2]).exists(): break\n"
                 "    time.sleep(.05)")
        parent = ("import subprocess,sys,time; from pathlib import Path\n"
                  "subprocess.Popen([sys.executable,'-c',*sys.argv[1:]], stdin=subprocess.DEVNULL, "
                  "stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)\n"
                  "for _ in range(100):\n"
                  "    if Path(sys.argv[2]).exists(): break\n"
                  "    time.sleep(.02)\n"
                  "else: raise SystemExit(2)")
        try:
            command = self.command(self.repo, PYTHON, WRAPPER, "run", "--label", "descendant", "--",
                                   PYTHON, "-c", parent, child, str(entered), str(released), success=False)
            self.assertIn("left running descendants", command.stderr)
            self.assertTrue(entered.exists())
            self.assertTrue(list((self.repo / ".git/rdi-execution").glob("*.pending")))
        finally:
            released.touch()

    def test_managed_fixture_cannot_bypass_lease(self):
        outside = self.home / "outside"
        outside.mkdir()
        (self.repo / "run").mkdir()
        (self.repo / "run/rdi-gametest").symlink_to(outside, target_is_directory=True)
        command = "from pathlib import Path; import os,runpy; os.environ['REBIRTH_TRIAL_ID']='a'*32;" \
                  "import sys; sys.path.insert(0,'tools'); sys.argv=['prepare.py','--managed-gametest'];" \
                  "runpy.run_path('tools/prepare.py',run_name='__main__')"
        self.command(self.repo, PYTHON, "-c", command, success=False)
        self.assertEqual(list(outside.iterdir()), [])

    def test_failed_clean_retains_trial_log(self):
        for folder in ("src", "gradle"):
            (self.repo / folder).mkdir()
            (self.repo / folder / "fixture").write_text("fixture")
        for file in ("gradle.properties", "build.gradle", "settings.gradle"):
            (self.repo / file).write_text("fixture")
        (self.repo / "build").mkdir()
        gradle = self.repo / "gradlew"
        gradle.write_text("#!/usr/bin/env bash\nrmdir build\nseq 100\nexit 1\n")
        gradle.chmod(0o755)
        self.git(self.repo, "add", ".")
        self.git(self.repo, "commit", "-m", "failed Gradle fixture")
        self.command(self.repo, "./tools/check", "clean", success=False)
        logs = list((self.repo / "run/rdi-gametest").glob("*/check.log"))
        self.assertEqual(len(logs), 1)
        self.assertEqual(logs[0].read_text().splitlines(), [str(n) for n in range(1,101)])

    def test_forge_cannot_reuse_previous_junit(self):
        for folder in ("src", "gradle"):
            (self.repo / folder).mkdir()
            (self.repo / folder / "fixture").touch()
        for file in ("gradle.properties", "build.gradle", "settings.gradle"):
            (self.repo / file).touch()
        gradle = self.repo / "gradlew"
        gradle.write_text("#!/usr/bin/env bash\necho BUILD SUCCESSFUL\necho GT_PASS,fixture\necho 'All 1 required tests passed'\n")
        gradle.chmod(0o755)
        self.git(self.repo, "add", ".")
        self.git(self.repo, "commit", "-m", "skip-JUnit fixture")
        previous = self.repo / "build/test-results/test"
        previous.mkdir(parents=True)
        (previous / "TEST-old.xml").write_text("preserve the prior result")
        result = self.command(self.repo, "./tools/check", "-x", "test", success=False)
        self.assertIn("incomplete test run", result.stderr)
        retained, = (self.repo / "run/rdi-gametest").glob("*/prior-junit/TEST-old.xml")
        self.assertEqual(retained.read_text(), "preserve the prior result")

    def test_hangup_stops_foreground_worker(self):
        ready, release, survived = (self.home / name for name in ("ready", "release", "survived"))
        body = ("import sys,time; from pathlib import Path\n"
                "Path(sys.argv[1]).touch()\n"
                "while not Path(sys.argv[2]).exists(): time.sleep(.02)\n"
                "Path(sys.argv[3]).touch()")
        args = [PYTHON, WRAPPER, "run", "--label", "hangup", "--", PYTHON, "-c", body, ready, release, survived]
        with subprocess.Popen(args, cwd=self.repo, stdout=subprocess.PIPE, stderr=subprocess.PIPE) as running:
            try:
                deadline = time.monotonic() + 5
                while not ready.exists() and time.monotonic() < deadline:
                    time.sleep(.02)
                self.assertTrue(ready.exists())
                running.send_signal(signal.SIGHUP)
                running.communicate(timeout=4)
                self.assertNotEqual(running.returncode, 0)
            finally:
                release.touch()
        self.assertFalse(survived.exists())
        self.assertTrue(list((self.repo / ".git/rdi-execution").glob("*.pending")))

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
        trial = "a" * 32
        log = self.repo / "run/rdi-gametest" / trial / "check.log"
        log.parent.mkdir(parents=True)
        junit = log.parent / "junit"
        junit.mkdir()
        (junit / "TEST-fixture.xml").write_text("<testsuite/>")
        jar = build / "mod.jar"
        jar.write_text("fixture artifact", encoding="utf-8")
        log.write_text("fixture log", encoding="utf-8")
        preflight = self.home / "before.json"
        preflight.write_text(self.command(self.repo, PYTHON, EVIDENCE, "forge-start", trial,
                                          "tools/check").stdout)
        original_log = log.read_bytes()
        log_digest = hashlib.sha256(original_log).hexdigest()
        finish = (PYTHON, EVIDENCE, "forge-finish", str(preflight), trial, str(log), str(jar),
                  "--log-sha256", log_digest, "--junit", str(junit))
        (self.repo / "src/fixture").write_text("edited while compiling")
        stale = self.command(self.repo, *finish, success=False)
        self.assertIn("Dependency set or content changed", stale.stderr)
        self.git(self.repo, "restore", "src/fixture")
        log.write_text("replacement", encoding="utf-8")
        self.assertIn("Forge log changed during validation",
                      self.command(self.repo, *finish, success=False).stderr)
        log.write_bytes(original_log)
        (self.repo / ".git/info/exclude").write_text("config/\n")
        ignored = self.repo / "src/config"
        ignored.mkdir()
        (ignored / "Extra.java").write_text("class Extra {}")
        self.assertIn("Ignored files under the Forge source tree",
                      self.command(self.repo, *finish, success=False).stderr)
        (ignored / "Extra.java").unlink()
        ignored.rmdir()
        receipt = build / "rdi-forge-check.json"
        receipt.write_text(self.command(self.repo, *finish).stdout)
        verify = ("import sys; from pathlib import Path; sys.path.insert(0, 'tools'); "
                  "from engineering.evidence import verify_forge_receipt; "
                  "verify_forge_receipt(*map(Path, sys.argv[1:]))")
        denied = self.command(self.repo, PYTHON, "-B", "-c", verify, str(receipt), str(log), str(jar), str(junit), success=False)
        self.assertIn("No completed managed Forge execution", denied.stderr)
        complete = ("import sys; sys.path.insert(0,'tools'); "
                    "from engineering.execution import record_forge_completion; "
                    "record_forge_completion({'id':sys.argv[1],'sha':sys.argv[2]})")
        sha = self.git(self.repo, "rev-parse", "HEAD").stdout.strip()
        self.command(self.repo, PYTHON, "-B", "-c", complete, trial, sha)
        self.command(self.repo, PYTHON, "-B", "-c", verify, str(receipt), str(log), str(jar), str(junit))
        (junit / "TEST-extra.xml").touch()
        altered = self.command(self.repo, PYTHON, "-B", "-c", verify, str(receipt), str(log),
                               str(jar), str(junit), success=False)
        self.assertIn("Artifact changed, missing, or unrecorded", altered.stderr)
        (junit / "TEST-extra.xml").unlink()
        # The staged Gradle fixture is non-executable, so the new run fails before changing inputs.
        self.command(self.repo, "./tools/check", "clean", success=False)
        denied = self.command(self.repo, PYTHON, "-B", "-c", verify, str(receipt), str(log), str(jar), str(junit), success=False)
        self.assertIn("Forge receipt does not match the completed managed execution", denied.stderr)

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
