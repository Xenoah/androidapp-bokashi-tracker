"""Check the hidden full-frame fallback and the two ordinary face regions in the decoded export."""
import json
import math
import statistics
import subprocess
import sys
from pathlib import Path
from audit_movie import audit_audio, probe

root=Path(__file__).resolve().parents[1]
original=root/"app/src/androidTest/assets/face-dropout.mp4"
out=Path(sys.argv[1])
output=out/"face-dropout-export.mp4"
marks=json.loads((out/"face-dropout.json").read_text())["frames"]
assert len(marks)==6
def data(path):
    return subprocess.check_output(["ffmpeg","-v","error","-i",str(path),"-map","0:v:0","-pix_fmt","gray","-f","rawvideo","pipe:1"])
def pts(path):
    return [f["best_effort_timestamp_time"] for f in probe(path,"-select_streams","v","-show_frames","-show_entries","frame=best_effort_timestamp_time")["frames"]]
assert pts(original)==pts(output)
a,b=data(original),data(output)
w,h=480,320
assert len(a)==len(b)==6*w*h
cell=round(h*(.012+9*.008))
report=[]
for i,mark in enumerate(marks):
    assert mark["right_face"] and mark["left_face"]==(i not in [2,3])
    assert bool(mark["issue"])==(i in [2,3])
    boxes=mark["boxes"] if not mark["issue"] else [[0,0,1,1]]
    frame=i*w*h
    # Compare against the mean of every complete or clipped block even away from the faces.
    areas=[]
    for box in boxes:
        x0,y0=math.floor(box[0]*w),math.floor(box[1]*h)
        x1,y1=math.ceil(box[2]*w),math.ceil(box[3]*h)
        src_errors=[];out_errors=[]
        for y in range(y0,y1,cell):
            ey=min(y+cell,y1)
            for x in range(x0,x1,cell):
                ex=min(x+cell,x1)
                if ex-x<6 or ey-y<6: continue
                total=sum(sum(a[frame+dy*w+x:frame+dy*w+ex]) for dy in range(y,ey))
                avg=total/((ex-x)*(ey-y))
                for yy in range(y+2,ey-2,3):
                    for xx in range(x+2,ex-2,3):
                        k=frame+yy*w+xx
                        src_errors.append(abs(a[k]-avg));out_errors.append(abs(b[k]-avg))
        before=statistics.mean(src_errors);after=statistics.mean(out_errors)
        assert before>3.5 and after<5.5 and after<.45*before,(i,before,after)
        areas.append({"original_cell_mae":round(before,3),"encoded_cell_mae":round(after,3)})
    # Both bodies below the faces should be preserved on visible frames and mosaicked during gaps.
    garment=statistics.mean(abs(a[frame+y*w+x]-b[frame+y*w+x]) for x in range(105,144,2) for y in range(100,245,2))
    assert garment>4 if mark["issue"] else garment<4,(i,garment)
    report.append({"index":i,"full_frame_mosaic":bool(mark["issue"]),"regions":areas,"outside_face_clothing_mae":round(garment,3)})
print(json.dumps({"frames":report,"timestamps":pts(output),"audio":audit_audio(original,output)},indent=2))
