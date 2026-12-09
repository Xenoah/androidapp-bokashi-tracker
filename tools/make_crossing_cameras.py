"""Generate two lookalike camera targets crossing, with known trajectories and audio."""
import json
import subprocess
import tempfile
from pathlib import Path
from PIL import Image, ImageDraw

root = Path(__file__).resolve().parents[1]
assets = root / "app/src/androidTest/assets"
source = root / "app/src/main/assets/sample/camera.mp4"
rgb = subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(source),
                               "-frames:v", "1", "-f", "rawvideo", "-pix_fmt", "rgb24", "pipe:1"])
camera = Image.frombytes("RGB", (480, 320), rgb).crop((42, 104, 169, 194))
tile = camera.resize((64, 46), Image.Resampling.LANCZOS)
# Foreground body and viewfinder from make_sample.py, relative to the original crop.
shape = Image.new("L", (127, 90))
pen = ImageDraw.Draw(shape)
pen.rounded_rectangle((3, 11, 123, 87), radius=9, fill=255)
pen.rounded_rectangle((25, 3, 60, 19), radius=3, fill=255)
shape = shape.resize((64, 46), Image.Resampling.LANCZOS)
rows = []
for y in range(shape.height):
    xs = [x for x in range(shape.width) if shape.getpixel((x, y)) > 230]
    rows.append([min(xs), max(xs)] if xs else [])
(assets / "crossing-shape.json").write_text(json.dumps(rows) + "\n")
with tempfile.TemporaryDirectory() as folder:
    tmp = Path(folder)
    for i in range(21):
        frame = Image.new("RGB", (320, 192), "#c7d6cf")
        drawer = ImageDraw.Draw(frame)
        drawer.rectangle((0, 129, 320, 192), fill="#dfa983")
        for x in range(0, 320, 45):
            drawer.line((x, 142, x - 11, 191), fill="#d19f7e", width=2)
        # The first camera passes behind a second copy. Their paths meet at frame 10.
        frame.paste(tile, (32 + 9 * i, 66 + i))
        frame.paste(tile, (212 - 9 * i, 86 - i))
        frame.save(tmp / f"{i:03}.png")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-framerate", "8", "-i", str(tmp / "%03d.png"),
                    "-f", "lavfi", "-i", "sine=frequency=480:sample_rate=48000:duration=2.625",
                    "-c:v", "libx264", "-g", "8", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest",
                    str(assets / "crossing-cameras.mp4")], check=True)
