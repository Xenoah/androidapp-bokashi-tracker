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
mode = parser.add_mutually_exclusive_group()
mode.add_argument("--minimum-baseline", action="store_true", help="measure the prior UI on the persistently small face")
mode.add_argument("--minimum", action="store_true", help="verify a target missed throughout the clip")
mode.add_argument("--baseline", action="store_true", help="measure an affected, synthetic old output")
args = parser.parse_args()
permanent = args.minimum or args.minimum_baseline
negative = args.baseline or args.minimum_baseline
assets = Path(__file__).resolve().parents[1] / "app/src/androidTest/assets"
source = assets / ("persistently-small-face.mp4" if permanent else "initial-faces.mp4")
name = "minimum-faces" if permanent else "initial-faces"
record = json.loads((args.directory / ("minimum-control.json" if args.minimum_baseline else name + ".json")).read_text())
output = args.directory / (name + ("-unreviewed.mp4" if negative else "-covered.mp4"))
assert [len(row["boxes"]) for row in record["frames"]] == ([1] * 6 if permanent else [1, 1, 1, 2, 2, 2])
assert record["unchecked_export_blocked"] == (not negative)
assert record["gaps"] == ([] if negative else list(range(6 if args.minimum else 3)))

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
    x0, y0, x1, y1 = (117, 129, 124, 139) if i < 3 or permanent else (115, 96, 127, 110)
    indices = [i*w*h+y*w+x for y in range(y0,y1) for x in range(x0,x1)]
    face_mae = statistics.mean(abs(original[j]-encoded[j]) for j in indices)
    clear_spread = statistics.pstdev(original[j] for j in indices)
    saved_spread = statistics.pstdev(encoded[j] for j in indices)
    if negative and (permanent or i < 3):
        assert face_mae < 5 and saved_spread > .70 * clear_spread, (i, face_mae, saved_spread)
    else:
        assert face_mae > 10 and saved_spread < .65 * clear_spread, (i, face_mae, clear_spread, saved_spread)
    assert any(box[0] < .735 < box[2] and box[1] < .15 < box[3] for box in row["boxes"])
    if i >= 3 and not permanent:
        assert any(box[0] < .25 < box[2] and box[1] < .32 < box[3] for box in row["boxes"])
    measurements.append(dict(frame=i, left_face_pixel_count=len(indices),
                             original_to_saved_luma_mae=round(face_mae, 3),
                             original_luma_sd=round(clear_spread, 3), saved_luma_sd=round(saved_spread, 3)))
print(json.dumps(dict(negative_control=negative, required_faces=2 if args.minimum else None, unchecked_export_blocked=record["unchecked_export_blocked"],
                      gaps=record["gaps"], frames=measurements, timestamps_us=times(output),
                      audio=audit_audio(source,output)), indent=2))
