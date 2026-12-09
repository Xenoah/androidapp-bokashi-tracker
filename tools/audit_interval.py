"""Check the saved interval repairs against two generated participants, their clothing and the audio."""
import json
import statistics
import sys
from pathlib import Path
from audit_movie import ROOT, audit_audio, luma, probe

def times(file):
    rows = probe(file, "-select_streams", "v:0", "-show_frames",
                 "-show_entries", "frame=best_effort_timestamp_time")["frames"]
    return [round(float(row["best_effort_timestamp_time"])*1_000_000) for row in rows]

def measure(source, saved, control):
    original, encoded = luma(source), luma(saved)
    assert len(original) == len(encoded) == 480 * 320 * 6
    assert times(source) == times(saved) == [250000*i for i in range(6)]
    report = []
    for i in range(6):
        def patch_data(rect):
            x0,y0,x1,y1 = rect
            offsets = [i*480*320+y*480+x for y in range(y0,y1) for x in range(x0,x1)]
            mae = statistics.mean(abs(original[p]-encoded[p]) for p in offsets)
            neighbors = [(i*480*320+y*480+x, step) for y in range(y0,y1-1)
                         for x in range(x0,x1-1) for step in (1,480)]
            def flat(image):
                return statistics.mean(abs(image[p]-image[p+step]) <= 3 for p,step in neighbors)
            return dict(mae=round(mae,3), before_flat=round(flat(original),3), after_flat=round(flat(encoded),3))
        # Geometry is from the source composition, independently of the masks stored by the app.
        left = (117,129,124,139) if i<3 else (115,96,127,110)
        if control and i == 1:
            # Replacement participant's small face in the occluded frame.
            left = (153,129,160,138)
        target = patch_data(left)
        other = patch_data((345,34,361,52))
        coat = patch_data((309,85,394,260))
        whole = control and i in (1,2)
        for values in (target, other):
            assert values["mae"] > 10 and values["after_flat"] > .75 and values["before_flat"] < .68, (i, values)
        if whole: assert coat["mae"] > 9, (i,coat)
        else: assert coat["mae"] < 4, (i,coat)
        report.append(dict(index=i,target=target,existing_face=other,unselected_clothing=coat,whole_frame=whole))
    return dict(frames=report,pts_us=times(saved),audio=audit_audio(source,saved))

if __name__ == "__main__":
    directory=Path(sys.argv[1])
    out={}
    for name,source,control in [("interval-both-directions","initial-faces",False),("interval-occlusion","interval-occlusion",True)]:
        record = json.loads((directory/(name+".json")).read_text())
        assert record["outline_gestures"] == 1 and record["after_outline_gaps"] == ([1,2] if control else [])
        assert record["full_frames"] == ([1,2] if control else [])
        out[name]=measure(ROOT / "app/src/androidTest/assets" / (source+".mp4"), directory / (name+".mp4"), control)
    print(json.dumps(out,indent=2))
