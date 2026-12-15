"""Single-fault controls for a fresh, complete CommunicationTrial trace."""
import contextlib
import io
import sys
import tempfile
from pathlib import Path
from communication import report


def controls(lines):
    def change(prefix, column, value):
        assert any(s.startswith(prefix) for s in lines), prefix
        for s in lines:
            if s.startswith(prefix):
                fields = s.split(",")
                fields[column] = value
                s = ",".join(fields)
            yield s

    for key in ("CL_BALANCE", "CL_CPU", "CL_TRAIN", "CL_INPUT"):
        yield "missing "+key, [s for s in lines if not s.startswith(key+",")]
    yield "duplicate goal", lines + [next(s for s in lines if s.startswith("CL,A,-1,"))]
    yield "different initial plan C", change("CL_PENDING,C,", 3, "2147483648")
    yield "different prior E", change("CL_PENDING,E,", 4, "11")
    yield "unsuccessful F", change("CL,F,-1,", 3, "SUSPENDED")
    yield "zero stock F", ["CL_BALANCE,F,-1,0,0,1,1" if s.startswith("CL_BALANCE,F,-1,") else s
                           for s in change("CL,F,-1,", 5, "0")]
    yield "unrelated training price", change("CL_TRAIN,0,2,", 4, "Estimate[ticks=12")
    yield "negative loose and two blocks", ["CL_BALANCE,A,-1,1,1,-1,2" if s.startswith("CL_BALANCE,A,-1,") else s for s in lines]
    yield "timeout D", change("CL,D,7,", 4, "201")
    yield "lost pickup", change("CL,D,7,", 23, "WAIT:COMPLETED:1:1:false")
    yield "unearned report", change("CL,C,6,", 13, "REPORTED")
    yield "queue overflow", change("CL,B,-1,", 27, "2")
    yield "no ablation", change("CL,B,", 8, "ITEM")
    yield "no repeat time benefit", [",".join(s.split(",")[:4]+["200"]+s.split(",")[5:])
                                     if s.startswith("CL,B,") and int(s.split(",")[2])>=4 else s for s in lines]
    if any(s.startswith("CL_INPUT,") for s in lines):
        yield "unequal scene", change("CL_INPUT,C,-1,plan,", 4, "2147483648")
        yield "unequal samples", change("CL_INPUT,E,8,plan,", 5, "2147483648")


def main(path):
    lines = [s for s in path.read_text().splitlines() if s.startswith(("CL,", "CL_"))]
    with tempfile.TemporaryDirectory() as tmp:
        copy = Path(tmp)/"trial.csv"
        def accepted(data):
            copy.write_text("\n".join(data)+"\n")
            with contextlib.redirect_stdout(io.StringIO()):
                try:
                    return report(copy)
                except (AssertionError, ValueError):
                    return False
        assert accepted(lines), "invalid positive control"
        failures = []
        for name, data in controls(lines):
            if accepted(data):
                failures.append(name)
            print(name, "ACCEPTED" if name in failures else "rejected")
        if failures:
            raise SystemExit("unexpected acceptance: "+", ".join(failures))


if __name__ == "__main__":
    if not __debug__:
        raise RuntimeError("validation requires assertions enabled")
    main(Path(sys.argv[1]))
