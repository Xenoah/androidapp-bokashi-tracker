"""Check the chart rotation, masked pixels, unmasked pixels, and PNG metadata independently."""
import hashlib
import json
import math
import struct
import subprocess
import sys
from pathlib import Path

source, output, measurement = map(Path, sys.argv[1:])
report = json.loads(measurement.read_text())
assert hashlib.sha256(source.read_bytes()).hexdigest() == report["sourceFileSha256AfterSave"]
assert (report["sourceDisplayWidth"], report["sourceDisplayHeight"]) == (6000, 8000)
raw = output.read_bytes()
assert raw[:8] == b"\x89PNG\r\n\x1a\n"
width, height = struct.unpack(">II", raw[16:24])
assert (width, height) == (report["outputWidth"], report["outputHeight"])
assert width * height < 6000 * 8000 and abs(width / height - .75) < .003
offset = 8
chunks = set()
while offset < len(raw):
    size = int.from_bytes(raw[offset:offset + 4], "big")
    chunks.add(raw[offset + 4:offset + 8])
    offset += size + 12
assert offset == len(raw)
assert not chunks.intersection([b"eXIf", b"tEXt", b"iTXt", b"zTXt"])
assert b"BOKASHI_LARGE_TEST_CHART" not in raw
w, h = 600, 800

def sample(path, original):
    transform = ("transpose=clock," if original else "") + f"scale={w}:{h}:flags=area"
    return subprocess.check_output(["ffmpeg", "-v", "error", "-threads", "1", "-noautorotate",
        "-i", str(path), "-vf", transform, "-f", "rawvideo", "-pix_fmt", "rgb24", "-frames:v", "1", "pipe:1"])

before, after = sample(source, True), sample(output, False)
assert len(before) == len(after) == w * h * 3
left, top, right, bottom = report["normalizedMask"]
x0, y0 = math.floor(left * w), math.floor(top * h)
x1, y1 = math.ceil(right * w), math.ceil(bottom * h)
def pixel(data, x, y):
    pos = (y*w+x)*3
    return tuple(data[pos:pos+3])
# Large solid chart patches independently identify portrait direction.
assert pixel(after, 50, 66)[0] > 175 and pixel(after, 50, 66)[2] < 90
assert pixel(after, 550, 66)[2] > 155 and pixel(after, 550, 66)[0] < 90
inside = outside = original_detail = saved_detail = 0
n_inside = n_outside = 0
for y in range(2, h - 2, 2):
    for x in range(2, w - 2, 2):
        j = (y*w+x)*3 + 1
        delta = abs(before[j] - after[j])
        if x0+3 <= x <= x1-4 and y0+3 <= y <= y1-4:
            inside += delta
            original_detail += abs(before[j] - before[j+3*w])
            saved_detail += abs(after[j] - after[j+3*w])
            n_inside += 1
        elif x < x0-2 or x > x1+2 or y < y0-2 or y > y1+2:
            outside += delta
            n_outside += 1
assert inside / n_inside > 35 and outside / n_outside < 3, (inside/n_inside, outside/n_outside)
assert saved_detail < original_detail * .3, (saved_detail, original_detail)
print(json.dumps({"encoded_size":[width,height], "displayed_source_size":[6000,8000],
    "sampled_inside":n_inside, "sampled_outside":n_outside,
    "mask_green_mae":round(inside/n_inside,3), "outside_green_mae":round(outside/n_outside,3),
    "remaining_vertical_detail_fraction":round(saved_detail / original_detail,4),
    "png_chunks":sorted(c.decode("ascii") for c in chunks),
    "sha256":hashlib.sha256(raw).hexdigest()}, indent=2))
