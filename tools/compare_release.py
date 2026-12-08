"""Verify that tag builds use the same Android runtime payload as tested release candidates."""
import hashlib
import json
import sys
from pathlib import Path
from zipfile import ZipFile

REVISION_ENTRY = "META-INF/version-control-info.textproto"

def digest(stream):
    h = hashlib.sha256()
    for block in iter(lambda: stream.read(1024 * 1024), b""):
        h.update(block)
    return h.hexdigest()

def compare(candidate, tagged, revision):
    with ZipFile(candidate) as a, ZipFile(tagged) as b:
        names = a.namelist()
        if len(names) != len(set(names)) or sorted(names) != sorted(b.namelist()):
            raise ValueError(f"APK entry list changed in {tagged.name}")
        different = []
        for name in names:
            with a.open(name) as before, b.open(name) as after:
                if digest(before) != digest(after):
                    different.append(name)
        if set(different) - {REVISION_ENTRY}:
            raise ValueError(f"Runtime payload differs: {different}")
        source = b.read(REVISION_ENTRY).decode()
        if f'revision: "{revision}"' not in source:
            raise ValueError(f"Unexpected tag revision: {source}")
    with candidate.open("rb") as before, tagged.open("rb") as after:
        return {"compared_zip_entries": len(names), "different_entries": different,
                "tested_candidate_sha256": digest(before), "tagged_apk_sha256": digest(after),
                "revision": revision}

def main():
    if len(sys.argv) != 4:
        sys.exit("usage: compare_release.py TESTED_DIRECTORY TAGGED_DIRECTORY FULL_TAG_COMMIT")
    tested, tagged = map(Path, sys.argv[1:3])
    revision = sys.argv[3]
    if len(revision) != 40 or any(c not in "0123456789abcdef" for c in revision):
        raise ValueError("Pass the full Git commit of the release tag")
    files = sorted(tagged.glob("bokashi-*.apk"))
    if len(files) != 2 or sum(x.name.endswith("-arm64.apk") for x in files) != 1:
        raise ValueError("Expected the universal and ARM64 release APKs")
    results = {p.name: compare(tested / p.name, p, revision) for p in files}
    print(json.dumps(results, ensure_ascii=False, indent=2))

if __name__ == "__main__":
    main()
