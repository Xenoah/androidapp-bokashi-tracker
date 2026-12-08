"""Independently verify a 36-frame export of the bundled moving camera sample.

Run: python3 tools/audit_movie.py /path/to/camera-export.mp4
Requires ffmpeg and ffprobe. Use strength 5 and the default sample tracking box.
"""
from pathlib import Path
import hashlib
import json
import math
import statistics
import subprocess
import sys

ROOT=Path(__file__).resolve().parents[1]
SOURCE=ROOT/"app/src/main/assets/sample/camera.mp4"

def probe(path,*args):
    trace=subprocess.check_output(["ffprobe","-v","error",*args,"-of","json",str(path)])
    return json.loads(trace)

def frames(path):
    return subprocess.check_output(["ffmpeg","-v","error","-i",str(path),"-map","0:v:0",
                                   "-f","rawvideo","-pix_fmt","gray","pipe:1"])

def audio(path):
    return probe(path,"-select_streams","a:0","-show_packets","-show_data_hash","sha256",
                 "-show_entries","packet=pts_time,data_hash")["packets"]

def times(path):
    rows=probe(path,"-select_streams","v:0","-show_frames",
               "-show_entries","frame=best_effort_timestamp_time")["frames"]
    return [float(r["best_effort_timestamp_time"]) for r in rows]

def audit(output):
    source_time=times(SOURCE)
    output_time=times(output)
    assert len(source_time)==len(output_time)==36, (len(source_time),len(output_time))
    max_drift=max(abs(a-b) for a,b in zip(source_time,output_time))
    assert max_drift<=.001, max_drift
    original_audio=audio(SOURCE)
    saved_audio=audio(output)
    assert len(original_audio)==len(saved_audio)>0
    for a,b in zip(original_audio,saved_audio):
        assert a["data_hash"]==b["data_hash"]
        assert abs(float(a["pts_time"])-float(b["pts_time"]))<.001
    original=frames(SOURCE)
    saved=frames(output)
    w,h=480,320
    assert len(original)==len(saved)==36*w*h
    inside=[]
    outside=[]
    for i in range(36):
        x=45+6*i
        y=115+round(7*math.sin(i*math.pi/18))
        core=0
        ncore=0
        rest=0
        nrest=0
        for line in range(0,h,2):
            base=i*w*h+line*w
            for col in range(0,w,2):
                diff=abs(saved[base+col]-original[base+col])
                if x+6<=col<x+114 and y+4<=line<y+70:
                    core+=diff
                    ncore+=1
                elif col<x-24 or col>x+144 or line<y-30 or line>y+100:
                    rest+=diff
                    nrest+=1
        inside.append(core/ncore)
        outside.append(rest/nrest)
    assert min(inside)>12, inside
    assert max(outside)<9, outside
    meta=probe(output,"-show_format","-show_streams")
    duration=float(meta["format"]["duration"])
    assert abs(duration-3)<.022
    assert not any("location" in k.lower() for k in meta["format"].get("tags",{}))
    return dict(frames=36,duration_seconds=duration,max_pts_drift_seconds=max_drift,
                identical_audio_packets=len(saved_audio),min_mask_luma_mae=round(min(inside),3),
                mean_mask_luma_mae=round(statistics.mean(inside),3),
                max_outside_luma_mae=round(max(outside),3),
                file_sha256=hashlib.sha256(output.read_bytes()).hexdigest())

if __name__=="__main__":
    print(json.dumps(audit(Path(sys.argv[1])),indent=2))
