"""Summarize AndroidJUnitRunner status bundles while retaining every attempt."""
from collections import Counter
import json
from pathlib import Path
import sys


def summarize(paths):
    cases = {}
    runs = []
    codes = {1: "started", 0: "passed", -1: "error", -2: "failed", -3: "ignored", -4: "assumption"}
    for path in paths:
        records = {}
        fields = {}
        declared = 0
        ended = False
        for line in path.read_text(errors="replace").splitlines():
            if line.startswith("INSTRUMENTATION_STATUS: "):
                key, sep, value = line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
                if sep:
                    fields[key] = value
            elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
                code = int(line.rsplit(" ", 1)[1])
                if fields.get("numtests", "").isdigit():
                    declared = max(declared, int(fields["numtests"]))
                if "class" in fields and "test" in fields:
                    name = fields["class"] + "#" + fields["test"]
                    records[name] = codes.get(code, f"status {code}")
                fields.clear()
            elif line.startswith("INSTRUMENTATION_CODE:"):
                ended = True
        for name, status in records.items():
            cases.setdefault(name, []).append({"file": path.name, "status": status})
        runs.append({"file": path.name, "declared": declared, "ended": ended,
                     "status_counts": dict(Counter(records.values()))})
    return {"runs": runs, "unique_cases": len(cases),
            "latest_counts": dict(Counter(history[-1]["status"] for history in cases.values())),
            "attempts": dict(sorted(cases.items()))}


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit("usage: python3 tools/summarize_tests.py <runner-log> [later-runner-log ...]")
    print(json.dumps(summarize([Path(arg) for arg in sys.argv[1:]]), indent=2))
