"""Verify every presentation time and every moving mask in the minute-long camera fixture."""
from contextlib import ExitStack
import json
import math
from pathlib import Path
import statistics
import subprocess
import sys

from audit_movie import audit_audio, probe


def timestamps(path):
    frames = probe(path, "-select_streams", "v:0", "-show_frames", "-show_entries", "frame=best_effort_timestamp_time")["frames"]
    return [round(float(row["best_effort_timestamp_time"]) * 1_000_000) for row in frames]


def inspect(source, output, tracking):
    report = json.loads(tracking.read_text())
    boxes = report["mask_by_frame"]
    assert report["review_frame_count"] == 0 and len(boxes) == 720
    before_pts, after_pts = timestamps(source), timestamps(output)
    assert len(before_pts) == len(after_pts) == 720
    intervals = {round((b-a)/1000) for a,b in zip(before_pts,before_pts[1:])}
    assert intervals == {42, 83, 125}, intervals
    drift = max(abs(a-b) for a,b in zip(before_pts,after_pts))
    assert drift < 1000, drift
    width, height = 960, 640
    video_ends_us = []
    for path in [source,output]:
        stream=probe(path, "-select_streams", "v:0", "-show_streams")["streams"][0]
        assert (stream["width"],stream["height"]) == (width,height)
        end = float(stream["start_time"]) + float(stream["duration"])
        video_ends_us.append(round(end * 1_000_000))
    assert video_ends_us[0] == 60_000_000
    assert abs(video_ends_us[0] - video_ends_us[1]) < 1000, video_ends_us
    stride = width * height
    block = round(height * (.012 + 7*.008))
    originals, residuals, outside = [], [], []
    with ExitStack() as stack:
        decoders = [stack.enter_context(subprocess.Popen([
            "ffmpeg","-v","error","-threads","1","-i",str(path),"-map","0:v:0","-fps_mode","passthrough",
            "-pix_fmt","gray","-f","rawvideo","pipe:1"], stdout=subprocess.PIPE)) for path in (source,output)]
        for i, bounds in enumerate(boxes):
            src, dest = (d.stdout.read(stride) for d in decoders)
            assert len(src) == len(dest) == stride, i
            left, top = math.floor(bounds[0]*width), math.floor(bounds[1]*height)
            right, bottom = math.ceil(bounds[2]*width), math.ceil(bounds[3]*height)
            original_errors, saved_errors = [], []
            for y in range(top,bottom-block+1,block):
                for x in range(left,right-block+1,block):
                    total = sum(sum(src[row*width+x:row*width+x+block]) for row in range(y,y+block))
                    mean = total / (block*block)
                    for yy in range(y+3,y+block-3,5):
                        for xx in range(x+3,x+block-3,5):
                            pos = yy*width+xx
                            original_errors.append(abs(src[pos]-mean))
                            saved_errors.append(abs(dest[pos]-mean))
            originals.append(statistics.mean(original_errors))
            residuals.append(statistics.mean(saved_errors))
            outside.append(statistics.mean(abs(src[y*width+x]-dest[y*width+x])
                for y in range(4,height-4,18) for x in range(4,width-4,18)
                if x<left-4 or x>right+4 or y<top-4 or y>bottom+4))
            assert originals[-1] > 9 and residuals[-1] < 5 and residuals[-1] < originals[-1]*.32, (i,originals[-1],residuals[-1])
            assert outside[-1] < 4, (i,outside[-1])
        for d in decoders:
            assert not d.stdout.read(1) and d.wait() == 0
    return {"verified_frames":720,"dimensions":[width,height],"source_frame_intervals_ms":sorted(intervals),
            "video_track_end_us":video_ends_us,"maximum_video_pts_drift_us":drift,"minimum_original_cell_mae":round(min(originals),3),
            "maximum_saved_cell_mae":round(max(residuals),3),"maximum_outside_mae":round(max(outside),3),
            **audit_audio(source,output)}


if __name__ == "__main__":
    print(json.dumps(inspect(*map(Path,sys.argv[1:])),indent=2))
