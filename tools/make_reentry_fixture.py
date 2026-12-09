"""Generate one camera leaving the right edge and re-entering from the left."""
import json
import subprocess
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/androidTest/assets"
source = ROOT / "app/src/main/assets/sample/camera.mp4"
rgb = subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(source), "-frames:v", "1",
                               "-f", "rawvideo", "-pix_fmt", "rgb24", "pipe:1"])
camera = Image.frombytes("RGB", (480, 320), rgb).crop((42, 104, 169, 194)).resize((64, 46), Image.Resampling.LANCZOS)
shape = Image.new("L", (127, 90))
pen = ImageDraw.Draw(shape)
pen.rounded_rectangle((3, 11, 123, 87), radius=9, fill=255)
pen.rounded_rectangle((25, 3, 60, 19), radius=3, fill=255)
alpha = shape.resize(camera.size, Image.Resampling.LANCZOS)
truth = []
with tempfile.TemporaryDirectory() as directory:
    path = Path(directory)
    for i in range(37):
        frame = Image.new("RGB", (320, 192), "#d6ded1")
        art = ImageDraw.Draw(frame)
        art.rectangle((0, 113, 320, 192), fill="#d3ad91")
        for x in range(0, 338, 23):
            art.line((x, 127, x - 30, 191), fill="#b98976", width=3)
        # A lookalike appears on the vacated side. It is never the selected camera.
        if i >= 16:
            frame.paste(camera, (235, 52), alpha)
        x = 136 + 12 * i if i <= 20 else -55 + 9 * (i - 21)
        y = 64 if i <= 20 else 77
        frame.paste(camera, (x, y), alpha)
        truth.append([x, y])
        frame.save(path / f"{i:03}.png")
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-framerate", "10", "-i", str(path / "%03d.png"),
                    "-f", "lavfi", "-i", "sine=frequency=510:sample_rate=48000:duration=3.7",
                    "-c:v", "libx264", "-g", "10", "-pix_fmt", "yuv420p", "-c:a", "aac",
                    "-shortest", str(ASSETS / "edge-reentry.mp4")], check=True)
(ASSETS / "edge-reentry.json").write_text(json.dumps(truth) + "\n")
