"""Compare the displayed, unscaled Android review bitmap with an independently decoded MP4."""
import json
import statistics
import subprocess
import sys
from pathlib import Path
from audit_movie import audit_audio, probe

root=Path(__file__).resolve().parents[1]
folder=Path(sys.argv[1])
saved=folder/'baked-review-export.mp4'
screen=folder/'baked-review-frame.png'
evidence=json.loads((folder/'baked-review.json').read_text())
source=root/'app/src/main/assets/sample/camera.mp4'

def timeline(path):
    frames=probe(path,'-select_streams','v:0','-show_frames','-show_entries','frame=best_effort_timestamp_time')['frames']
    return [float(frame['best_effort_timestamp_time']) for frame in frames]

def rgb(path, selector=None):
    command=['ffmpeg','-v','error','-i',str(path)]
    if selector is not None: command+=['-vf',f'select=eq(n\\,{selector})']
    return subprocess.check_output(command+['-frames:v','1','-f','rawvideo','-pix_fmt','rgb24','pipe:1'])

times=timeline(saved); original_times=timeline(source)
assert len(times)==len(original_times)==36
drift=max(abs(a-b) for a,b in zip(times,original_times))
assert drift<.001
index=evidence['frame']
assert index==35 and len(evidence['mask'])==4
width,height=480,320
raw, displayed, encoded = rgb(source,index),rgb(screen),rgb(saved,index)
assert len(raw)==len(displayed)==len(encoded)==width*height*3
x0,y0,x1,y1=evidence['mask']
inside=[]; outside=[]; changed=[]
for y in range(height):
    for x in range(width):
        pos=(y*width+x)*3+1
        delta=abs(displayed[pos]-encoded[pos])
        if x0*width+3<=x<x1*width-3 and y0*height+3<=y<y1*height-3:
            inside.append(delta)
            changed.append(abs(raw[pos]-encoded[pos]))
        elif x<x0*width-3 or x>x1*width+3 or y<y0*height-3 or y>y1*height+3:
            outside.append(delta)
report={'display_frame':index,'frames':len(times),'masked_pixels':len(inside),
        'masked_review_vs_file_green_mae':round(statistics.mean(inside),3),
        'clear_review_vs_file_green_mae':round(statistics.mean(outside),3),
        'original_vs_masked_green_mae':round(statistics.mean(changed),3),
        'maximum_video_pts_drift_s':round(drift,6),'audio':audit_audio(source,saved)}
print(json.dumps(report,indent=2))
assert statistics.mean(inside)<4 and statistics.mean(outside)<4 and statistics.mean(changed)>6,report
