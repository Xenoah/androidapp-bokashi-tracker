"""Compare the selected moving camera in each encoded frame to its known generated trajectory."""
import argparse
import json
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
        if mae < 6 or after > .78 * before:
            failures.append([name, i])
        rows.append(dict(frame=i, review=frame["review"], selected_iou=round(frame["iou"], 3),
                         target_texture_before=round(before, 3), target_texture_after=round(after, 3),
                         target_luma_mae=round(mae, 3)))
    verified[name] = dict(frames=rows, audio=audit_audio(source, output))
print(json.dumps(dict(variants=verified, frames_with_insufficient_pixel_change=failures), indent=2))
if not args.measure_only:
    assert not failures, failures
