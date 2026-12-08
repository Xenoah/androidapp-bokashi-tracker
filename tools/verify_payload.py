"""Check the contents of a signed distribution APK without executing its code."""
import hashlib
import json
from pathlib import Path
import re
import struct
import sys
from zipfile import ZipFile, ZIP_STORED


MODELS = {
    "face_detection_yunet_2023mar.onnx": "8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4",
    "object_detection_nanodet_2022nov.onnx": "4b82da9944b88577175ee23a459dce2e26e6e4be573def65b1055dc2d9720186",
    "object_tracking_vittrack_2023sep.onnx": "2990f0b7cd44d92afa48cd97db6de7be113fc1d9594fddb74e2725c10478e91d",
}
ABIS = {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}


def elf_alignment(data):
    if data[:4] != b"\x7fELF":
        raise ValueError("Invalid native library")
    wide = data[4] == 2
    endian = "<" if data[5] == 1 else ">"
    word = endian + ("Q" if wide else "I")
    start = struct.unpack_from(word, data, 32 if wide else 28)[0]
    stride, count = struct.unpack_from(endian + "HH", data, 54 if wide else 42)
    headers = (start + index * stride for index in range(count))
    return min(
        struct.unpack_from(word, data, offset + (48 if wide else 28))[0]
        for offset in headers if struct.unpack_from(endian + "I", data, offset)[0] == 1
    )


def inspect(path, expected_abis, expected_revision=None):
    native = {}
    with ZipFile(path) as apk:
        provenance = "META-INF/version-control-info.textproto"
        revisions = (re.findall(r'revision: "([0-9a-f]{40,64})"', apk.read(provenance).decode())
                     if provenance in apk.namelist() else [])
        if expected_revision and revisions != [expected_revision]:
            raise ValueError(f"APK source revision {revisions} differs from {expected_revision}")
        actual_models = {
            entry.removeprefix("assets/models/"): hashlib.sha256(apk.read(entry)).hexdigest()
            for entry in apk.namelist() if entry.startswith("assets/models/") and not entry.endswith("/")
        }
        if actual_models != MODELS:
            raise ValueError("Model files differ from the pinned OpenCV Zoo weights")
        for entry in apk.infolist():
            if entry.filename.startswith("lib/") and entry.filename.endswith(".so"):
                _, abi, name = entry.filename.split("/")
                alignment = elf_alignment(apk.read(entry))
                if abi in {"arm64-v8a", "x86_64"} and (alignment < 16384 or entry.compress_type != ZIP_STORED):
                    raise ValueError(f"16 KiB native library alignment: {entry.filename}")
                native.setdefault(abi, {})[name] = alignment
        if set(native) != expected_abis:
            raise ValueError(f"Unexpected ABI set: {sorted(native)}")
        for abi, libs in native.items():
            if "libopencv_java4.so" not in libs:
                raise ValueError(f"Missing OpenCV for {abi}")
    return {"apk": path.name, "source_revisions": revisions, "model_sha256": actual_models, "elf_load_alignment": native}


if __name__ == "__main__":
    path = Path(sys.argv[1])
    abis = {"arm64-v8a"} if len(sys.argv) > 2 and sys.argv[2] == "arm64" else ABIS
    print(json.dumps(inspect(path, abis, sys.argv[3] if len(sys.argv) > 3 else None), indent=2))
