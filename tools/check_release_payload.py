"""Check the decompressed contents of a rebuilt APK against its signed distribution manifest."""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

parser = argparse.ArgumentParser()
parser.add_argument("apk", type=Path)
parser.add_argument("manifest", type=Path)
parser.add_argument("revision")
args = parser.parse_args()
reference = json.loads(args.manifest.read_text())
if reference["source"] != args.revision:
    raise SystemExit("The supplied revision does not match the release manifest.")
with zipfile.ZipFile(args.apk) as apk:
    if len(apk.namelist()) != len(set(apk.namelist())):
        raise SystemExit("Duplicate APK entries")
    measured = {name: hashlib.sha256(apk.read(name)).hexdigest() for name in apk.namelist()}
expected = reference["entries"]
different = sorted(name for name in measured.keys() | expected.keys()
                   if measured.get(name) != expected.get(name))
print(json.dumps({"tag": reference["tag"], "source": args.revision,
                  "distribution_apk_sha256": reference["distribution_apk_sha256"],
                  "rebuilt_apk_sha256": hashlib.file_digest(args.apk.open("rb"), "sha256").hexdigest(),
                  "compared_entries": len(expected), "different_entries": different}, indent=2))
if different:
    raise SystemExit(1)
