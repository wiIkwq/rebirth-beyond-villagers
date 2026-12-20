"""Provide a constant checkpoint route, without loading logs or mutating state."""
import json
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
EVENT = "SessionStart"
RESUME_SOURCES = {"startup", "resume", "compact"}


def main():
    raw = sys.stdin.buffer.read(16385)
    if len(raw) > 16384:
        return
    try:
        payload = json.loads(raw)
        if not isinstance(payload, dict) or payload.get("hook_event_name") != EVENT:
            return
        source, cwd = payload.get("source"), payload.get("cwd")
        if not isinstance(source, str) or source not in RESUME_SOURCES or not isinstance(cwd, str):
            return
        path = Path(cwd)
        if not path.is_absolute() or not path.resolve().is_relative_to(ROOT):
            return
    except (ValueError, OSError):
        return
    print(json.dumps({"hookSpecificOutput": {
        "hookEventName": EVENT,
        "additionalContext": "For an active Rebirth RDI task, load docs/engineering/task.json and verify the Git checkpoint before resuming.",
    }}))


if __name__ == "__main__":
    main()
