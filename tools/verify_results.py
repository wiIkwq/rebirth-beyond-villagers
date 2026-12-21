"""Check actual success IDs. Update the reviewed inventory explicitly with new tests."""
from collections import Counter
from pathlib import Path
from xml.etree import ElementTree
import re
import sys


def verify(folder, log, manifest):
    required = manifest.read_text().splitlines()
    actual = []
    for path in folder.glob('TEST-*.xml'):
        suite = ElementTree.parse(path).getroot()
        cases = suite.findall("testcase")
        if len(cases) != int(suite.get("tests")) or any(int(suite.get(k)) for k in ("skipped","errors","failures")):
            raise ValueError(path)
        for case in cases:
            if any(case.find(tag) is not None for tag in ("skipped","error","failure")):
                raise ValueError(path)
            actual.append("JUnit "+case.attrib["classname"]+"."+case.attrib["name"])
    forge = re.findall(r"^GT_PASS,(.+)$", log, re.M)
    if not actual or not forge or f"All {len(forge)} required tests passed" not in log:
        raise ValueError("incomplete test run")
    print(len(actual), "JUnit passed,", len(forge), "Forge successes")
    actual.extend("Forge "+key for key in forge)
    if len(required) != len(set(required)) or Counter(actual) != Counter(required):
        raise ValueError(f"missing {Counter(required)-Counter(actual)}, unexpected {Counter(actual)-Counter(required)}")


if __name__ == "__main__":
    folder = Path(sys.argv[2]) if len(sys.argv) > 2 else Path("build/test-results/test")
    verify(folder, Path(sys.argv[1]).read_text(), Path(__file__).with_name("required.txt"))
