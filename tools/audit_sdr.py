"""Decode the original SDR charts and baked Android outputs with FFmpeg."""
import json
import statistics
import subprocess
import sys
from pathlib import Path

from audit_movie import probe

assets = Path(__file__).resolve().parents[1] / "app/src/androidTest/assets"
saved = Path(sys.argv[1])
reference = json.loads((assets / "color-charts.json").read_text())
results = {}

def streams(path):
    return probe(path, "-select_streams", "v:0", "-show_streams", "-show_frames", "-show_entries",
                 "stream=width,height,color_space,color_range:frame=best_effort_timestamp_time")

def pixels(path):
    return subprocess.check_output(["ffmpeg","-v","error","-i",str(path),"-fps_mode","passthrough",
                                    "-pix_fmt","rgb24","-f","rawvideo","pipe:1"])

for name, chart in reference.items():
    source, output = assets / name, saved / name.replace(".mp4","-export.mp4")
    original, encoded = streams(source), streams(output)
    stream = encoded["streams"][0]
    assert (stream["width"],stream["height"]) == (192,96)
    # A full-range source may be encoded with explicitly remapped limited-range samples
    # on a device that cannot signal full range. RGB error is verified below for both paths.
    output_range = stream["color_range"]
    assert output_range == chart["range"] or (chart["range"], output_range) == ("pc", "tv"), (name,stream)
    if stream["color_space"] != chart["matrix"]:
        # Print just the public calibration clip's colour fields for device-specific failures.
        headers = subprocess.run(["ffmpeg", "-hide_banner", "-i", str(output), "-map", "0:v:0",
                                  "-c", "copy", "-bsf:v", "trace_headers", "-f", "null", "-"],
                                 capture_output=True, text=True, check=True).stderr
        description = [line.split("] ", 1)[-1] for line in headers.splitlines()
                       if any(field in line for field in ("matrix_coefficients", "colour_primaries",
                                                          "colour_description_present", "video_full_range"))]
        header = output.read_bytes()
        at = header.find(b"colrnclx")
        raise AssertionError((name, stream, description, header[at:at+15].hex() if at >= 0 else None))
    assert [f["best_effort_timestamp_time"] for f in original["frames"]] == [f["best_effort_timestamp_time"] for f in encoded["frames"]]
    a,b = pixels(source),pixels(output)
    assert len(a)==len(b)==3*192*96*3
    max_error = 0
    changes = []
    for frame in range(3):
        at = frame*192*96*3
        for sample in chart["samples"]:
            pos = at + (sample["y"]*192+sample["x"])*3
            max_error = max(max_error,*(abs(a[pos+i]-b[pos+i]) for i in range(3)))
        diffs = []
        for y in range(35,60):
            for x in range(78,114):
                pos = at+(y*192+x)*3+1
                diffs.append(abs(a[pos]-b[pos]))
        changes.append(round(statistics.mean(diffs),3))
    assert max_error <= 9 and min(changes) >= 11, (name,max_error,changes)
    results[name] = {"frames":3,"matrix":stream["color_space"],"source_range":chart["range"],"range":stream["color_range"],
                     "maximum_outside_chart_channel_error":max_error,"masked_green_mae_by_frame":changes}
print(json.dumps(results,indent=2))
