"""Negative controls for the physical concept comparison. No server required."""
from contextlib import redirect_stdout
from pathlib import Path
from io import StringIO
import re
import sys

from concept_report import check


def exercise(text):
    def run(candidate):
        with redirect_stdout(StringIO()):
            check(candidate)

    run(text)
    operations = re.findall(r"operation=([0-9a-f-]{36})", text)
    controls = {
        "incomplete": re.sub(r"LAB_INPUT conceptOff .*?\n", "", text, count=1),
        "duplicate": text + text.splitlines()[0] + "\n",
        "input": re.sub(r"(LAB_INPUT conceptFrozen .*? )4 5 ", r"\g<1>4 6 ", text, count=1),
        "balance": text.replace(" BLOCK 1 0 1 ", " BLOCK 1 0 0 ", 1),
        "failed": text.replace(" COMPLETED ", " STOPPED ", 1),
        "mode": text.replace(" OFF FROZEN ", " OFF ON ", 1),
        "effect": text.replace("PICKUP_ITEM-COMPLETED-OK-1-1", "PICKUP_ITEM-COMPLETED-OK-1-0", 1),
        "receipt": text.replace("outcome=VERIFIED", "outcome=UNKNOWN", 1),
        "replay": text.replace(operations[1], operations[0], 1),
        "revision": text.replace(" CONFLICT ", " SUPPORTED ", 1),
        "owner": re.sub(r"LAB_FACTS [\w-]+ ", "LAB_FACTS anonymous ", text, count=1),
        "other": text.replace(" PRIOR PRIOR ", " CONCEPT CONCEPT ", 1),
        "no gain": re.sub(r"(LAB_GOAL conceptFrozen .*? COMPLETED )\d+", r"\g<1>1500", text)
    }
    for name, candidate in controls.items():
        if candidate == text:
            raise AssertionError("mutation missing " + name)
        try:
            run(candidate)
        except ValueError as error:
            print(name, "rejected", error)
        else:
            raise AssertionError("false positive " + name)


if __name__ == "__main__":
    exercise(Path(sys.argv[1]).read_text())
