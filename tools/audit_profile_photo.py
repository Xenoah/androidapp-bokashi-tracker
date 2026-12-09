"""Compare decoded PNG pixels in the annotated ear and shoe of the generated platform photograph."""
import argparse
import json
import math
from pathlib import Path
import statistics
import subprocess

parser = argparse.ArgumentParser()
parser.add_argument('directory', type=Path)
parser.add_argument('--baseline', action='store_true')
parser.add_argument('--mirrored', action='store_true')
args = parser.parse_args()
base = args.directory
source = Path(__file__).resolve().parents[1] / 'app/src/androidTest/assets/platform-holdout.jpg'
prefix='mirror-profile' if args.mirrored else 'profile'
rows = json.loads((base / (prefix+'-photo.json')).read_text())
width, height = 1536, 1024

def decode(path, flip=False):
    data = subprocess.check_output(['ffmpeg', '-v', 'error', '-i', str(path), '-frames:v', '1',
                                    *(['-vf','hflip'] if flip else []), '-pix_fmt', 'rgb24', '-f', 'rawvideo', '-threads', '1', '-'])
    assert len(data) == width * height * 3
    return data

def pixels(image, roi):
    x1, y1, x2, y2 = roi
    return [image[3*(y*width+x):3*(y*width+x+1)] for y in range(y1,y2) for x in range(x1,x2)]

def difference(first, second):
    return round(statistics.fmean(abs(a-b) for p,q in zip(first,second) for a,b in zip(p,q)), 3)

original = decode(source,args.mirrored)
results = {}
for kind, region in [('face', (700, 223, 706, 249)), ('person', (939, 730, 960, 755))]:
    if args.mirrored:
        if kind=='person': region = (934,747,939,756)
        x1,y1,x2,y2=region
        region=(width-x2,y1,width-x1,y2)
    raw = pixels(original, region)
    final = pixels(decode(base / f'{prefix}-{kind}.png'), region)
    source_colors, output_colors = len(set(raw)), len(set(final))
    assert source_colors > (5 if args.mirrored else 25)
    uncovered = []
    for row in rows[kind]:
        mask = [math.floor(row['mask'][0]*width), math.floor(row['mask'][1]*height),
                math.ceil(row['mask'][2]*width), math.ceil(row['mask'][3]*height)]
        x,y,r,b = row['reference']
        covered = mask[0] <= x and mask[1] <= y and mask[2] >= r and mask[3] >= b
        if not covered: uncovered.append(row['subject'])
    if args.baseline and args.mirrored:
        pass  # Record the prior product behaviour without assuming success or failure.
    elif args.baseline:
        assert uncovered and output_colors > 25, (kind, uncovered, output_colors)
    else:
        assert not uncovered and output_colors <= 4, (kind, uncovered, output_colors)
        assert difference(raw,final) > 3
    results[kind] = dict(subjects=len(rows[kind]), uncovered_reference_boxes=uncovered,
                         patch_source_pixels=list(region), original_distinct_colors=source_colors,
                         saved_distinct_colors=output_colors, source_vs_saved_rgb_mae=difference(raw,final))
print(json.dumps(results, indent=2))
