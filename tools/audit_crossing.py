"""Compare the selected moving camera in each encoded frame to its known generated trajectory."""
import argparse
import json
import math
import statistics
import subprocess
from pathlib import Path
from audit_movie import audit_audio, times

parser = argparse.ArgumentParser()
parser.add_argument("evidence", type=Path)
parser.add_argument("--measure-only", action="store_true")
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
source = root / "app/src/androidTest/assets/crossing-cameras.mp4"
report = json.loads((args.evidence / "crossing.json").read_text())
w, h = 320, 192
def decode(path):
    return subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(path),
                                    "-map", "0:v:0", "-fps_mode", "passthrough",
                                    "-pix_fmt", "gray", "-f", "rawvideo", "pipe:1"])
def texture(buf, pixels):
    return statistics.mean(abs(buf[j] - buf[j + 1]) + abs(buf[j] - buf[j + w]) for j in pixels)
shape = json.loads((source.parent / "crossing-shape.json").read_text())
def visible_edges(i, frame, original, encoded):
    if frame["review"]:
        return {"outside_mask_pixels": 0}
    left, top, right, bottom = frame["boxes"][0]
    left, top, right, bottom = math.floor(left*w), math.floor(top*h), math.ceil(right*w), math.ceil(bottom*h)
    x, y = 32 + 9*i, 66+i
    other_x, other_y = 212-9*i, 86-i
    uncovered = set()
    visible = 0
    for row, span in enumerate(shape):
        if not span:
            continue
        for col in range(span[0], span[1]+1):
            px, py = x+col, y+row
            if other_x <= px < other_x+64 and other_y <= py < other_y+46:
                continue
            visible += 1
            if not (left <= px < right and top <= py < bottom):
                uncovered.add(i*w*h+py*w+px)
    pairs = [(j, k) for j in uncovered for k in (j+1,j+w)
             if k in uncovered and abs(original[j]-original[k]) > 20]
    return dict(visible_subject_pixels=visible, outside_mask_pixels=len(uncovered),
                outside_original_vs_export_mae=round(statistics.mean(abs(original[j]-encoded[j])
                     for j in uncovered), 3) if uncovered else None,
                preserved_contrasting_pairs=sum(abs(encoded[j]-encoded[k]) > .75*abs(original[j]-original[k])
                                               for j,k in pairs))

def reviewed_grid(i, src, saved):
    # Strength 10 in a 320 x 192 frame produces 18-pixel cells. Sample each
    # textured cell independently of the tracker, also outside the camera lens.
    differences = []
    original_errors = []
    for y in range(0, h, 18):
        for x in range(0, w, 18):
            right, bottom = min(w, x+18), min(h, y+18)
            offsets = [i*w*h + row*w+col for row in range(y, bottom) for col in range(x, right)]
            mean = sum(src[j] for j in offsets)/len(offsets)
            if sum(abs(src[j]-mean) for j in offsets)/len(offsets) < 8:
                continue
            inside = [i*w*h+row*w+col for row in range(y+2,bottom-2,3) for col in range(x+2,right-2,3)]
            differences.extend(abs(saved[j]-mean) for j in inside)
            original_errors.extend(abs(src[j]-mean) for j in inside)
    assert differences
    return round(statistics.mean(differences), 3), round(statistics.mean(original_errors), 3)

original = decode(source)
assert len(original) == w * h * 21
verified = {}
failures = []
for name, track in report.items():
    output = args.evidence / f"crossing-{name}.mp4"
    decoded = decode(output)
    assert len(decoded) == len(original) and times(source) == times(output)
    rows = []
    for i, frame in enumerate(track["frames"]):
        # Central lens and body; the first object is behind the lookalike at their intersection.
        x = 32 + 9 * i
        y = 66 + i
        pixels = [i*w*h + yy*w + xx for yy in range(y+8, y+38) for xx in range(x+10, x+54)]
        before = texture(original, pixels)
        after = texture(decoded, pixels)
        mae = statistics.mean(abs(original[j] - decoded[j]) for j in pixels)
        edge = visible_edges(i, frame, original, decoded)
        grid_ok = True
        if frame["review"]:
            encoded_error, original_error = reviewed_grid(i, original, decoded)
            edge.update(reviewed_cell_mae=encoded_error, original_cell_mae=original_error)
            grid_ok = encoded_error < 5 and encoded_error < .4*original_error
        if not grid_ok or mae < 6 or after > .78 * before or edge["outside_mask_pixels"] > 0:
            failures.append([name, i])
        rows.append(dict(frame=i, review=frame["review"], selected_iou=round(frame["iou"], 3),
                         target_texture_before=round(before, 3), target_texture_after=round(after, 3),
                         target_luma_mae=round(mae, 3), **edge))
    verified[name] = dict(frames=rows, audio=audit_audio(source, output))
print(json.dumps(dict(variants=verified, frames_outside_coverage_or_texture_tolerance=failures), indent=2))
if not args.measure_only:
    assert not failures, failures
