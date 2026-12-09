"""Check the selected synthetic silhouette and encoded mosaic cells at the image border."""
import argparse
import json
import math
import struct
from pathlib import Path

from audit_movie import audit_audio, luma, times

args = argparse.ArgumentParser()
args.add_argument("evidence", type=Path)
args.add_argument("--measure-only", action="store_true")
options = args.parse_args()
assets = Path(__file__).resolve().parents[1] / "app/src/androidTest/assets"
source = assets / "edge-reentry.mp4"
positions = json.loads(source.with_suffix(".json").read_text())
shape = json.loads((assets / "crossing-shape.json").read_text())
report = json.loads((options.evidence / "reentry.json").read_text())
width, height = 320, 192
stride = width * height
original = luma(source)
all_results = {}
failures = []


def f32(value):
    return struct.unpack("f", struct.pack("f", value))[0]


def pixels(box):
    # Android serializes Float values as shortest decimal strings. Restore each Float
    # before the coordinate multiplication, including its second float32 rounding.
    left, top, right, bottom = map(f32, box)
    return (int(f32(left * width)), int(f32(top * height)),
            math.ceil(f32(right * width)), math.ceil(f32(bottom * height)))


def cell_errors(before, after, bounds):
    # Strength 10 on the 320 x 192 fixture produces 18-pixel luma cells.
    x0, y0, x1, y1 = bounds
    prior_error = saved_error = count = 0
    for y in range(y0, y1, 18):
        for x in range(x0, x1, 18):
            rows = [slice(row * width + x, row * width + min(x + 18, x1))
                    for row in range(y, min(y + 18, y1))]
            source_cell = b"".join(before[r] for r in rows)
            mean = sum(source_cell) / len(source_cell)
            deviation = sum(abs(v - mean) for v in source_cell)
            if deviation < 4 * len(source_cell):
                continue
            count += len(source_cell)
            prior_error += deviation
            saved_error += sum(abs(v - mean) for r in rows for v in after[r])
    return count, prior_error, saved_error


for mode, frames in report.items():
    movie = options.evidence / f"reentry-{mode}.mp4"
    encoded = luma(movie)
    assert len(frames) == len(positions) == 37
    assert len(encoded) == len(original) == 37 * stride and times(movie) == times(source)
    rows = []
    for index, (frame, (sx, sy)) in enumerate(zip(frames, positions)):
        full = bool(frame["issue"])
        mask = [(0, 0, width, height)] if full else [pixels(box) for box in frame["boxes"]]
        visible = uncovered = 0
        for dy, span in enumerate(shape):
            if not span:
                continue
            for px in range(max(0, sx + span[0]), min(width, sx + span[1] + 1)):
                visible += 1
                if not any(x0 <= px < x1 and y0 <= sy + dy < y1 for x0, y0, x1, y1 in mask):
                    uncovered += 1
        start = index * stride
        before = original[start:start + stride]
        after = encoded[start:start + stride]
        checks = [cell_errors(before, after, bounds) for bounds in mask]
        count, prior, saved = (map(sum, zip(*checks)) if checks else (0, 0, 0))
        baked = count > 0 and saved < .40 * prior and saved / count < 5
        if uncovered or not baked or (16 <= index < 28 and not full):
            failures.append([mode, index])
        rows.append(dict(frame=index, visible_target_pixels=visible, outside_mask_pixels=uncovered,
                         full_frame_review=full, measured_cell_pixels=count,
                         source_cell_mae=round(prior / max(count, 1), 3),
                         saved_cell_mae=round(saved / max(count, 1), 3)))
    all_results[mode] = dict(frames=rows, audio=audit_audio(source, movie))
print(json.dumps(dict(variants=all_results, failed_frames=failures), indent=2))
if not options.measure_only:
    assert not failures, failures
