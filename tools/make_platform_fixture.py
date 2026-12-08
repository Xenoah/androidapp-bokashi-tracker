"""Pan the original synthetic station photo and briefly cover its red handbag."""
import json
from pathlib import Path
import subprocess
from PIL import Image, ImageDraw

assets = Path(__file__).resolve().parents[1] / "app/src/androidTest/assets"
base = Image.open(assets / "platform-holdout.jpg").convert("RGB").resize((768, 512), Image.Resampling.LANCZOS)
width, height = 704, 480
frames, reference = [], []
for index in range(12):
    left = 3 * index
    frame = base.crop((left, 14, left + width, 14 + height))
    # Bounds of the red handbag, including handles, marked before tracking.
    box = [320 - left, 239, 380 - left, 319]
    hidden = index in (5, 6)
    if hidden:
        ImageDraw.Draw(frame).rectangle((box[0]-8, box[1]-8, box[2]+8, box[3]+8), fill=(138, 141, 139))
    frames.append(frame.tobytes())
    reference.append({"box": box, "occluded": hidden})
target = assets / "platform-bag.mp4"
subprocess.run([
    "ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", "704x480",
    "-r", "6", "-i", "pipe:0", "-f", "lavfi", "-i", "sine=frequency=420:sample_rate=48000:duration=2",
    "-c:v", "libx264", "-threads:v", "1", "-g", "6", "-bf", "2", "-crf", "17", "-pix_fmt", "yuv420p",
    "-c:a", "aac", "-movflags", "+faststart", str(target),
], input=b"".join(frames), check=True)
(assets / "platform-bag-reference.json").write_text(json.dumps(reference, indent=2) + "\n")
