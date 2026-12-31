"""Print the checks of one run: python3 qa/report.py <label>"""
import json
import sys
from pathlib import Path

run = Path(__file__).resolve().parent / "runs" / sys.argv[1]
for check in json.loads((run / "qa-result.json").read_text())["checks"]:
    print("ok " if check["passed"] else "BAD", check["name"], "" if check["passed"] else check["detail"][:300])
