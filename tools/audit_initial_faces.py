"""Independently decode the generated two-face clip, including frames before the first left detection."""
import argparse
import json
import math
import statistics
import subprocess
from pathlib import Path
from audit_movie import audit_audio, probe

parser = argparse.ArgumentParser()
parser.add_argument("directory", type=Path)
parser.add_argument("--baseline", action="store_true", help="measure an affected, synthetic old output")
args = parser.parse_args()
source = Path(__file__).resolve().parents[1] / "app/src/androidTest/assets/initial-faces.mp4"
record = json.loads((args.directory / "initial-faces.json").read_text())
output = args.directory / ("initial-faces-unreviewed.mp4" if args.baseline else "initial-faces-covered.mp4")
assert [len(row["boxes"]) for row in record["frames"]] == [1, 1, 1, 2, 2, 2]
assert record["unchecked_export_blocked"] == (not args.baseline)
assert record["gaps"] == ([] if args.baseline else [0, 1, 2])

def times(path):
    return [int(round(float(row["best_effort_timestamp_time"]) * 1_000_000))
            for row in probe(path, "-select_streams", "v:0", "-show_frames", "-show_entries",
                             "frame=best_effort_timestamp_time")["frames"]]

def gray(path):
    return subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(path), "-map", "0:v:0",
                                   "-fps_mode", "passthrough", "-pix_fmt", "gray", "-f", "rawvideo", "pipe:1"])

assert times(source) == times(output) == [0,250000,500000,750000,1000000,1250000]
original, encoded = gray(source), gray(output)
w, h = 480, 320
assert len(original) == len(encoded) == 6*w*h
measurements = []
for i, row in enumerate(record["frames"]):
    # Fixed ground truth mapped from the generated studio photograph. It does not depend on AI boxes.
    x0, y0, x1, y1 = (117, 129, 124, 139) if i < 3 else (115, 96, 127, 110)
    indices = [i*w*h+y*w+x for y in range(y0,y1) for x in range(x0,x1)]
    face_mae = statistics.mean(abs(original[j]-encoded[j]) for j in indices)
    clear_spread = statistics.pstdev(original[j] for j in indices)
    saved_spread = statistics.pstdev(encoded[j] for j in indices)
    if i < 3 and args.baseline:
        assert face_mae < 5 and saved_spread > .70 * clear_spread, (i, face_mae, saved_spread)
    else:
        assert face_mae > 10 and saved_spread < .65 * clear_spread, (i, face_mae, clear_spread, saved_spread)
    assert any(box[0] < .735 < box[2] and box[1] < .15 < box[3] for box in row["boxes"])
    if i >= 3:
        assert any(box[0] < .25 < box[2] and box[1] < .32 < box[3] for box in row["boxes"])
    measurements.append(dict(frame=i, left_face_pixel_count=len(indices),
                             original_to_saved_luma_mae=round(face_mae, 3),
                             original_luma_sd=round(clear_spread, 3), saved_luma_sd=round(saved_spread, 3)))
print(json.dumps(dict(negative_control=args.baseline, unchecked_export_blocked=record["unchecked_export_blocked"],
                      gaps=record["gaps"], frames=measurements, timestamps_us=times(output),
                      audio=audit_audio(source,output)), indent=2))
